package vn.tsolve.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.common.security.Role;
import vn.tsolve.identity.account.AccountSource;
import vn.tsolve.identity.account.AccountStatus;
import vn.tsolve.identity.dto.UserAccountResponse;
import vn.tsolve.identity.repository.UserCreationRepository;
import vn.tsolve.identity.repository.UserListRepository;
import vn.tsolve.identity.service.CompanyDomainFallback;
import vn.tsolve.identity.service.WorkspaceEmailRegistry;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.identity.signin.port.WorkspaceLookup;
import vn.tsolve.identity.signin.port.WorkspaceRef;

class UserCreationServiceImplTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final UUID workspace = UUID.randomUUID();
    private final UserCreationRepository repository = mock(UserCreationRepository.class);
    private final WorkspaceEmailRegistry registry = mock(WorkspaceEmailRegistry.class);
    private final TenantScope scope = mock(TenantScope.class);
    private final WorkspaceLookup lookup = mock(WorkspaceLookup.class);
    private final AuditService audit = mock(AuditService.class);
    private final UserListRepository users = mock(UserListRepository.class);
    private UserCreationServiceImpl service;

    @BeforeEach
    void setup() {
        when(scope.currentWorkspaceId()).thenReturn(workspace);
        when(lookup.findById(workspace))
                .thenReturn(Optional.of(
                        new WorkspaceRef(workspace, "site", "ACME.TEST", WorkspaceRef.Status.ACTIVE, "acme", null)));
        service = new UserCreationServiceImpl(scope, lookup, Optional.empty(), repository, registry, audit, users);
    }

    private JsonNode json(String value) throws Exception {
        return mapper.readTree(value);
    }

    private void error(String input, String field, String code, HttpStatus status, Map<String, Object> params)
            throws Exception {
        JsonNode body = json(input);
        assertThatThrownBy(() -> service.create(body)).isInstanceOfSatisfying(FieldMessageCodeException.class, e -> {
            assertThat(e.getCode()).isEqualTo(code);
            assertThat(e.getField()).isEqualTo(field);
            assertThat(e.getStatus()).isEqualTo(status);
            assertThat(e.getParams()).isEqualTo(params);
        });
        verify(repository, never()).insertAccount(any(), anyString(), any());
        verifyNoInteractions(registry, audit);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"[]", "\"text\""})
    void rejectsNullOrNonObjectInput_AC_005_10(String input) throws Exception {
        JsonNode body = input == null ? null : json(input);
        assertThatThrownBy(() -> service.create(body)).isInstanceOfSatisfying(FieldMessageCodeException.class, e -> {
            assertThat(e.getCode()).isEqualTo("MSG03");
            assertThat(e.getField()).isNull();
            assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(e.getParams()).isEmpty();
        });
        verifyNoInteractions(repository, registry, audit);
    }

    static Stream<Arguments> badEmails() {
        Map<String, Object> missing = Map.of("field_name", "Email");
        return Stream.of(
                Arguments.of("{}", "MSG01", missing),
                Arguments.of("{\"email\":null}", "MSG01", missing),
                Arguments.of("{\"email\":42}", "MSG01", missing),
                Arguments.of("{\"email\":\"  \"}", "MSG01", missing),
                // the raw length is measured before the format
                Arguments.of(
                        "{\"email\":\"" + " ".repeat(100) + "x\"}",
                        "MSG02",
                        Map.of("field_name", "Email", "max_length", 100)),
                Arguments.of("{\"email\":\"bad\"}", "MSG03", Map.of()),
                Arguments.of("{\"email\":\"a@other.test\"}", "MSG03", Map.of()),
                Arguments.of("{\"email\":\"a b@acme.test\"}", "MSG03", Map.of()),
                Arguments.of("{\"email\":\"a@@acme.test\"}", "MSG03", Map.of()));
    }

    @ParameterizedTest
    @MethodSource("badEmails")
    void rejectsBadEmailBeforeRoles_AC_005_10(String input, String code, Map<String, Object> params) throws Exception {
        error(input, "email", code, HttpStatus.BAD_REQUEST, params);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ACTIVE", "DEACTIVATED"})
    void duplicatePrecedesRoles_AC_005_11(String status) throws Exception {
        when(repository.accountStatus("a@acme.test")).thenReturn(Optional.of(status));
        error(
                "{\"email\":\" A@ACME.TEST \"}",
                "email",
                status.equals("ACTIVE") ? "MSG11" : "MSG111",
                HttpStatus.CONFLICT,
                Map.of());
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "{\"email\":\"a@acme.test\"} | roles | Roles",
                "{\"email\":\"a@acme.test\",\"roles\":null,\"departmentIds\":[\"bad\"]} | roles | Roles",
                "{\"email\":\"a@acme.test\",\"roles\":42,\"departmentIds\":[\"bad\"]} | roles | Roles",
                "{\"email\":\"a@acme.test\",\"roles\":\"ADMIN\",\"departmentIds\":[\"bad\"]} | roles | Roles",
                "{\"email\":\"a@acme.test\",\"roles\":[\"UNKNOWN\"],\"departmentIds\":[\"bad\"]} | roles | Roles",
                "{\"email\":\"a@acme.test\",\"roles\":[\"PROJECT_MANAGER\"],\"departmentIds\":[\"bad\"]} | roles | Roles",
                "{\"email\":\"a@acme.test\",\"roles\":[\"TICKET_RESOLVER\"],\"departmentIds\":[\"bad\"]} | roles | Roles",
                "{\"email\":\"a@acme.test\",\"roles\":[1],\"departmentIds\":[\"bad\"]} | roles | Roles",
                "{\"email\":\"a@acme.test\",\"roles\":[],\"departmentIds\":[\"bad\"]} | departmentIds | Department",
                "{\"email\":\"a@acme.test\",\"roles\":[],\"departmentIds\":[\"1-2-3-4-5\"]} | departmentIds | Department",
                "{\"email\":\"a@acme.test\",\"roles\":[],\"departmentIds\":[42]} | departmentIds | Department",
                "{\"email\":\"a@acme.test\",\"roles\":[],\"departmentIds\":42} | departmentIds | Department",
                "{\"email\":\"a@acme.test\",\"roles\":[],\"departmentIds\":[null]} | departmentIds | Department",
                "{\"email\":\"a@acme.test\",\"roles\":[],\"departmentIds\":[\"00000000-0000-4000-8000-000000000001\"]}"
                        + " | departmentIds | Department",
                "{\"email\":\"a@acme.test\",\"roles\":[\"KNOWLEDGE_MANAGER\"]} | spaceIds | Spaces",
                "{\"email\":\"a@acme.test\",\"roles\":[],\"spaceIds\":[\"00000000-0000-4000-8000-000000000001\"]}"
                        + " | spaceIds | Spaces",
                "{\"email\":\"a@acme.test\",\"roles\":[\"KNOWLEDGE_MANAGER\"],\"spaceIds\":42} | spaceIds | Spaces",
                "{\"email\":\"a@acme.test\",\"roles\":[\"KNOWLEDGE_MANAGER\"],\"spaceIds\":[1]} | spaceIds | Spaces",
                "{\"email\":\"a@acme.test\",\"roles\":[\"KNOWLEDGE_MANAGER\"],\"spaceIds\":[\"bad\"]}"
                        + " | spaceIds | Spaces",
                "{\"email\":\"a@acme.test\",\"roles\":[\"KNOWLEDGE_MANAGER\"],"
                        + "\"spaceIds\":[\"00000000-0000-4000-8000-000000000001\"]} | spaceIds | Spaces"
            })
    void rejectsRolesThenDepartmentThenSpaces_AC_005_12_AC_005_13(String body, String field, String label)
            throws Exception {
        error(body, field, "MSG01", HttpStatus.BAD_REQUEST, Map.of("field_name", label));
    }

    @Test
    void rejectsFourthManager_AC_005_13() throws Exception {
        UUID id = UUID.randomUUID();
        when(repository.lockActiveSpaces(List.of(id)))
                .thenReturn(List.of(new UserCreationRepository.Space(1L, id, "Wiki")));
        when(repository.managerCount(1L)).thenReturn(3L);
        error(
                mapper.writeValueAsString(
                        Map.of("email", "a@acme.test", "roles", List.of("KNOWLEDGE_MANAGER"), "spaceIds", List.of(id))),
                "spaceIds",
                "MSG117",
                HttpStatus.CONFLICT,
                Map.of("space_name", "Wiki"));
    }

    @Test
    void registryRefusalDoesNotInsert_AC_005_16() throws Exception {
        JsonNode body = json("{\"email\":\"a@acme.test\",\"roles\":[]}");
        assertThatThrownBy(() -> service.create(body)).isInstanceOfSatisfying(FieldMessageCodeException.class, e -> {
            assertThat(e.getCode()).isEqualTo("MSG155");
            assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(e.getField()).isEqualTo("email");
            assertThat(e.getParams()).isEmpty();
        });
        verify(repository, never()).insertAccount(any(), anyString(), any());
    }

    @Test
    void passesAnInsertFailureOnAndClaimsOnce_AC_005_16() throws Exception {
        when(registry.claim(workspace, "a@acme.test")).thenReturn(true);
        IllegalStateException insertFailure = new IllegalStateException("failed");
        when(repository.insertAccount(any(), anyString(), any())).thenThrow(insertFailure);
        JsonNode body = json("{\"email\":\"a@acme.test\",\"roles\":[]}");
        assertThatThrownBy(() -> service.create(body)).isSameAs(insertFailure);
        verify(registry).claim(workspace, "a@acme.test");
        verifyNoInteractions(audit);
    }

    @Test
    void usesFallbackOnlyWithoutLookupDomain_AC_005_15() {
        CompanyDomainFallback fallback = () -> "fallback.test";
        service = new UserCreationServiceImpl(scope, lookup, Optional.of(fallback), repository, registry, audit, users);
        assertThat(service.creationOptions().companyDomain()).isEqualTo("ACME.TEST");
        when(lookup.findById(workspace)).thenReturn(Optional.empty());
        assertThat(service.creationOptions().companyDomain()).isEqualTo("fallback.test");
        when(lookup.findById(workspace))
                .thenReturn(Optional.of(
                        new WorkspaceRef(workspace, "site", "  ", WorkspaceRef.Status.ACTIVE, "acme", null)));
        assertThat(service.creationOptions().companyDomain()).isEqualTo("fallback.test");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void failsWithoutCompanyDomain_AC_005_15(boolean blankFallback) throws Exception {
        when(lookup.findById(workspace)).thenReturn(Optional.empty());
        service = new UserCreationServiceImpl(
                scope,
                lookup,
                blankFallback ? Optional.of(() -> "   ") : Optional.empty(),
                repository,
                registry,
                audit,
                users);
        assertThatThrownBy(() -> service.creationOptions()).isInstanceOf(IllegalStateException.class);
        JsonNode body = json("{\"email\":\"a@acme.test\",\"roles\":[]}");
        assertThatThrownBy(() -> service.create(body)).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(registry);
    }

    @Test
    void normalizesEmailRetainsEmployeeAndAuditsSuccessfulCreation_AC_005_9_AC_005_17() throws Exception {
        when(registry.claim(workspace, "a@acme.test")).thenReturn(true);
        when(repository.insertAccount(any(), anyString(), any())).thenReturn(true);
        when(users.findById(any()))
                .thenAnswer(call -> new UserAccountResponse(
                        call.getArgument(0),
                        null,
                        "a@acme.test",
                        List.of(Role.EMPLOYEE, Role.ADMIN),
                        List.of(),
                        AccountStatus.ACTIVE,
                        null,
                        AccountSource.T_SOLVE,
                        null,
                        false));
        JsonNode body = json(
                "{\"email\":\" A@ACME.TEST \",\"roles\":[\"ADMIN\",\"ADMIN\"],\"departmentIds\":null,\"spaceIds\":null}");
        UserAccountResponse response = service.create(body);
        assertThat(response.email()).isEqualTo("a@acme.test");
        assertThat(response.roles()).containsExactly(Role.EMPLOYEE, Role.ADMIN);
        assertThat(response.fullName()).isNull();
        assertThat(response.lastSignInAt()).isNull();
        verify(repository).insertRoles(response.id(), List.of(Role.EMPLOYEE, Role.ADMIN));
        var details = new java.util.HashMap<String, Object>();
        details.put("roles", List.of(Role.EMPLOYEE, Role.ADMIN));
        details.put("departmentIds", List.of());
        details.put("spaceIds", List.of());
        verify(audit).record(AuditAction.ROLE_CHANGE, "USER", response.id(), details);
    }

    @Test
    void refusesAnEmailConflictAtInsert_AC_005_11() throws Exception {
        when(registry.claim(workspace, "a@acme.test")).thenReturn(true);
        JsonNode body = json("{\"email\":\"a@acme.test\",\"roles\":[]}");
        assertThatThrownBy(() -> service.create(body)).isInstanceOfSatisfying(FieldMessageCodeException.class, e -> {
            assertThat(e.getCode()).isEqualTo("MSG11");
            assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
        });
    }

    @Test
    void passesASpaceInsertFailureOn_AC_005_16() throws Exception {
        UUID id = UUID.randomUUID();
        when(repository.lockActiveSpaces(List.of(id)))
                .thenReturn(List.of(new UserCreationRepository.Space(1L, id, "Wiki")));
        when(registry.claim(workspace, "a@acme.test")).thenReturn(true);
        when(repository.insertAccount(any(), anyString(), any())).thenReturn(true);
        JsonNode body = json(mapper.writeValueAsString(
                Map.of("email", "a@acme.test", "roles", List.of("KNOWLEDGE_MANAGER"), "spaceIds", List.of(id))));
        var failure = new org.springframework.dao.DataIntegrityViolationException("insert failed");
        org.mockito.Mockito.doThrow(failure).when(repository).insertManager(org.mockito.ArgumentMatchers.eq(1L), any());
        assertThatThrownBy(() -> service.create(body)).isSameAs(failure);
        verifyNoInteractions(audit);
    }

    @Test
    void acceptsThirdManagerAfterLockingSpace_AC_005_13() throws Exception {
        UUID id = UUID.randomUUID();
        when(repository.lockActiveSpaces(List.of(id)))
                .thenReturn(List.of(new UserCreationRepository.Space(1L, id, "Wiki")));
        when(repository.managerCount(1L)).thenReturn(2L);
        when(registry.claim(workspace, "third@acme.test")).thenReturn(true);
        when(repository.insertAccount(any(), anyString(), any())).thenReturn(true);
        service.create(mapper.valueToTree(
                Map.of("email", "third@acme.test", "roles", List.of("KNOWLEDGE_MANAGER"), "spaceIds", List.of(id))));
        var order = org.mockito.Mockito.inOrder(repository);
        order.verify(repository).lockActiveSpaces(List.of(id));
        order.verify(repository).managerCount(1L);
        order.verify(repository).insertAccount(any(), anyString(), any());
        verify(repository).insertManager(org.mockito.ArgumentMatchers.eq(1L), any());
    }
}

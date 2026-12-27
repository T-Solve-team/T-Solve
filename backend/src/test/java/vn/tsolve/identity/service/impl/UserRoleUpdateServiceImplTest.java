package vn.tsolve.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.CodedException;
import vn.tsolve.common.exception.MessageCodeException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.identity.account.AccountSource;
import vn.tsolve.identity.account.AccountStatus;
import vn.tsolve.identity.account.DeactivationReason;
import vn.tsolve.identity.dto.DepartmentRefResponse;
import vn.tsolve.identity.dto.SpaceRefResponse;
import vn.tsolve.identity.dto.UserAccountResponse;
import vn.tsolve.identity.dto.UserDetailResponse;
import vn.tsolve.identity.dto.UserHandoverOptionsResponse;
import vn.tsolve.identity.repository.UserDetailRepository;
import vn.tsolve.identity.repository.UserRoleUpdateRepository;
import vn.tsolve.identity.service.UserDetailService;
import vn.tsolve.identity.signin.port.TenantScope;

class UserRoleUpdateServiceImplTest {
    private final TenantScope scope = mock(TenantScope.class);
    private final UserDetailRepository read = mock(UserDetailRepository.class);
    private final UserRoleUpdateRepository write = mock(UserRoleUpdateRepository.class);
    private final UserDetailService detail = mock(UserDetailService.class);
    private final AuditService audit = mock(AuditService.class);
    private final UserRoleUpdateServiceImpl service = new UserRoleUpdateServiceImpl(scope, read, write, detail, audit);
    private final UUID target = UUID.randomUUID();
    private final UUID departmentId = UUID.randomUUID();
    private final UUID spaceId = UUID.randomUUID();
    private final UUID secondSpaceId = UUID.randomUUID();
    private final UUID recipientId = UUID.randomUUID();
    private final TSolveUser caller =
            new TSolveUser(UUID.randomUUID(), "admin@example.test", "Admin", Set.of(Role.ADMIN));
    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setup() {
        when(scope.currentWorkspaceId()).thenReturn(UUID.randomUUID());
        when(write.lockTarget(target)).thenReturn(true);
        when(write.areActiveDepartments(any())).thenReturn(true);
        account(List.of(Role.EMPLOYEE));
        when(read.spaceHandoverOptions(target)).thenReturn(List.of());
        when(write.soleManagedSpaces(eq(target), any())).thenAnswer(call -> {
            Collection<UUID> candidates = call.getArgument(1);
            return read.spaceHandoverOptions(target).stream()
                    .map(item -> item.space().spaceId())
                    .filter(candidates::contains)
                    .toList();
        });
    }

    private void account(List<Role> roles) {
        when(read.account(target))
                .thenReturn(Optional.of(new UserAccountResponse(
                        target,
                        "Target",
                        "target@example.test",
                        roles,
                        List.of(),
                        AccountStatus.ACTIVE,
                        null,
                        AccountSource.T_SOLVE,
                        null,
                        false)));
    }

    private void jiraAccount() {
        when(read.account(target))
                .thenReturn(Optional.of(new UserAccountResponse(
                        target,
                        "Target",
                        "target@example.test",
                        List.of(Role.EMPLOYEE),
                        List.of(new DepartmentRefResponse(departmentId, "Support")),
                        AccountStatus.ACTIVE,
                        null,
                        AccountSource.JIRA,
                        null,
                        false)));
    }

    private JsonNode json(String value) throws Exception {
        return value == null ? null : mapper.readTree(value);
    }

    private void failure(String body, String code, String field, Map<String, Object> params) throws Exception {
        failure(body, code, field, params, caller);
    }

    private void failure(String body, String code, String field, Map<String, Object> params, TSolveUser actor)
            throws Exception {
        JsonNode node = json(body);
        assertThatThrownBy(() -> service.update(target, node, actor))
                .isInstanceOf(CodedException.class)
                .satisfies(error -> {
                    CodedException coded = (CodedException) error;
                    assertThat(coded.getCode()).isEqualTo(code);
                    assertThat(coded.getField()).isEqualTo(field);
                    assertThat(coded.getParams()).isEqualTo(params);
                    if (coded instanceof MessageCodeException message) {
                        assertThat(message.getStatus())
                                .isEqualTo(
                                        code.equals("MSG06") || code.equals("MSG01")
                                                ? HttpStatus.BAD_REQUEST
                                                : HttpStatus.CONFLICT);
                    } else if (!(coded instanceof BusinessRuleException)) {
                        assertThat(coded).isInstanceOf(NotFoundException.class);
                    }
                });
        verify(write, never()).replaceAssignments(any(), any(), any(), any(), anyBoolean());
        verify(write, never()).transferSpace(any(), any());
        verifyNoInteractions(audit, detail);
    }

    private ObjectNode body(Role... roles) {
        ObjectNode body = mapper.createObjectNode();
        var array = body.putArray("roles");
        for (Role role : roles) array.add(role.name());
        body.putArray("departmentIds");
        body.putArray("spaceIds");
        return body;
    }

    private ObjectNode body(List<UUID> departments, Role... roles) {
        ObjectNode body = body(roles);
        departments.forEach(id -> body.withArray("departmentIds").add(id.toString()));
        return body;
    }

    private UserAccountResponse recipient(Role role) {
        return new UserAccountResponse(
                recipientId,
                "Recipient",
                "recipient@example.test",
                List.of(Role.EMPLOYEE, role),
                List.of(new DepartmentRefResponse(departmentId, "Support")),
                AccountStatus.ACTIVE,
                null,
                AccountSource.T_SOLVE,
                null,
                false);
    }

    private UserHandoverOptionsResponse.SpaceOption spaceOption(UUID id, List<UserAccountResponse> recipients) {
        return new UserHandoverOptionsResponse.SpaceOption(new SpaceRefResponse(id, "Support space"), recipients);
    }

    @Test
    void checksUnknownTargetBeforeBody_AC_007_11() throws Exception {
        when(write.lockTarget(target)).thenReturn(false);
        failure("[]", "MSG04", null, Map.of());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(
            strings = {
                "[]",
                "{\"roles\":[],\"departmentIds\":[],\"spaceIds\":[],\"projectHandovers\":[{\"projectId\":3,\"recipientId\":\"x\"}]}",
                "{\"roles\":[],\"departmentIds\":[],\"spaceIds\":[],\"spaceHandovers\":null}"
            })
    void rejectsMalformedBodyOrHandoverShape_AC_007_12(String body) throws Exception {
        failure(body, "MSG06", null, Map.of());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{}",
                "{\"roles\":\"ADMIN\"}",
                "{\"roles\":[\"INVALID\"]}",
                "{\"roles\":[123]}",
                "{\"roles\":[\"PROJECT_MANAGER\"],\"departmentIds\":[]}",
                "{\"roles\":[\"TICKET_RESOLVER\"],\"departmentIds\":[],\"spaceIds\":[]}"
            })
    void rejectsInvalidRolesBeforeDepartment_AC_007_13(String body) throws Exception {
        failure(body, "MSG01", "roles", Map.of("field_name", "Roles"));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"roles\":[]}",
                "{\"roles\":[],\"departmentIds\":[\"not-a-uuid\"],\"spaceIds\":[]}",
                "{\"roles\":[],\"departmentIds\":null,\"spaceIds\":[]}",
                "{\"roles\":[],\"departmentIds\":[null],\"spaceIds\":[]}",
                "{\"roles\":[],\"departmentIds\":42,\"spaceIds\":[]}",
                "duplicateDepartment",
                "unknownDepartment"
            })
    void rejectsInvalidDepartmentBeforeSpaces_AC_007_13(String scenario) throws Exception {
        String payload = scenario;
        if ("unknownDepartment".equals(scenario)) {
            when(write.areActiveDepartments(List.of(departmentId))).thenReturn(false);
            payload = body(List.of(departmentId)).toString();
        } else if ("duplicateDepartment".equals(scenario)) {
            payload = body(List.of(departmentId, departmentId)).toString();
        }
        failure(payload, "MSG01", "departmentIds", Map.of("field_name", "Department"));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "missingSpaces",
                "kmWithoutSpaces",
                "nonTextualSpace",
                "unknownSpace",
                "duplicateSpace",
                "spaceWithoutKm",
                "newHiddenSpace"
            })
    void rejectsInvalidSpaces_AC_007_14(String scenario) throws Exception {
        String payload;
        switch (scenario) {
            case "missingSpaces" -> payload = "{\"roles\":[],\"departmentIds\":[]}";
            case "kmWithoutSpaces" ->
                payload = "{\"roles\":[\"KNOWLEDGE_MANAGER\"],\"departmentIds\":[],\"spaceIds\":[]}";
            case "nonTextualSpace" ->
                payload = "{\"roles\":[\"KNOWLEDGE_MANAGER\"],\"departmentIds\":[],\"spaceIds\":[123]}";
            case "unknownSpace" -> {
                ObjectNode node = body(Role.KNOWLEDGE_MANAGER);
                node.withArray("spaceIds").add(spaceId.toString());
                payload = node.toString();
            }
            case "duplicateSpace" -> {
                when(write.spaces())
                        .thenReturn(
                                List.of(new UserRoleUpdateRepository.Space(spaceId, "Support space", true, List.of())));
                ObjectNode node = body(Role.KNOWLEDGE_MANAGER);
                node.withArray("spaceIds").add(spaceId.toString()).add(spaceId.toString());
                payload = node.toString();
            }
            case "spaceWithoutKm" -> {
                when(write.spaces())
                        .thenReturn(
                                List.of(new UserRoleUpdateRepository.Space(spaceId, "Support space", true, List.of())));
                ObjectNode node = body();
                node.withArray("spaceIds").add(spaceId.toString());
                payload = node.toString();
            }
            case "newHiddenSpace" -> {
                when(write.spaces())
                        .thenReturn(List.of(
                                new UserRoleUpdateRepository.Space(spaceId, "Support space", false, List.of())));
                ObjectNode node = body(Role.KNOWLEDGE_MANAGER);
                node.withArray("spaceIds").add(spaceId.toString());
                payload = node.toString();
            }
            default -> throw new AssertionError(scenario);
        }
        failure(payload, "MSG01", "spaceIds", Map.of("field_name", "Spaces"));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "unrelatedProject",
                "missingSpaceChoice",
                "duplicateSpaceExtraCount",
                "duplicateSpaceSameCount",
                "ineligibleRecipient",
                "nonUuidRecipient"
            })
    void rejectsInvalidHandoverChoices_AC_007_17(String scenario) throws Exception {
        String payload;
        switch (scenario) {
            case "unrelatedProject" ->
                payload =
                        "{\"roles\":[],\"departmentIds\":[],\"spaceIds\":[],\"projectHandovers\":[{\"projectId\":\"x\",\"recipientId\":\"y\"}]}";
            case "missingSpaceChoice" -> {
                when(read.spaceHandoverOptions(target))
                        .thenReturn(List.of(spaceOption(spaceId, List.of(recipient(Role.KNOWLEDGE_MANAGER)))));
                payload = body().toString();
            }
            case "duplicateSpaceExtraCount" -> {
                when(read.spaceHandoverOptions(target))
                        .thenReturn(List.of(spaceOption(spaceId, List.of(recipient(Role.KNOWLEDGE_MANAGER)))));
                ObjectNode node = body();
                var choices = node.putArray("spaceHandovers");
                choices.addObject().put("spaceId", spaceId.toString()).put("recipientId", recipientId.toString());
                choices.add(choices.get(0).deepCopy());
                payload = node.toString();
            }
            case "duplicateSpaceSameCount" -> {
                var recipients = List.of(recipient(Role.KNOWLEDGE_MANAGER));
                when(read.spaceHandoverOptions(target))
                        .thenReturn(List.of(spaceOption(spaceId, recipients), spaceOption(secondSpaceId, recipients)));
                ObjectNode node = body();
                var choices = node.putArray("spaceHandovers");
                choices.addObject().put("spaceId", spaceId.toString()).put("recipientId", recipientId.toString());
                choices.add(choices.get(0).deepCopy());
                payload = node.toString();
            }
            case "ineligibleRecipient" -> {
                when(read.spaceHandoverOptions(target))
                        .thenReturn(List.of(spaceOption(spaceId, List.of(recipient(Role.KNOWLEDGE_MANAGER)))));
                ObjectNode node = body();
                node.putArray("spaceHandovers")
                        .addObject()
                        .put("spaceId", spaceId.toString())
                        .put("recipientId", target.toString());
                payload = node.toString();
            }
            case "nonUuidRecipient" -> {
                when(read.spaceHandoverOptions(target))
                        .thenReturn(List.of(spaceOption(spaceId, List.of(recipient(Role.KNOWLEDGE_MANAGER)))));
                ObjectNode node = body();
                node.putArray("spaceHandovers")
                        .addObject()
                        .put("spaceId", spaceId.toString())
                        .put("recipientId", "not-a-uuid");
                payload = node.toString();
            }
            default -> throw new AssertionError(scenario);
        }
        failure(payload, "MSG01", null, Map.of("field_name", "Hand Over Responsibilities"));
    }

    @Test
    void lastAdminWinsOverSelfAndMalformedHandover_AC_007_15() throws Exception {
        account(List.of(Role.EMPLOYEE, Role.ADMIN));
        when(write.activeAdminCount()).thenReturn(1L);
        failure(
                "{\"roles\":[],\"departmentIds\":[],\"spaceIds\":[],\"spaceHandovers\":1}",
                "MSG56",
                null,
                Map.of(),
                new TSolveUser(target, "target@example.test", "Target", Set.of(Role.ADMIN)));
        verify(write).lockActiveAdmins();
    }

    @Test
    void refusesUnboundWorkspaceBeforeAnyRead_AC_007_22() throws Exception {
        when(scope.currentWorkspaceId()).thenThrow(new IllegalStateException("unbound"));
        JsonNode body = json("{}");
        assertThatThrownBy(() -> service.update(target, body, caller)).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(write);
    }

    @Test
    void retainsAlreadyManagedHiddenSpace_AC_007_14() {
        when(write.spaces())
                .thenReturn(List.of(
                        new UserRoleUpdateRepository.Space(spaceId, "Support space", false, List.of(target)),
                        new UserRoleUpdateRepository.Space(secondSpaceId, "Other space", true, List.of())));
        ObjectNode body = body(Role.KNOWLEDGE_MANAGER);
        body.withArray("spaceIds").add(spaceId.toString());
        service.update(target, body, caller);
        verify(write).replaceAssignments(eq(target), any(), eq(List.of()), eq(List.of(spaceId)), eq(true));
    }

    @Test
    void rejectsFullSpaceBeforeAdminAndHandover_AC_007_14() throws Exception {
        account(List.of(Role.EMPLOYEE, Role.ADMIN));
        when(write.spaces())
                .thenReturn(List.of(new UserRoleUpdateRepository.Space(
                        spaceId, "Support space", true, List.of(recipientId, UUID.randomUUID(), UUID.randomUUID()))));
        ObjectNode body = body(Role.KNOWLEDGE_MANAGER);
        body.withArray("spaceIds").add(spaceId.toString());
        body.put("spaceHandovers", "wrong");
        failure(body.toString(), "MSG117", "spaceIds", Map.of("space_name", "Support space"));
        verify(write, never()).lockActiveAdmins();
        verify(write).lockSpaces(List.of(spaceId));
    }

    @Test
    void rejectsSelfAdminRemovalBeforeMalformedHandover_AC_007_15() throws Exception {
        account(List.of(Role.EMPLOYEE, Role.ADMIN));
        when(write.activeAdminCount()).thenReturn(2L);
        ObjectNode body = body();
        body.put("projectHandovers", false);
        failure(
                body.toString(),
                "MSG113",
                null,
                Map.of(),
                new TSolveUser(target, "target@example.test", "Target", Set.of(Role.ADMIN)));
    }

    @Test
    void keepingAdminSkipsRemovalGuards_AC_007_15() {
        account(List.of(Role.EMPLOYEE, Role.ADMIN));
        service.update(
                target, body(Role.ADMIN), new TSolveUser(target, "target@example.test", "Target", Set.of(Role.ADMIN)));
        verify(write, never()).lockActiveAdmins();
        verify(write, never()).activeAdminCount();
    }

    @Test
    void deactivatedAdminMayLoseRoleWhenOneActiveAdminRemains_AC_007_15() {
        when(read.account(target))
                .thenReturn(Optional.of(new UserAccountResponse(
                        target,
                        "Target",
                        "target@example.test",
                        List.of(Role.EMPLOYEE, Role.ADMIN),
                        List.of(),
                        AccountStatus.DEACTIVATED,
                        null,
                        AccountSource.T_SOLVE,
                        DeactivationReason.ADMIN,
                        false)));
        when(write.activeAdminCount()).thenReturn(1L);
        service.update(target, body(), caller);
        verify(write).replaceAssignments(eq(target), any(), eq(List.of()), eq(List.of()), eq(true));
    }

    @Test
    void rejectsSpaceWithoutRecipientBeforeChoiceError_AC_007_17() throws Exception {
        when(read.spaceHandoverOptions(target)).thenReturn(List.of(spaceOption(spaceId, List.of())));
        failure(body().toString(), "MSG118", null, Map.of());
    }

    @Test
    void retainedSpaceDoesNotRequireHandover_AC_007_16() {
        when(write.spaces())
                .thenReturn(
                        List.of(new UserRoleUpdateRepository.Space(spaceId, "Support space", true, List.of(target))));
        when(read.spaceHandoverOptions(target)).thenReturn(List.of(spaceOption(spaceId, List.of())));
        ObjectNode body = body(Role.KNOWLEDGE_MANAGER);
        body.withArray("spaceIds").add(spaceId.toString());
        service.update(target, body, caller);
        verify(write, never()).transferSpace(any(), any());
    }

    @Test
    void storesSeveralDepartmentsAsSentAndDeduplicatesRoles_AC_007_10() {
        List<UUID> departments = List.of(departmentId, UUID.randomUUID());
        ObjectNode body = body(departments, Role.EMPLOYEE, Role.ADMIN, Role.ADMIN);
        service.update(target, body, caller);
        ArgumentCaptor<Collection<Role>> roles = ArgumentCaptor.captor();
        verify(write).replaceAssignments(eq(target), roles.capture(), eq(departments), eq(List.of()), eq(true));
        assertThat(roles.getValue()).containsExactlyInAnyOrder(Role.EMPLOYEE, Role.ADMIN);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void preservesJiraAccountDepartmentWhenUnchangedOrOmitted_AC_007_13(boolean sendSameDepartment) {
        jiraAccount();
        ObjectNode node = mapper.createObjectNode();
        node.putArray("roles");
        if (sendSameDepartment) {
            node.putArray("departmentIds").add(departmentId.toString());
        }
        node.putArray("spaceIds");

        service.update(target, node, caller);

        verify(write, never()).areActiveDepartments(any());
        verify(write).replaceAssignments(eq(target), any(), eq(List.of(departmentId)), eq(List.of()), eq(false));
    }

    @Test
    void rejectsChangingDepartmentOfJiraAccount_AC_007_13() throws Exception {
        jiraAccount();
        ObjectNode node = body(List.of(departmentId, UUID.randomUUID()));
        failure(node.toString(), "MSG01", "departmentIds", Map.of("field_name", "Department"));
    }

    @Test
    void rechecksRecipientsOnlyAfterLockingThem_AC_007_17() {
        when(read.spaceHandoverOptions(target))
                .thenReturn(List.of(spaceOption(spaceId, List.of(recipient(Role.KNOWLEDGE_MANAGER)))));
        ObjectNode request = body();
        request.putArray("spaceHandovers")
                .addObject()
                .put("spaceId", spaceId.toString())
                .put("recipientId", recipientId.toString());
        service.update(target, request, caller);
        var order = inOrder(write, read);
        order.verify(write).lockRecipients(Set.of(recipientId));
        order.verify(read).spaceHandoverOptions(target);
        order.verify(write).transferSpace(spaceId, recipientId);
    }

    @Test
    void recordsOneAuditWithBeforeAfterAndHandoverHistory_AC_007_21() {
        account(List.of(Role.EMPLOYEE, Role.PROJECT_MANAGER, Role.KNOWLEDGE_MANAGER, Role.TICKET_RESOLVER));
        when(read.spaceHandoverOptions(target))
                .thenReturn(List.of(spaceOption(spaceId, List.of(recipient(Role.KNOWLEDGE_MANAGER)))));
        ObjectNode body = body(Role.PROJECT_MANAGER, Role.TICKET_RESOLVER);
        body.putArray("spaceHandovers")
                .addObject()
                .put("spaceId", spaceId.toString())
                .put("recipientId", recipientId.toString());
        UserDetailResponse response = UserDetailResponse.from(
                new UserAccountResponse(
                        target,
                        "Target",
                        "target@example.test",
                        List.of(Role.EMPLOYEE),
                        List.of(),
                        AccountStatus.ACTIVE,
                        null,
                        AccountSource.T_SOLVE,
                        null,
                        false),
                false,
                List.of(),
                List.of(),
                List.of());
        when(detail.getDetail(target, caller)).thenReturn(response);
        assertThat(service.update(target, body, caller)).isSameAs(response);
        ArgumentCaptor<Map<String, Object>> details = ArgumentCaptor.captor();
        verify(audit).record(eq(AuditAction.ROLE_CHANGE), eq("USER"), eq(target), details.capture());
        Map<String, Object> event = details.getValue();
        assertThat(event).containsKeys("before", "after", "projectHandovers", "spaceHandovers", "removedProjectIds");
        assertThat(event.get("before")).isInstanceOf(Map.class);
        assertThat(event.get("after")).isInstanceOf(Map.class);
        Map<?, ?> before = (Map<?, ?>) event.get("before");
        Map<?, ?> after = (Map<?, ?>) event.get("after");
        assertThat(before.get("roles"))
                .isEqualTo(List.of(Role.EMPLOYEE, Role.PROJECT_MANAGER, Role.KNOWLEDGE_MANAGER, Role.TICKET_RESOLVER));
        assertThat(before.get("departmentIds")).isEqualTo(List.of());
        assertThat(before.get("spaceIds")).isEqualTo(List.of(spaceId));
        assertThat((List<?>) after.get("roles"))
                .isEqualTo(List.of(Role.EMPLOYEE, Role.TICKET_RESOLVER, Role.PROJECT_MANAGER));
        assertThat(after.get("departmentIds")).isEqualTo(List.of());
        assertThat(after.get("spaceIds")).isEqualTo(List.of());
        assertThat((Collection<?>) event.get("projectHandovers")).isEmpty();
        assertThat((Collection<?>) event.get("removedProjectIds")).isEmpty();
        assertThat((Collection<?>) event.get("spaceHandovers")).hasSize(1);
        verify(write).transferSpace(spaceId, recipientId);
    }

    @Test
    void acceptsCoManagerAndRetainsOwnPlaceAtCap_AC_007_14() {
        for (List<UUID> managers : List.of(List.of(recipientId), List.of(target, recipientId, UUID.randomUUID()))) {
            when(write.spaces())
                    .thenReturn(List.of(new UserRoleUpdateRepository.Space(spaceId, "Support space", true, managers)));
            ObjectNode body = body(Role.KNOWLEDGE_MANAGER);
            body.withArray("spaceIds").add(spaceId.toString());
            service.update(target, body, caller);
        }
    }

    @Test
    void removingCoManagedSpaceNeedsNoHandover_AC_007_16_AC_007_19() {
        when(read.spaceHandoverOptions(target)).thenReturn(List.of(spaceOption(spaceId, List.of())));
        doReturn(List.of()).when(write).soleManagedSpaces(eq(target), any());
        service.update(target, body(), caller);
        verify(write).soleManagedSpaces(target, List.of(spaceId));
        verify(write).replaceAssignments(eq(target), any(), eq(List.of()), eq(List.of()), eq(true));
        verify(write, never()).transferSpace(any(), any());
    }
}

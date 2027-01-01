package vn.tsolve.workspace.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.persistence.EntityManager;
import java.sql.SQLException;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.common.exception.InvalidFieldsException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.workspace.WorkingHoursSettings;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.workspace.config.JiraAppRelease;
import vn.tsolve.workspace.dto.JiraAppToken;
import vn.tsolve.workspace.dto.WorkingHoursDto;
import vn.tsolve.workspace.dto.WorkspaceInfoMapper;
import vn.tsolve.workspace.dto.WorkspaceInfoResponse;
import vn.tsolve.workspace.dto.WorkspaceSetupRequest;
import vn.tsolve.workspace.dto.WorkspaceUpdateRequest;
import vn.tsolve.workspace.entity.WorkspaceInfo;
import vn.tsolve.workspace.repository.WorkspaceInfoRepository;
import vn.tsolve.workspace.service.JiraAppTokenService;
import vn.tsolve.workspace.site.JiraSiteLinkRefusedException;
import vn.tsolve.workspace.site.JiraSiteLinkRefusedException.Reason;
import vn.tsolve.workspace.site.JiraSiteLinker;

class WorkspaceServiceImplTest {
    private static final String SITE = "https://fake.atlassian.net";
    private static final String CLOUD_ID = "1324a887-45db-1bf4-1e99-ef0ff456d421";
    private static final String INSTALL = "https://developer.atlassian.com/console/install/fake";
    private static final Instant RECEIVED = Instant.parse("2026-11-17T03:00:00Z");
    private static final WorkingHoursDto DEFAULT_HOURS = WorkingHoursDto.of(WorkingHoursSettings.DEFAULT);
    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules();
    private static final Map<String, Object> DEFAULT_AUDIT = Map.of(
            "start",
            "08:00",
            "end",
            "17:00",
            "weekdays",
            List.of("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY"),
            "timeZone",
            "Asia/Ho_Chi_Minh");

    private final UUID workspaceId = UUID.randomUUID();
    private final TenantScope scope = mock(TenantScope.class);
    private final WorkspaceInfoRepository repository = mock(WorkspaceInfoRepository.class);
    private final EntityManager entities = mock(EntityManager.class);
    private final JiraSiteLinker linker = mock(JiraSiteLinker.class);
    private final JiraAppTokenService tokens = mock(JiraAppTokenService.class);
    private final AuditService audit = mock(AuditService.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private WorkspaceServiceImpl service;

    @BeforeEach
    void setup() {
        when(scope.currentWorkspaceId()).thenReturn(workspaceId);
        when(linker.readCloudId(SITE)).thenReturn(CLOUD_ID);
        when(tokens.current(any())).thenReturn(Optional.empty());
        service = new WorkspaceServiceImpl(
                scope,
                repository,
                entities,
                linker,
                tokens,
                new JiraAppRelease(3, INSTALL),
                audit,
                Mappers.getMapper(WorkspaceInfoMapper.class),
                transactions);
    }

    private static ObjectNode valid() {
        return JSON.createObjectNode()
                .put("companyName", "Fake company")
                .put("jiraSiteUrl", " HTTPS://FAKE.ATLASSIAN.NET/ ");
    }

    private static ObjectNode withHours(ObjectNode request, String start, String end, String zone, String... days) {
        ObjectNode hours = request.putObject("workingHours")
                .put("start", start)
                .put("end", end)
                .put("timeZone", zone);
        var weekdays = hours.putArray("weekdays");
        for (String day : days) {
            weekdays.add(day);
        }
        return request;
    }

    private void error(JsonNode input, String field, String code, Map<String, Object> params) {
        assertThatThrownBy(() -> service.setup(input)).isInstanceOfSatisfying(FieldMessageCodeException.class, e -> {
            assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(e.getField()).isEqualTo(field);
            assertThat(e.getCode()).isEqualTo(code);
            assertThat(e.getParams()).isEqualTo(params);
            assertThat(e.getCause()).isNull();
        });
        verifyNoInteractions(entities, audit);
    }

    static Stream<JsonNode> validSetupInputs() {
        return Stream.of(
                valid(),
                valid().put("serviceAccountEmail", "not an email").put("serviceAccountToken", "obviously-fake"));
    }

    @ParameterizedTest
    @MethodSource("validSetupInputs")
    @DisplayName("AC-005.1 AC-005.6 AC-005.8 AC-005.12 AC-005.15 AC-016.2 reads cloud id outside transaction, links,"
            + " inserts, audits default hours and ignores old credentials")
    void insertsSetupInTransaction(JsonNode input) {
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        WorkspaceInfoResponse response = service.setup(input);
        var saved = ArgumentCaptor.forClass(WorkspaceInfo.class);
        var order = inOrder(repository, linker, transactions, entities, audit);
        order.verify(repository).count();
        order.verify(linker).readCloudId(SITE);
        order.verify(transactions).getTransaction(any());
        order.verify(linker).linkJiraSite(SITE);
        order.verify(entities).persist(saved.capture());
        order.verify(entities).flush();
        order.verify(audit)
                .record(
                        AuditAction.TRACKER_CONFIGURATION_CHANGE,
                        "WORKSPACE",
                        workspaceId,
                        Map.of("companyName", "Fake company", "jiraSiteUrl", SITE, "workingHours", DEFAULT_AUDIT));
        order.verify(transactions).commit(any());
        WorkspaceInfo row = saved.getValue();
        assertThat(row.getId()).isEqualTo(workspaceId);
        assertThat(row.getCompanyName()).isEqualTo("Fake company");
        assertThat(row.getJiraSiteAddress()).isEqualTo(SITE);
        assertThat(row.getJiraCloudId()).isEqualTo(CLOUD_ID);
        assertThat(row.getSignInProvider()).isEqualTo("GOOGLE");
        assertThat(row.getTokenExpiryDate()).isNull();
        assertThat(row.workingHours()).isEqualTo(WorkingHoursSettings.DEFAULT);
        assertThat(row.toString()).doesNotContain("obviously-fake");
        assertThat(response)
                .isEqualTo(new WorkspaceInfoResponse(
                        "Fake company", SITE, false, null, null, false, INSTALL, DEFAULT_HOURS));
    }

    private static ObjectNode withoutField(String field) {
        ObjectNode node = valid();
        node.remove(field);
        return node;
    }

    static Stream<Arguments> invalidSetupInputs() {
        Map<String, Object> companyRequired = Map.of("field_name", "Company name");
        Map<String, Object> siteRequired = Map.of("field_name", "Jira site address");
        return Stream.of(
                Arguments.of(null, null, "MSG03", Map.of()),
                Arguments.of(JSON.createArrayNode(), null, "MSG03", Map.of()),
                Arguments.of(withoutField("companyName"), "companyName", "MSG01", companyRequired),
                Arguments.of(valid().putNull("companyName"), "companyName", "MSG01", companyRequired),
                Arguments.of(valid().put("companyName", " \t\n "), "companyName", "MSG01", companyRequired),
                Arguments.of(valid().put("companyName", 42), "companyName", "MSG01", companyRequired),
                Arguments.of(withoutField("jiraSiteUrl"), "jiraSiteUrl", "MSG01", siteRequired),
                Arguments.of(valid().putNull("jiraSiteUrl"), "jiraSiteUrl", "MSG01", siteRequired),
                Arguments.of(valid().put("jiraSiteUrl", " \t\n "), "jiraSiteUrl", "MSG01", siteRequired),
                Arguments.of(valid().put("jiraSiteUrl", 42), "jiraSiteUrl", "MSG01", siteRequired),
                Arguments.of(
                        valid().put("companyName", "x".repeat(101)),
                        "companyName",
                        "MSG02",
                        Map.of("field_name", "Company name", "max_length", 100)),
                Arguments.of(
                        valid().put("jiraSiteUrl", "x".repeat(201)),
                        "jiraSiteUrl",
                        "MSG02",
                        Map.of("field_name", "Jira site address", "max_length", 200)),
                Arguments.of(valid().put("jiraSiteUrl", "https://localhost"), "jiraSiteUrl", "MSG61", Map.of()),
                Arguments.of(valid().put("jiraSiteUrl", "http://fake.atlassian.net"), "jiraSiteUrl", "MSG61", Map.of()),
                Arguments.of(valid().put("jiraSiteUrl", "https://169.254.169.254"), "jiraSiteUrl", "MSG61", Map.of()),
                Arguments.of(
                        valid().put("jiraSiteUrl", "https://fake.atlassian.net.evil.test"),
                        "jiraSiteUrl",
                        "MSG61",
                        Map.of()),
                Arguments.of(
                        valid().put("jiraSiteUrl", "https://fake.atlassian.net/path"),
                        "jiraSiteUrl",
                        "MSG61",
                        Map.of()));
    }

    @ParameterizedTest
    @MethodSource("invalidSetupInputs")
    @DisplayName("AC-005.2 AC-005.3 AC-005.5 rejects invalid setup bodies and fields before any call")
    void rejectsInvalidSetup(JsonNode input, String field, String code, Map<String, Object> params) {
        error(input, field, code, params);
        verifyNoInteractions(repository, linker);
    }

    static Stream<Arguments> refusedLinkReasons() {
        return Stream.of(
                Arguments.of(Reason.LINKED_ELSEWHERE, "MSG153", Map.of("tracker_name", "Jira")),
                Arguments.of(Reason.UNREADABLE, "MSG61", Map.of()));
    }

    @ParameterizedTest
    @MethodSource("refusedLinkReasons")
    @DisplayName(
            "AC-005.8 AC-005.9 AC-005.10 refused link rolls back the setup transaction and returns its field error")
    void rejectsRefusedLink(Reason reason, String code, Map<String, Object> params) {
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(linker.linkJiraSite(SITE)).thenThrow(new JiraSiteLinkRefusedException(reason));
        error(valid(), "jiraSiteUrl", code, params);
        verify(transactions).rollback(any());
        verify(transactions, never()).commit(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"UNREADABLE", "LINKED_ELSEWHERE"})
    @DisplayName("AC-005.14 an unreadable cloud id returns MSG61 without a link or a row")
    void rejectsUnreadableCloudId(String reason) {
        when(linker.readCloudId(SITE)).thenThrow(new JiraSiteLinkRefusedException(Reason.valueOf(reason)));
        error(valid(), "jiraSiteUrl", "MSG61", Map.of());
        verify(linker, never()).linkJiraSite(any());
    }

    @Test
    @DisplayName("AC-005.11 an existing row returns WORKSPACE_ALREADY_SET_UP before external calls")
    void rejectsExisting() {
        when(repository.count()).thenReturn(1L);
        assertThatThrownBy(() -> service.setup(valid()))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> assertThat(e.getCode())
                        .isEqualTo("WORKSPACE_ALREADY_SET_UP"));
        verifyNoInteractions(linker, entities, audit);
    }

    @ParameterizedTest
    @ValueSource(strings = {"uq_workspace_singleton", "pk_workspace_info"})
    @DisplayName("AC-005.11 concurrent singleton or primary key insert violation returns a safe conflict")
    void rejectsConcurrentInsert(String constraint) {
        doThrow(new ConstraintViolationException(
                        "fake database error", new SQLException("fake database error", "23505"), constraint))
                .when(entities)
                .flush();
        assertThatThrownBy(() -> service.setup(valid())).isInstanceOfSatisfying(BusinessRuleException.class, e -> {
            assertThat(e.getCode()).isEqualTo("WORKSPACE_ALREADY_SET_UP");
            assertThat(e.getCause()).isNull();
        });
        verifyNoInteractions(audit);
    }

    @ParameterizedTest
    @CsvSource({"23514,ck_workspace_singleton", "23505,uq_other"})
    @DisplayName("AC-005.11 unrelated integrity failures are not mislabeled as already set up")
    void preservesOtherFailure(String sqlState, String constraint) {
        var failure = new ConstraintViolationException(
                "fake database error", new SQLException("check", sqlState), constraint);
        doThrow(failure).when(entities).flush();
        assertThatThrownBy(() -> service.setup(valid())).isSameAs(failure);
        verifyNoInteractions(audit);
    }

    static Stream<ThrowingCallable> malformedBodies() {
        List<String> bodies = List.of("null", "[]", "42", "{} {}", "{", "");
        return Stream.concat(
                Stream.concat(
                        Stream.of((ThrowingCallable) () -> WorkspaceSetupRequest.parse(null, JSON)),
                        bodies.stream().map(body -> (ThrowingCallable) () -> WorkspaceSetupRequest.parse(body, JSON))),
                bodies.stream().map(body -> (ThrowingCallable) () -> WorkspaceUpdateRequest.parse(body, JSON)));
    }

    @ParameterizedTest
    @MethodSource("malformedBodies")
    @DisplayName("AC-005.2 AC-007.3 malformed or non-object setup and update bodies return safe MSG03")
    void rejectsMalformedBody(ThrowingCallable parse) {
        assertThatThrownBy(parse).isInstanceOfSatisfying(FieldMessageCodeException.class, e -> {
            assertThat(e.getCode()).isEqualTo("MSG03");
            assertThat(e.getCause()).isNull();
        });
    }

    static Stream<Arguments> workspaceReadCases() {
        return Stream.of(
                Arguments.of(
                        Optional.of(new JiraAppToken(
                                "obviously-fake-app-token", CLOUD_ID, RECEIVED, RECEIVED.plusSeconds(3600))),
                        new WorkspaceInfoResponse(
                                "Fake company", SITE, true, RECEIVED, null, false, INSTALL, DEFAULT_HOURS)),
                Arguments.of(
                        Optional.of(new JiraAppToken(
                                "obviously-fake-app-token",
                                CLOUD_ID,
                                RECEIVED,
                                RECEIVED.plusSeconds(3600),
                                "2.31.0",
                                "installation-1")),
                        new WorkspaceInfoResponse(
                                "Fake company", SITE, true, RECEIVED, "2.31.0", true, INSTALL, DEFAULT_HOURS)),
                Arguments.of(
                        Optional.empty(),
                        new WorkspaceInfoResponse(
                                "Fake company", SITE, false, null, null, false, INSTALL, DEFAULT_HOURS)));
    }

    @ParameterizedTest
    @MethodSource("workspaceReadCases")
    @DisplayName(
            "AC-006.2 AC-006.6 AC-016.1 AC-023.2 AC-023.3 AC-023.4 reads the public fields, the Jira App status and"
                    + " the hours, no token")
    void readsWorkspaceWithJiraAppStatus(Optional<JiraAppToken> token, WorkspaceInfoResponse expected)
            throws Exception {
        when(repository.findById(workspaceId))
                .thenReturn(Optional.of(new WorkspaceInfo(workspaceId, "Fake company", SITE, CLOUD_ID)));
        when(tokens.current(workspaceId)).thenReturn(token);
        WorkspaceInfoResponse response = service.get();
        assertThat(response).isEqualTo(expected);
        assertThat(JSON.writeValueAsString(response)).doesNotContain("obviously-fake-app-token", CLOUD_ID);
    }

    static Stream<Consumer<WorkspaceServiceImpl>> missingWorkspaceCalls() {
        return Stream.of(
                WorkspaceServiceImpl::get,
                svc -> svc.update(JSON.createObjectNode().put("companyName", "Renamed")));
    }

    @ParameterizedTest
    @MethodSource("missingWorkspaceCalls")
    @DisplayName("AC-006.3 AC-007.9 absent Workspace information returns MSG60 without external calls or changes")
    void rejectsMissingWorkspace(Consumer<WorkspaceServiceImpl> call) {
        assertThatThrownBy(() -> call.accept(service))
                .isInstanceOfSatisfying(
                        NotFoundException.class, e -> assertThat(e.getCode()).isEqualTo("MSG60"));
        verify(repository, never()).save(any());
        verifyNoInteractions(linker, entities, audit, transactions);
    }

    private WorkspaceInfo storedWorkspace() {
        var stored = new WorkspaceInfo(workspaceId, "Fake company", SITE, CLOUD_ID);
        when(repository.findById(workspaceId)).thenReturn(Optional.of(stored));
        when(repository.save(any(WorkspaceInfo.class))).thenAnswer(call -> call.getArgument(0));
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        return stored;
    }

    private void updateError(JsonNode input, String field, String code, Map<String, Object> params) {
        assertThatThrownBy(() -> service.update(input)).isInstanceOfSatisfying(FieldMessageCodeException.class, e -> {
            assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(e.getField()).isEqualTo(field);
            assertThat(e.getCode()).isEqualTo(code);
            assertThat(e.getParams()).isEqualTo(params);
            assertThat(e.getCause()).isNull();
        });
        verify(repository, never()).save(any());
        verifyNoInteractions(entities, audit, transactions);
    }

    static Stream<Arguments> renameOnlyInputs() {
        ObjectNode withIgnored = JSON.createObjectNode().put("companyName", "Renamed");
        withIgnored.putObject("jiraSiteUrl").put("ignored", "http://localhost");
        withIgnored.putObject("serviceAccountEmail").put("ignored", "x");
        withIgnored.put("serviceAccountToken", 42);
        String maxName = "x".repeat(100);
        return Stream.of(
                Arguments.of(JSON.createObjectNode().put("companyName", " Renamed "), "Renamed"),
                Arguments.of(JSON.createObjectNode().put("companyName", maxName), maxName),
                Arguments.of(withIgnored, "Renamed"),
                Arguments.of(
                        withHours(
                                JSON.createObjectNode().put("companyName", "Renamed"),
                                "08:00",
                                "17:00",
                                "Asia/Ho_Chi_Minh",
                                "FRIDAY",
                                "THURSDAY",
                                "WEDNESDAY",
                                "TUESDAY",
                                "MONDAY"),
                        "Renamed"));
    }

    @ParameterizedTest
    @MethodSource("renameOnlyInputs")
    @DisplayName("AC-007.1 AC-007.3 AC-007.6 AC-007.7 AC-007.8 AC-016.9 renames without Jira, keeps the hours, ignores"
            + " extra fields and audits only the name")
    void renamesWithoutJira_AC_007_8(ObjectNode input, String expectedName) {
        storedWorkspace();
        WorkspaceInfoResponse response = service.update(input);
        var saved = ArgumentCaptor.forClass(WorkspaceInfo.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getCompanyName()).isEqualTo(expectedName);
        assertThat(saved.getValue().getJiraSiteAddress()).isEqualTo(SITE);
        assertThat(saved.getValue().getJiraCloudId()).isEqualTo(CLOUD_ID);
        assertThat(saved.getValue().workingHours()).isEqualTo(WorkingHoursSettings.DEFAULT);
        assertThat(response)
                .isEqualTo(new WorkspaceInfoResponse(
                        expectedName, SITE, false, null, null, false, INSTALL, DEFAULT_HOURS));
        verify(audit)
                .record(
                        AuditAction.TRACKER_CONFIGURATION_CHANGE,
                        "WORKSPACE",
                        workspaceId,
                        Map.of("companyName", Map.of("old", "Fake company", "new", expectedName)));
        verifyNoInteractions(linker);
        verify(transactions).commit(any());
    }

    static Stream<Arguments> invalidUpdateInputs() {
        Map<String, Object> companyRequired = Map.of("field_name", "Company name");
        return Stream.of(
                Arguments.of(null, null, "MSG03", Map.of()),
                Arguments.of(JSON.createArrayNode(), null, "MSG03", Map.of()),
                Arguments.of(JSON.createObjectNode(), "companyName", "MSG01", companyRequired),
                Arguments.of(JSON.createObjectNode().putNull("companyName"), "companyName", "MSG01", companyRequired),
                Arguments.of(
                        JSON.createObjectNode().put("companyName", " \t\n "), "companyName", "MSG01", companyRequired),
                Arguments.of(JSON.createObjectNode().put("companyName", 42), "companyName", "MSG01", companyRequired),
                Arguments.of(
                        JSON.createObjectNode().put("companyName", "x".repeat(101)),
                        "companyName",
                        "MSG02",
                        Map.of("field_name", "Company name", "max_length", 100)));
    }

    @ParameterizedTest
    @MethodSource("invalidUpdateInputs")
    @DisplayName("AC-007.3 rejects invalid update bodies and company names")
    void rejectsInvalidUpdate(JsonNode input, String field, String code, Map<String, Object> params) {
        updateError(input, field, code, params);
    }

    // --- STORY-016 Working hours (KAN-507): one case per new branch of the service ---

    @Test
    @DisplayName("AC-016.1 AC-016.2 AC-016.10 Setup stores the given hours and answers the weekdays Monday first")
    void setupStoresGivenHours_AC_016_2() {
        WorkspaceInfoResponse response =
                service.setup(withHours(valid(), "07:30", "16:00", "Asia/Tokyo", "FRIDAY", "MONDAY"));
        var saved = ArgumentCaptor.forClass(WorkspaceInfo.class);
        verify(entities).persist(saved.capture());
        assertThat(saved.getValue().workingHours())
                .isEqualTo(new WorkingHoursSettings(
                        LocalTime.of(7, 30),
                        LocalTime.of(16, 0),
                        EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.FRIDAY),
                        ZoneId.of("Asia/Tokyo")));
        assertThat(response.workingHours())
                .isEqualTo(new WorkingHoursDto(
                        "07:30", "16:00", List.of(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), "Asia/Tokyo"));
    }

    @Test
    @DisplayName("AC-016.8 invalid hours at Setup are refused before the cloud id read, so nothing outside is called")
    void setupRefusesBadHoursFirst_AC_016_8() {
        assertThatThrownBy(() -> service.setup(withHours(valid(), "17:00", "08:00", "UTC", "MONDAY")))
                .isInstanceOf(InvalidFieldsException.class);
        verifyNoInteractions(repository, linker, entities, audit);
    }

    @Test
    @DisplayName("AC-016.9 AC-016.12 AC-016.13 AC-007.8 changed hours are stored and audited old and new, no Jira")
    void updateStoresChangedHours_AC_016_12() {
        WorkspaceInfo stored = storedWorkspace();
        service.update(withHours(
                JSON.createObjectNode().put("companyName", "Fake company"), "09:30", "18:00", "UTC", "SATURDAY"));
        assertThat(stored.workingHours().timeZone()).isEqualTo(ZoneId.of("UTC"));
        verify(audit)
                .record(
                        AuditAction.TRACKER_CONFIGURATION_CHANGE,
                        "WORKSPACE",
                        workspaceId,
                        Map.of(
                                "companyName",
                                Map.of("old", "Fake company", "new", "Fake company"),
                                "workingHours",
                                Map.of(
                                        "old",
                                        DEFAULT_AUDIT,
                                        "new",
                                        Map.of(
                                                "start",
                                                "09:30",
                                                "end",
                                                "18:00",
                                                "weekdays",
                                                List.of("SATURDAY"),
                                                "timeZone",
                                                "UTC"))));
        verifyNoInteractions(linker, entities);
    }

    static Stream<Arguments> redactedRequests() {
        return Stream.of(
                Arguments.of(new WorkspaceSetupRequest(valid()), "WorkspaceSetupRequest[redacted]"),
                Arguments.of(new WorkspaceUpdateRequest(valid()), "WorkspaceUpdateRequest[redacted]"));
    }

    @ParameterizedTest
    @MethodSource("redactedRequests")
    void redactsRequestToString(Object request, String expected) {
        assertThat(request.toString()).isEqualTo(expected).doesNotContain("Fake company", SITE);
    }
}

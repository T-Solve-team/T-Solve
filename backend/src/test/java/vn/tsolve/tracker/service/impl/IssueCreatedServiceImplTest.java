package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.project.service.ProjectService;
import vn.tsolve.tracker.dto.IssueCreatedPayload;
import vn.tsolve.tracker.dto.IssueTypeRef;
import vn.tsolve.tracker.dto.SuggestionJobRequest;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.service.IssueTypeSettings;
import vn.tsolve.tracker.service.SuggestionJobQueue;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class IssueCreatedServiceImplTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final UUID PROJECT = UUID.fromString("5b0e7a1c-3f2d-4e8b-9c11-2a7d4f6e8b01");
    private static final UUID SUGGESTION_ID = UUID.fromString("0c9f3e52-6a41-4d7b-8e2f-91b3c5d7a640");
    private static final UUID WORKSPACE = UUID.fromString("7d2a9c41-8b35-4f6e-a1d0-3c5e7f9b2a14");

    private static final IssueCreatedPayload PAYLOAD = payload("VPN drops every hour", adf("Reconnect fails."), null);
    private static final JiraAppPrincipal SITE =
            new JiraAppPrincipal("cloud-1", null, "https://api.atlassian.com/ex/jira/cloud-1");

    @Mock
    private ProjectService projectService;

    @Mock
    private SuggestionResultRepository repository;

    @Mock
    private SuggestionJobQueue jobQueue;

    @Mock
    private WorkspaceCatalog catalog;

    @Mock
    private IssueTypeSettings issueTypeSettings;

    private final TenantContext tenants = new ThreadLocalTenantContext(WORKSPACE::equals);

    @BeforeEach
    void registerTheSite() {
        lenient()
                .when(catalog.findByCloudId("cloud-1"))
                .thenReturn(Optional.of(new WorkspaceSummary(
                        WORKSPACE,
                        "acme",
                        "Acme Co",
                        WorkspaceStatus.ACTIVE,
                        "acme.test",
                        Optional.empty(),
                        Optional.empty(),
                        Optional.of("cloud-1"))));
    }

    @Test
    void reachesTheDatabaseAndTheQueueBoundToTheWorkspaceOfTheCallersSite_BUG_403() {
        List<Optional<UUID>> bound = new ArrayList<>();
        given(projectService.findActivePublicIdByJiraProjectKey("ITSUP")).willAnswer(call -> {
            bound.add(tenants.currentWorkspaceId());
            return Optional.of(PROJECT);
        });
        SuggestionResult row = mock(SuggestionResult.class);
        given(row.getId()).willReturn(SUGGESTION_ID);
        given(repository.saveAndFlush(any())).willAnswer(call -> {
            bound.add(tenants.currentWorkspaceId());
            return row;
        });
        willAnswer(call -> {
                    bound.add(tenants.currentWorkspaceId());
                    return null;
                })
                .given(jobQueue)
                .enqueue(any());

        service().receive(SITE, PAYLOAD);

        assertThat(bound).containsExactly(Optional.of(WORKSPACE), Optional.of(WORKSPACE), Optional.of(WORKSPACE));
        assertThat(tenants.currentWorkspaceId()).isEmpty();
    }

    // The web process queues through WebJobs, which reads the Workspace of the thread; with none bound it throws and
    // WebSuggestionJobQueue only logs, so the issue stayed with "0 Tickets, 0 Wiki" and no suggestion.
    @Test
    void queuesTheSuggestionJobForTheWorkspaceOfTheCallersSite_BUG_393() {
        given(projectService.findActivePublicIdByJiraProjectKey("ITSUP")).willReturn(Optional.of(PROJECT));
        savesRowWithId(SUGGESTION_ID);
        List<UUID> queuedFor = new ArrayList<>();
        SuggestionJobQueue webQueue = new WebSuggestionJobQueue((type, recordId) -> {
            queuedFor.add(tenants.requireWorkspaceId());
            return recordId;
        });
        IssueCreatedServiceImpl service = new IssueCreatedServiceImpl(
                new StaticListableBeanFactory(Map.of("workspaceCatalog", catalog))
                        .getBeanProvider(WorkspaceCatalog.class),
                tenants,
                projectService,
                new StaticListableBeanFactory().getBeanProvider(IssueTypeSettings.class),
                repository,
                webQueue);

        service.receive(SITE, PAYLOAD);

        assertThat(queuedFor).containsExactly(WORKSPACE);
    }

    @Test
    void unbindsTheWorkspaceWhenRecordingFails_BUG_403() {
        given(projectService.findActivePublicIdByJiraProjectKey("ITSUP")).willThrow(new IllegalStateException("down"));

        assertThatThrownBy(() -> service().receive(SITE, PAYLOAD)).isInstanceOf(IllegalStateException.class);
        assertThat(tenants.currentWorkspaceId()).isEmpty();
    }

    // @AuthenticationPrincipal passes null when the principal is not a Jira App one.
    @Test
    void touchesNothingForASiteWithNoWorkspaceAProcessWithNoCatalogOrACallerThatIsNotTheJiraApp_AC_003_9_BUG_403() {
        given(catalog.findByCloudId("cloud-1")).willReturn(Optional.empty());
        service().receive(SITE, PAYLOAD);
        verifyNoInteractions(projectService, repository, jobQueue);

        service(new StaticListableBeanFactory()).receive(SITE, PAYLOAD);
        verifyNoInteractions(projectService, repository, jobQueue);

        service().receive(null, PAYLOAD);
        service().receive(new JiraAppPrincipal(null, null, "https://api.atlassian.com/ex/jira/none"), PAYLOAD);

        verifyNoInteractions(projectService, repository, jobQueue);
    }

    @Test
    void acceptsAnIssueAlreadyStoredOrOfNoActiveProjectStoringNothingAndEnqueuingNoJob_AC_003_4_AC_003_8_AC_011_2() {
        given(projectService.findActivePublicIdByJiraProjectKey("ITSUP"))
                .willReturn(Optional.of(PROJECT), Optional.empty());
        given(repository.saveAndFlush(any())).willThrow(violation(IssueCreatedServiceImpl.UNIQUE_ISSUE));

        assertThatCode(() -> service().receive(SITE, PAYLOAD)).doesNotThrowAnyException();
        verify(repository).saveAndFlush(any());
        service().receive(SITE, PAYLOAD);

        verify(repository, times(1)).saveAndFlush(any());
        verifyNoInteractions(jobQueue);
    }

    @Test
    void rethrowsOtherIntegrityErrors_AC_003_1() {
        given(projectService.findActivePublicIdByJiraProjectKey("ITSUP")).willReturn(Optional.of(PROJECT));
        given(repository.saveAndFlush(any())).willThrow(violation("suggestion_result_project_id_fkey"));

        assertThatThrownBy(() -> service().receive(SITE, PAYLOAD)).isInstanceOf(DataIntegrityViolationException.class);
        willThrow(new DataIntegrityViolationException("no constraint cause"))
                .given(repository)
                .saveAndFlush(any());
        assertThatThrownBy(() -> service().receive(SITE, PAYLOAD)).isInstanceOf(DataIntegrityViolationException.class);
        verifyNoInteractions(jobQueue);
    }

    @Test
    void storesTheRowWithTheIssueTextAndEnqueuesOnlyTheRowIdAfterItIsSaved_AC_003_1_AC_011_1() {
        given(projectService.findActivePublicIdByJiraProjectKey("ITSUP")).willReturn(Optional.of(PROJECT));
        savesRowWithId(SUGGESTION_ID);

        service().receive(SITE, PAYLOAD);

        ArgumentCaptor<SuggestionResult> saved = ArgumentCaptor.forClass(SuggestionResult.class);
        InOrder order = inOrder(repository, jobQueue);
        order.verify(repository).saveAndFlush(saved.capture());
        order.verify(jobQueue).enqueue(new SuggestionJobRequest(SUGGESTION_ID, "ITSUP-1"));
        order.verifyNoMoreInteractions();
        assertThat(saved.getValue().getProjectId()).isEqualTo(PROJECT);
        assertThat(saved.getValue().getJiraIssueKey()).isEqualTo("ITSUP-1");
        assertThat(saved.getValue().getCreatedAt()).isNotNull();
        assertThat(saved.getValue().getIssueSummary()).isEqualTo("VPN drops every hour");
        assertThat(saved.getValue().getIssueDescription()).isEqualTo("Reconnect fails.");
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            nullValues = "NONE",
            value = {
                "NONE | NONE | false",
                "tsolve-chatbot | NONE | false",
                "vpn,tsolve-asked | Reconnect fails. | true"
            })
    void storesTheAskedFlagAndAnEmptyDescriptionWhenThereIsNoneAndEnqueuesOneJobForAnyIssue_AC_011_1_AC_011_8(
            String labels, String description, boolean askedBefore) {
        given(projectService.findActivePublicIdByJiraProjectKey("ITSUP")).willReturn(Optional.of(PROJECT));
        savesRowWithId(SUGGESTION_ID);

        service()
                .receive(
                        SITE,
                        payload(
                                "VPN drops every hour",
                                description == null ? null : adf(description),
                                labels == null ? null : List.of(labels.split(","))));

        ArgumentCaptor<SuggestionResult> saved = ArgumentCaptor.forClass(SuggestionResult.class);
        verify(repository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().isAskedBefore()).isEqualTo(askedBefore);
        assertThat(saved.getValue().getIssueDescription()).isEqualTo(description == null ? "" : description);
        verify(jobQueue).enqueue(new SuggestionJobRequest(SUGGESTION_ID, "ITSUP-1"));
    }

    @Test
    void storesAndQueuesNothingForAnIssueTypeTheProjectDoesNotSupport_AC_003_10(CapturedOutput output) {
        given(projectService.findActivePublicIdByJiraProjectKey("ITSUP")).willReturn(Optional.of(PROJECT));
        given(issueTypeSettings.supports(PROJECT, new IssueTypeRef("10000", false, 1)))
                .willReturn(false);

        service().receive(SITE, payload("Secret plan", null, List.of("vpn"), type("10000", 1)));

        verifyNoInteractions(repository, jobQueue);
        assertThat(output.getAll()).contains("ITSUP-1 10000").doesNotContain("Secret plan");
    }

    @Test
    void storesAndQueuesAnIssueOfASupportedType_AC_003_1() {
        given(projectService.findActivePublicIdByJiraProjectKey("ITSUP")).willReturn(Optional.of(PROJECT));
        given(issueTypeSettings.supports(PROJECT, new IssueTypeRef("10015", false, 0)))
                .willReturn(true);
        savesRowWithId(SUGGESTION_ID);

        service().receive(SITE, payload("VPN", null, null, type("10015", 0)));

        verify(jobQueue).enqueue(new SuggestionJobRequest(SUGGESTION_ID, "ITSUP-1"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"tsolve-asked", "tsolve-chatbot"})
    void handlesAnIssueCreatedFromTSolveWhateverItsType_AC_003_10(String label) {
        given(projectService.findActivePublicIdByJiraProjectKey("ITSUP")).willReturn(Optional.of(PROJECT));
        savesRowWithId(SUGGESTION_ID);

        service().receive(SITE, payload("VPN", null, List.of(label), type("10000", 1)));

        verify(jobQueue).enqueue(new SuggestionJobRequest(SUGGESTION_ID, "ITSUP-1"));
        verifyNoInteractions(issueTypeSettings);
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "{}", "{\"id\": \" \", \"hierarchyLevel\": 1}", "\"Epic\""})
    void handlesAnIssueWhoseEventHasNoReadableType_AC_003_11(String issueType) throws Exception {
        given(projectService.findActivePublicIdByJiraProjectKey("ITSUP")).willReturn(Optional.of(PROJECT));
        savesRowWithId(SUGGESTION_ID);

        service().receive(SITE, payload("VPN", null, null, JSON.readTree(issueType)));

        verify(jobQueue).enqueue(new SuggestionJobRequest(SUGGESTION_ID, "ITSUP-1"));
        verifyNoInteractions(issueTypeSettings);
    }

    @Test
    void countsAnUnreadableLevelAsAbsent_AC_003_11() throws Exception {
        JsonNode issueType = JSON.readTree("{\"id\": \"10015\", \"subtask\": true, \"hierarchyLevel\": \"top\"}");

        assertThat(payload("VPN", null, null, issueType).issueType()).contains(new IssueTypeRef("10015", true, null));
    }

    @Test
    void throwsWhenTheSupportedTypesCannotBeReadSoForgeSendsTheEventAgain_AC_003_10() {
        given(projectService.findActivePublicIdByJiraProjectKey("ITSUP")).willReturn(Optional.of(PROJECT));
        given(issueTypeSettings.supports(any(), any())).willThrow(new IllegalStateException("down"));

        assertThatThrownBy(() -> service().receive(SITE, payload("VPN", null, null, type("10015", 0))))
                .isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(repository, jobQueue);
    }

    private static JsonNode type(String id, int level) {
        return JSON.createObjectNode().put("id", id).put("subtask", false).put("hierarchyLevel", level);
    }

    // The database gives the row its UUID key on insert; the job is queued with that id.
    private void savesRowWithId(UUID id) {
        SuggestionResult row = mock(SuggestionResult.class);
        given(row.getId()).willReturn(id);
        given(repository.saveAndFlush(any())).willReturn(row);
    }

    private IssueCreatedServiceImpl service() {
        return service(new StaticListableBeanFactory(
                Map.of("workspaceCatalog", catalog, "issueTypeSettings", issueTypeSettings)));
    }

    private IssueCreatedServiceImpl service(StaticListableBeanFactory beans) {
        return new IssueCreatedServiceImpl(
                beans.getBeanProvider(WorkspaceCatalog.class),
                tenants,
                projectService,
                beans.getBeanProvider(IssueTypeSettings.class),
                repository,
                jobQueue);
    }

    private static IssueCreatedPayload payload(String summary, JsonNode description, List<String> labels) {
        return payload(summary, description, labels, null);
    }

    private static IssueCreatedPayload payload(
            String summary, JsonNode description, List<String> labels, JsonNode issueType) {
        return new IssueCreatedPayload(new IssueCreatedPayload.Issue(
                "ITSUP-1",
                new IssueCreatedPayload.Fields(
                        new IssueCreatedPayload.Project("ITSUP"), summary, description, labels, issueType)));
    }

    private static JsonNode adf(String text) {
        return JSON.createObjectNode()
                .put("type", "doc")
                .put("version", 1)
                .set(
                        "content",
                        JSON.createArrayNode()
                                .add(JSON.createObjectNode()
                                        .put("type", "paragraph")
                                        .set(
                                                "content",
                                                JSON.createArrayNode()
                                                        .add(JSON.createObjectNode()
                                                                .put("type", "text")
                                                                .put("text", text)))));
    }

    private static DataIntegrityViolationException violation(String constraint) {
        return new DataIntegrityViolationException(
                "insert failed", new ConstraintViolationException("insert failed", new SQLException(), constraint));
    }
}

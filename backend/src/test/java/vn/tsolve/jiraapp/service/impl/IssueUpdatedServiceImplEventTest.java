package vn.tsolve.jiraapp.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.identity.service.ScopeAccessService;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.jiraapp.client.JiraStatusClient;
import vn.tsolve.jiraapp.dto.IssueUpdatedPayload;
import vn.tsolve.jiraapp.dto.IssueUpdatedPayload.Assignee;
import vn.tsolve.jiraapp.dto.IssueUpdatedPayload.Changelog;
import vn.tsolve.jiraapp.dto.IssueUpdatedPayload.Fields;
import vn.tsolve.jiraapp.dto.IssueUpdatedPayload.Issue;
import vn.tsolve.jiraapp.dto.IssueUpdatedPayload.Item;
import vn.tsolve.jiraapp.dto.IssueUpdatedPayload.Status;
import vn.tsolve.jiraapp.dto.IssueUpdatedPayload.StatusCategory;
import vn.tsolve.jiraapp.service.JiraAskerLookup;
import vn.tsolve.jiraapp.service.JiraWorkspaceLookup;
import vn.tsolve.jiraapp.service.SolutionFormAi;
import vn.tsolve.project.service.ProjectService;
import vn.tsolve.ticket.dto.SolutionSections;
import vn.tsolve.ticket.service.SolutionDraftService;
import vn.tsolve.ticket.service.SolutionFormTicketService;
import vn.tsolve.tracker.service.IssueOutcomes;
import vn.tsolve.tracker.service.IssueStatusChanges;
import vn.tsolve.tracker.service.JiraServiceAccount;
import vn.tsolve.tracker.service.TrackerIssueService;

/** The event guards and the AI draft log of {@link IssueUpdatedServiceImpl} (jira-app AC-005.10, AC-005.11). */
class IssueUpdatedServiceImplEventTest {

    private static final String ISSUE = "ITSUP-7";
    private static final UUID WORKSPACE = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID PROJECT = UUID.fromString("00000000-0000-0000-0000-000000000126");
    private static final TSolveUser ASSIGNEE =
            new TSolveUser(UUID.fromString("00000000-0000-0000-0000-000000000001"), "a@x.test", "An", Set.of());
    private static final JiraAppPrincipal SITE = new JiraAppPrincipal("cloud-1", null, null);

    private final JiraWorkspaceLookup workspaces = mock(JiraWorkspaceLookup.class);
    private final ProjectService projects = mock(ProjectService.class);
    private final JiraAskerLookup users = mock(JiraAskerLookup.class);
    private final ScopeAccessService scopes = mock(ScopeAccessService.class);
    private final SolutionFormTicketService tickets = mock(SolutionFormTicketService.class);
    private final SolutionDraftService drafts = mock(SolutionDraftService.class);
    private final SolutionFormAi formAi = mock(SolutionFormAi.class);
    private final TenantScope tenantScope = new TenantScope() {
        @Override
        public UUID currentWorkspaceId() {
            return WORKSPACE;
        }

        @Override
        public <T> T runIn(UUID workspaceId, Supplier<T> work) {
            assertThat(workspaceId).isEqualTo(WORKSPACE);
            return work.get();
        }
    };
    private final IssueUpdatedServiceImpl service = new IssueUpdatedServiceImpl(
            workspaces,
            tenantScope,
            projects,
            users,
            scopes,
            tickets,
            drafts,
            mock(JiraServiceAccount.class),
            mock(JiraStatusClient.class),
            mock(TrackerIssueService.class),
            formAi,
            mock(IssueStatusChanges.class),
            mock(IssueOutcomes.class));

    static Stream<Arguments> unreadableEvents() {
        return Stream.of(
                // 53 characters: well formed, but longer than the 50 a Jira issue key may have
                Arguments.of(event("A".repeat(51) + "-1", new Status(new StatusCategory("done")))),
                Arguments.of(event("itsup-7", new Status(new StatusCategory("done")))),
                Arguments.of(event(ISSUE, new Status(null))));
    }

    @ParameterizedTest
    @MethodSource("unreadableEvents")
    void changesNothingForAnIssueKeyThatIsNotAJiraKeyOrAnEventWithoutAStatusCategory_AC_005_10(
            IssueUpdatedPayload event) {
        service.receive(SITE, event);

        verifyNoInteractions(workspaces, projects, drafts, formAi);
    }

    @Test
    void changesNothingWhenTheCallHasNoSite_AC_005_10() {
        service.receive(null, event(ISSUE, new Status(new StatusCategory("done"))));

        verify(workspaces).workspaceOf(null);
        verifyNoInteractions(projects, drafts, formAi);
    }

    @ParameterizedTest
    @CsvSource({"true, applied", "false, 'dropped, Draft saved'"})
    void logsWhetherTheAiDraftReplacedTheUnsavedDraft_AC_005_11(boolean isReplaced, String outcome) {
        given(workspaces.workspaceOf("cloud-1")).willReturn(Optional.of(WORKSPACE));
        given(projects.findActivePublicIdByJiraProjectKey("ITSUP")).willReturn(Optional.of(PROJECT));
        given(drafts.findIssueDone(PROJECT, ISSUE)).willReturn(Optional.of(false));
        given(users.find("cloud-1", "jira-assignee")).willReturn(Optional.of(ASSIGNEE));
        given(scopes.canAccessProject(ASSIGNEE.id(), PROJECT)).willReturn(true);
        given(drafts.recordIssueStatus(any())).willReturn(true);
        SolutionSections ai = new SolutionSections("", "Old client", "Update", "", "");
        given(drafts.replaceUnsavedDraft(ASSIGNEE.id(), PROJECT, ISSUE, ai)).willReturn(isReplaced);
        service.receive(SITE, event(ISSUE, new Status(new StatusCategory("done"))));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Consumer<SolutionSections>> apply = ArgumentCaptor.forClass(Consumer.class);
        verify(formAi).startDraft(any(), any(), any(), apply.capture());
        Logger logger = (Logger) LoggerFactory.getLogger(IssueUpdatedServiceImpl.class);
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
        try {
            apply.getValue().accept(ai);
        } finally {
            logger.detachAppender(logs);
            logs.stop();
        }

        assertThat(logs.list)
                .extracting(ILoggingEvent::getFormattedMessage)
                .containsExactly("Issue AI draft " + outcome + ": " + ISSUE);
    }

    private static IssueUpdatedPayload event(String issueKey, Status status) {
        Fields fields = new Fields("VPN drops", null, status, new Assignee("jira-assignee"));
        return new IssueUpdatedPayload(
                "jira-mover", new Issue(issueKey, fields), new Changelog(List.of(new Item("status", "3", "10002"))));
    }
}

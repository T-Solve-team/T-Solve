package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.project.dto.OwnProject;
import vn.tsolve.project.service.ProjectPeople;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.MyTicketFilters;
import vn.tsolve.tracker.dto.MyTicketStatus;
import vn.tsolve.tracker.dto.MyTicketTransition;
import vn.tsolve.tracker.dto.MyTicketsResponse;
import vn.tsolve.tracker.dto.MyTicketsResponse.MyTicket;
import vn.tsolve.tracker.dto.OwnStatusChange;
import vn.tsolve.tracker.dto.TrackerAssignedIssues;
import vn.tsolve.tracker.dto.TrackerIssueStatus;
import vn.tsolve.tracker.dto.TrackerStatus;
import vn.tsolve.tracker.dto.TrackerTransition;
import vn.tsolve.tracker.exception.JiraRejectedException;
import vn.tsolve.tracker.exception.JiraUnavailableException;
import vn.tsolve.tracker.exception.MyTicketsException;
import vn.tsolve.tracker.exception.MyTicketsException.Failure;
import vn.tsolve.tracker.service.JiraServiceAccount;
import vn.tsolve.tracker.service.OwnOpenDrafts;
import vn.tsolve.tracker.service.OwnStatusChangeListener;
import vn.tsolve.tracker.service.ResolverJiraAccounts;

class MyTicketsServiceImplTest {

    private static final TSolveUser USER = new TSolveUser(new UUID(24, 1), "an@x.test", "An", Set.of());
    private static final UUID PROJECT = new UUID(24, 2);
    private static final UUID SECOND_PROJECT = new UUID(24, 3);
    private static final JiraAccount APP = new JiraAccount("https://x.atlassian.net", "cloud-1", "token");
    private static final String KEY = "SUP-7";
    private static final TrackerIssueStatus DOING =
            new TrackerIssueStatus(KEY, "SUP", "VPN", "3", "Doing", "indeterminate", "jira-an");
    private static final TrackerIssueStatus DONE =
            new TrackerIssueStatus(KEY, "SUP", "VPN", "9", "Closed", "done", "jira-an");
    private static final TrackerTransition CLOSE = new TrackerTransition("31", "Closed", "done", false);
    private static final TrackerTransition RESOLVE = new TrackerTransition("41", "Resolved", "done", true);
    private static final TrackerTransition REVIEW = new TrackerTransition("21", "Review", "indeterminate", false);

    private final ProjectPeople people = mock(ProjectPeople.class);
    private final ResolverJiraAccounts links = mock(ResolverJiraAccounts.class);
    private final JiraServiceAccount serviceAccount = mock(JiraServiceAccount.class);
    private final TicketTrackerClient jira = mock(TicketTrackerClient.class);
    private final AuditService audit = mock(AuditService.class);
    private final OwnStatusChangeListener listener = mock(OwnStatusChangeListener.class);
    private final OwnOpenDrafts drafts = mock(OwnOpenDrafts.class);
    private final MyTicketsServiceImpl service = new MyTicketsServiceImpl(
            people, links, serviceAccount, jira, audit, new CountdownTransactions(), listener, drafts);

    @BeforeEach
    void anAssigneeOfAnIssueInAnOwnProject() {
        given(people.ownProjects(USER.id())).willReturn(List.of(new OwnProject(PROJECT, "SUP")));
        given(links.jiraAccountId(USER.id())).willReturn(Optional.of("jira-an"));
        given(serviceAccount.current()).willReturn(Optional.of(APP));
        given(jira.issueStatus(APP, KEY)).willReturn(DOING, DONE);
        given(jira.transitions(APP, KEY)).willReturn(List.of(REVIEW, CLOSE, RESOLVE));
    }

    @Test
    void listsTheIssuesOfTheLinkedAccountInOwnProjects_AC_024_1_AC_024_2() {
        Instant updated = Instant.parse("2026-12-27T01:00:00Z");
        given(jira.assignedIssues(APP, "jira-an", Set.of("SUP"), true, List.of(), null))
                .willReturn(new TrackerAssignedIssues(
                        List.of(
                                new TrackerAssignedIssues.Issue(
                                        KEY, "VPN", "SUP", "Support", "High", "Doing", "indeterminate", updated),
                                new TrackerAssignedIssues.Issue(
                                        "NEW-1", "Moved", "NEW", "New", null, "Doing", "indeterminate", updated)),
                        "next"));

        assertThat(service.list(USER, true, null, List.of(), null))
                .isEqualTo(new MyTicketsResponse(
                        true,
                        "next",
                        List.of(new MyTicket(
                                KEY,
                                "https://x.atlassian.net/browse/SUP-7",
                                "VPN",
                                PROJECT,
                                "Support",
                                "High",
                                new MyTicketStatus("Doing", "indeterminate"),
                                updated,
                                false))));
    }

    @Test
    void callsNoJiraWithoutALinkedAccountOrAnOwnProject_AC_024_3_AC_024_4() {
        given(links.jiraAccountId(USER.id())).willReturn(Optional.empty());
        assertThat(service.list(USER, false, null, List.of(), null))
                .isEqualTo(new MyTicketsResponse(false, null, List.of()));

        given(links.jiraAccountId(USER.id())).willReturn(Optional.of("jira-an"));
        given(people.ownProjects(USER.id())).willReturn(List.of());
        assertThat(service.list(USER, false, null, List.of(), null))
                .isEqualTo(new MyTicketsResponse(true, null, List.of()));

        verifyNoInteractions(jira);
    }

    @Test
    void returnsTheTransitionsJiraOffers_AC_024_5() {
        assertThat(service.transitions(USER, KEY))
                .containsExactly(
                        new MyTicketTransition("21", new MyTicketStatus("Review", "indeterminate"), false),
                        new MyTicketTransition("31", new MyTicketStatus("Closed", "done"), false),
                        new MyTicketTransition("41", new MyTicketStatus("Resolved", "done"), true));
    }

    @Test
    void searchesOnlyTheSelectedOwnProjectWithStatusesAndToken_AC_024_20() {
        given(people.ownProjects(USER.id()))
                .willReturn(List.of(new OwnProject(PROJECT, "SUP"), new OwnProject(SECOND_PROJECT, "OPS")));
        given(jira.assignedIssues(APP, "jira-an", Set.of("SUP"), false, List.of("1", "2"), "next"))
                .willReturn(new TrackerAssignedIssues(List.of(listedIssue(KEY, "new")), "last"));

        assertThat(service.list(USER, false, PROJECT, List.of("1", "2"), "next").nextPageToken())
                .isEqualTo("last");
        verify(jira).assignedIssues(APP, "jira-an", Set.of("SUP"), false, List.of("1", "2"), "next");
    }

    @Test
    void refusesAnUnownedProjectWithoutAJiraCall_E144_AC_024_21() {
        var failure = catchThrowableOfType(
                () -> service.list(USER, false, SECOND_PROJECT, List.of(), "someone-elses-token"),
                MyTicketsException.class);
        assertThat(failure.getFailure()).isEqualTo(Failure.NOT_OWN_PROJECT);
        verifyNoInteractions(jira, serviceAccount);
    }

    @Test
    void checksLinkAndOwnProjectsBeforeTheSelectedProject_AC_024_3_AC_024_4() {
        given(links.jiraAccountId(USER.id())).willReturn(Optional.empty());
        assertThat(service.list(USER, false, SECOND_PROJECT, List.of(), "next"))
                .isEqualTo(new MyTicketsResponse(false, null, List.of()));
        assertThat(service.filters(USER).projects()).isEmpty();
        verifyNoInteractions(people);
        given(links.jiraAccountId(USER.id())).willReturn(Optional.of("jira-an"));
        given(people.ownProjects(USER.id())).willReturn(List.of());
        assertThat(service.list(USER, false, SECOND_PROJECT, List.of(), "next"))
                .isEqualTo(new MyTicketsResponse(true, null, List.of()));
        assertThat(service.filters(USER).projects()).isEmpty();
        verifyNoInteractions(jira, serviceAccount);
    }

    @Test
    void readsStatusesOncePerOwnProjectAndKeepsTheFirstOfEachId_AC_024_19() {
        given(people.ownProjects(USER.id()))
                .willReturn(List.of(new OwnProject(PROJECT, "SUP"), new OwnProject(SECOND_PROJECT, "OPS")));
        given(jira.projectStatuses(APP, "SUP"))
                .willReturn(List.of(
                        new TrackerStatus("1", "Open", false),
                        new TrackerStatus("1", "Other", false),
                        new TrackerStatus("9", "Done", true)));
        given(jira.projectStatuses(APP, "OPS")).willReturn(List.of(new TrackerStatus("2", "Open", false)));

        assertThat(service.filters(USER).projects())
                .containsExactly(
                        new MyTicketFilters.Project(
                                PROJECT,
                                "SUP",
                                List.of(
                                        new MyTicketFilters.Status("1", "Open"),
                                        new MyTicketFilters.Status("9", "Done"))),
                        new MyTicketFilters.Project(
                                SECOND_PROJECT, "OPS", List.of(new MyTicketFilters.Status("2", "Open"))));
        verify(jira, times(1)).projectStatuses(APP, "SUP");
        verify(jira, times(1)).projectStatuses(APP, "OPS");
    }

    @Test
    void requiresTheAppAccountForFilters_AC_024_19_AC_024_10() {
        given(serviceAccount.current()).willReturn(Optional.empty());
        assertThat(catchThrowableOfType(() -> service.filters(USER), MyTicketsException.class)
                        .getFailure())
                .isEqualTo(Failure.UNAVAILABLE);
        verifyNoInteractions(jira);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void keepsAProjectWhoseStatusesFailAndLogsOnlyKeyStatusAndType_E147_AC_024_19(boolean unavailable) {
        given(people.ownProjects(USER.id()))
                .willReturn(List.of(new OwnProject(PROJECT, "SUP"), new OwnProject(SECOND_PROJECT, "OPS")));
        RuntimeException error = unavailable ? new JiraUnavailableException(503) : new JiraRejectedException(403);
        given(jira.projectStatuses(APP, "SUP")).willThrow(error);
        given(jira.projectStatuses(APP, "OPS")).willReturn(List.of(new TrackerStatus("2", "Open", false)));
        Logger logger = (Logger) LoggerFactory.getLogger(MyTicketsServiceImpl.class);
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
        try {
            assertThat(service.filters(USER).projects())
                    .containsExactly(
                            new MyTicketFilters.Project(PROJECT, "SUP", List.of()),
                            new MyTicketFilters.Project(
                                    SECOND_PROJECT, "OPS", List.of(new MyTicketFilters.Status("2", "Open"))));
            assertThat(logs.list).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(ch.qos.logback.classic.Level.WARN);
                assertThat(event.getFormattedMessage())
                        .isEqualTo("My Tickets: statuses not read for SUP: "
                                + (unavailable ? "503 JiraUnavailableException" : "403 JiraRejectedException"));
                assertThat(event.getThrowableProxy()).isNull();
            });
        } finally {
            logger.detachAppender(logs);
            logs.stop();
        }
    }

    @Test
    void movesTheIssueAuditsItAndTellsTheDoneMove_AC_024_6_AC_024_11_AC_024_12() {
        assertThat(service.changeStatus(USER, KEY, "31").status()).isEqualTo(new MyTicketStatus("Closed", "done"));

        verify(jira, times(1)).transition(APP, KEY, "31");
        verify(audit)
                .recordFor(
                        USER.id(),
                        USER.email(),
                        AuditAction.ISSUE_STATUS_CHANGE,
                        "PROJECT",
                        PROJECT,
                        Map.of("issueKey", KEY, "from", "Doing", "to", "Closed"));
        verify(listener).statusChanged(new OwnStatusChange("cloud-1", KEY, "VPN", "jira-an", "3", "done"));
    }

    @Test
    void tellsAMoveOutOfDoneAndNotOneBetweenOpenStatuses_AC_024_12() {
        given(jira.issueStatus(APP, KEY))
                .willReturn(
                        DOING, new TrackerIssueStatus(KEY, "SUP", "VPN", "5", "Review", "indeterminate", "jira-an"));
        service.changeStatus(USER, KEY, "21");
        verifyNoInteractions(listener);

        given(jira.issueStatus(APP, KEY)).willReturn(DONE, DOING);
        service.changeStatus(USER, KEY, "21");
        verify(listener).statusChanged(new OwnStatusChange("cloud-1", KEY, "VPN", "jira-an", "9", "indeterminate"));
    }

    @Test
    void changesNothingForAnIssueOfSomeoneElse_AC_024_7_E132() {
        given(jira.issueStatus(APP, KEY))
                .willReturn(new TrackerIssueStatus(KEY, "SUP", "VPN", "3", "Doing", "indeterminate", "jira-binh"));

        assertFailure(Failure.NOT_ASSIGNEE, "31");
        assertThatThrownBy(() -> service.transitions(USER, KEY)).isInstanceOf(MyTicketsException.class);

        verify(jira, never()).transition(any(), any(), any());
    }

    @Test
    void refusesAChangeWithoutALinkedAccount_AC_024_7() {
        given(links.jiraAccountId(USER.id())).willReturn(Optional.empty());

        assertFailure(Failure.NOT_ASSIGNEE, "31");

        verifyNoInteractions(jira);
    }

    @Test
    void refusesAnIssueOutsideOwnProjectsWithoutCallingJira_AC_024_7_E133() {
        MyTicketsException refused =
                catchThrowableOfType(() -> service.changeStatus(USER, "OTHER-1", "31"), MyTicketsException.class);

        assertThat(refused.getFailure()).isEqualTo(Failure.NOT_OWN_PROJECT);
        verifyNoInteractions(jira);
    }

    @Test
    void refusesAMovedIssueWhoseNewProjectIsNotAnOwnProject_AC_024_7() {
        given(jira.issueStatus(APP, KEY))
                .willReturn(
                        new TrackerIssueStatus("OTHER-9", "OTHER", "VPN", "3", "Doing", "indeterminate", "jira-an"));

        assertFailure(Failure.NOT_OWN_PROJECT, "31");
        assertThat(catchThrowableOfType(() -> service.transitions(USER, KEY), MyTicketsException.class)
                        .getFailure())
                .isEqualTo(Failure.NOT_OWN_PROJECT);

        verify(jira, never()).transition(any(), any(), any());
    }

    @Test
    void refusesAMovedIssueInAnotherOwnProjectWithRefusedAndNoMove_AC_024_9() {
        given(people.ownProjects(USER.id()))
                .willReturn(List.of(new OwnProject(PROJECT, "SUP"), new OwnProject(SECOND_PROJECT, "OPS")));
        given(jira.issueStatus(APP, KEY))
                .willReturn(new TrackerIssueStatus("OPS-9", "OPS", "VPN", "3", "Doing", "indeterminate", "jira-binh"));

        assertFailure(Failure.REFUSED, "31");
        assertThat(catchThrowableOfType(() -> service.transitions(USER, KEY), MyTicketsException.class)
                        .getFailure())
                .isEqualTo(Failure.REFUSED);

        verify(jira, never()).transition(any(), any(), any());
    }

    @ParameterizedTest
    @CsvSource({"41, NEEDS_INPUT", "99, REFUSED"})
    void makesNoBlockedOrUnofferedTransition_AC_024_8_AC_024_9(String transitionId, Failure expected) {
        assertFailure(expected, transitionId);

        verify(jira, never()).transition(any(), any(), any());
    }

    @ParameterizedTest
    @CsvSource({"400, REFUSED", "403, REFUSED", "409, REFUSED", "401, UNAVAILABLE"})
    void reportsARefusedTransition_AC_024_9(int status, Failure expected) {
        willThrow(new JiraRejectedException(status)).given(jira).transition(APP, KEY, "31");

        assertFailure(expected, "31");
        verifyNoInteractions(audit, listener);
    }

    @Test
    void sendsATransitionOnceWhenJiraDoesNotAnswer_AC_024_10_E136() {
        willThrow(new JiraUnavailableException(0)).given(jira).transition(APP, KEY, "31");

        assertFailure(Failure.UNAVAILABLE, "31");
        verify(jira, times(1)).transition(APP, KEY, "31");
    }

    @Test
    void answersUnavailableWithoutAJiraAppAccountOrWhenTheSearchFails_AC_024_10() {
        given(jira.assignedIssues(any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean(), any(), any()))
                .willThrow(new JiraUnavailableException(503));
        assertThat(catchThrowableOfType(
                                () -> service.list(USER, false, null, List.of(), null), MyTicketsException.class)
                        .getFailure())
                .isEqualTo(Failure.UNAVAILABLE);

        given(serviceAccount.current()).willReturn(Optional.empty());
        assertFailure(Failure.UNAVAILABLE, "31");
    }

    @Test
    void stillAnswersTheChangeWhenALaterStepFails_AC_024_12_E137() {
        given(jira.issueStatus(APP, KEY)).willReturn(DOING).willThrow(new JiraUnavailableException(503));
        willThrow(new IllegalStateException()).given(audit).recordFor(any(), any(), any(), any(), any(), any());
        willThrow(new IllegalStateException()).given(listener).statusChanged(any());

        assertThat(service.changeStatus(USER, KEY, "31").status()).isEqualTo(new MyTicketStatus("Closed", "done"));
    }

    @Test
    void logsNoIssueContent_AC_024_14() {
        String summary = "Private payroll VPN incident KAN-674";
        String message = summary + " " + USER.email() + " jira-an";
        JiraUnavailableException readFailure = spy(new JiraUnavailableException(503));
        given(readFailure.getMessage()).willReturn(message);
        given(jira.issueStatus(APP, KEY))
                .willReturn(new TrackerIssueStatus(KEY, "SUP", summary, "3", "Doing", "indeterminate", "jira-an"))
                .willThrow(readFailure);
        willThrow(new IllegalStateException(message)).given(audit).recordFor(any(), any(), any(), any(), any(), any());
        willThrow(new IllegalStateException(message)).given(listener).statusChanged(any());

        Logger logger = (Logger) LoggerFactory.getLogger(MyTicketsServiceImpl.class);
        var events = new ListAppender<ILoggingEvent>();
        events.start();
        logger.addAppender(events);
        try {
            assertThat(service.changeStatus(USER, KEY, "31").status()).isEqualTo(new MyTicketStatus("Closed", "done"));

            assertThat(events.list).hasSize(3).allSatisfy(event -> {
                assertThat(event.getFormattedMessage()).contains(KEY).doesNotContain(summary, USER.email(), "jira-an");
                assertThat(event.getThrowableProxy()).isNull();
            });
        } finally {
            logger.detachAppender(events);
            events.stop();
        }
    }

    private void assertFailure(Failure expected, String transitionId) {
        assertThat(catchThrowableOfType(() -> service.changeStatus(USER, KEY, transitionId), MyTicketsException.class)
                        .getFailure())
                .isEqualTo(expected);
    }

    @Test
    void marksOnlyDoneIssuesWithAnOpenDraftFromOneRead_AC_024_15_E142() {
        given(jira.assignedIssues(APP, "jira-an", Set.of("SUP"), true, List.of(), null))
                .willReturn(new TrackerAssignedIssues(
                        List.of(listedIssue(KEY, "done"), listedIssue("SUP-8", "done"), listedIssue("SUP-9", "new")),
                        null));
        given(drafts.issueKeys(USER.id())).willReturn(Set.of(KEY, "SUP-9"));

        assertThat(service.list(USER, true, null, List.of(), null).issues())
                .extracting(MyTicket::hasOpenDraft)
                .containsExactly(true, false, false);
        verify(drafts, times(1)).issueKeys(USER.id());
    }

    @Test
    void readsNoDraftsWhenNoListedIssueIsDone_AC_024_15_E142() {
        given(jira.assignedIssues(APP, "jira-an", Set.of("SUP"), true, List.of(), null))
                .willReturn(new TrackerAssignedIssues(
                        List.of(
                                listedIssue(KEY, "indeterminate"),
                                new TrackerAssignedIssues.Issue(
                                        "OTHER-1", "Moved", "OTHER", "Other", null, "Closed", "done", Instant.EPOCH)),
                        null));

        assertThat(service.list(USER, true, null, List.of(), null).issues())
                .extracting(MyTicket::hasOpenDraft)
                .containsExactly(false);
        verifyNoInteractions(drafts);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void readsTheOpenDraftAfterTheDoneMoveListener_AC_024_16(boolean hasDraft) {
        given(drafts.issueKeys(USER.id())).willReturn(hasDraft ? Set.of(KEY) : Set.of());

        var changed = service.changeStatus(USER, KEY, "31");

        assertThat(changed.status()).isEqualTo(new MyTicketStatus("Closed", "done"));
        assertThat(changed.hasOpenDraft()).isEqualTo(hasDraft);
        var order = inOrder(listener, drafts);
        order.verify(listener).statusChanged(new OwnStatusChange("cloud-1", KEY, "VPN", "jira-an", "3", "done"));
        order.verify(drafts).issueKeys(USER.id());
        order.verifyNoMoreInteractions();
    }

    @Test
    void readsNoDraftsForTheReturnedStatusOutsideDone_AC_024_16_E142() {
        // Jira's returned status takes precedence over the selected transition's target.
        given(jira.issueStatus(APP, KEY)).willReturn(DONE, DOING);

        var changed = service.changeStatus(USER, KEY, "31");

        assertThat(changed.status()).isEqualTo(new MyTicketStatus("Doing", "indeterminate"));
        assertThat(changed.hasOpenDraft()).isFalse();
        verifyNoInteractions(drafts);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void stillAnswersWhenDraftsFailAndLogsOnlyTheErrorType_AC_024_18_E143(boolean changeStatus) {
        String privateMessage = "Private payroll VPN incident " + USER.email() + " jira-an";
        given(drafts.issueKeys(USER.id())).willThrow(new IllegalStateException(privateMessage));
        given(jira.assignedIssues(APP, "jira-an", Set.of("SUP"), true, List.of(), null))
                .willReturn(new TrackerAssignedIssues(List.of(listedIssue(KEY, "done")), null));
        Logger logger = (Logger) LoggerFactory.getLogger(MyTicketsServiceImpl.class);
        var events = new ListAppender<ILoggingEvent>();
        events.start();
        logger.addAppender(events);
        try {
            if (changeStatus) {
                var changed = service.changeStatus(USER, KEY, "31");
                assertThat(changed.status()).isEqualTo(new MyTicketStatus("Closed", "done"));
                assertThat(changed.hasOpenDraft()).isFalse();
            } else {
                assertThat(service.list(USER, true, null, List.of(), null).issues())
                        .extracting(MyTicket::hasOpenDraft)
                        .containsExactly(false);
            }
            assertThat(events.list).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(ch.qos.logback.classic.Level.WARN);
                assertThat(event.getFormattedMessage())
                        .contains("IllegalStateException")
                        .doesNotContain(privateMessage, USER.email(), "jira-an", KEY);
                assertThat(event.getArgumentArray()).containsExactly("IllegalStateException");
                assertThat(event.getThrowableProxy()).isNull();
            });
        } finally {
            logger.detachAppender(events);
            events.stop();
        }
    }

    private static TrackerAssignedIssues.Issue listedIssue(String key, String category) {
        return new TrackerAssignedIssues.Issue(key, "VPN", "SUP", "Support", null, "Status", category, Instant.EPOCH);
    }
}

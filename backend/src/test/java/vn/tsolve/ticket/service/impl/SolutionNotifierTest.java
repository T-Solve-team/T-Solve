package vn.tsolve.ticket.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.service.NotificationService;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.entity.TicketDecision;
import vn.tsolve.ticket.entity.TicketSource;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.service.TicketDecisionService.Action;

/** The producer port of ticket-review to notification (N2, N3, AC-001.1, AC-007.3). */
class SolutionNotifierTest {

    private static final UUID PROJECT = new UUID(7, 1);
    private static final UUID WRITER = new UUID(7, 2);
    private static final UUID REVIEWER = new UUID(7, 3);
    private static final UUID TICKET = new UUID(7, 4);
    private static final UUID DECISION = new UUID(7, 5);

    private final NotificationService notifications = mock(NotificationService.class);
    private final TicketRepository tickets = mock(TicketRepository.class);
    private final SolutionNotifier notifier = new SolutionNotifier(notifications, tickets);

    @Test
    void AC_001_1_rejectNotifiesTheAuthorWithTheReasonAndTheDecisionIdAsEventKey() {
        when(tickets.findProjectKey(PROJECT)).thenReturn(Optional.of("OPS"));

        notifier.decided(List.of(ticket("SRC-12", WRITER)), List.of(decision("Too vague")), Action.REJECTED);

        var target = new NotificationTarget(
                NotificationTargetType.SOLUTION, TICKET.toString(), "Fix login", "SRC-12", "SRC-12", "OPS");
        verify(notifications)
                .notify(Set.of(WRITER), NotificationType.SOLUTION_REJECTED, target, "Too vague", DECISION.toString());
    }

    @Test
    void AC_001_1_requestChangesNotifiesTheAuthorWithTheComment() {
        notifier.decided(List.of(ticket("SRC-12", WRITER)), List.of(decision("Add steps")), Action.CHANGES_REQUESTED);

        verify(notifications)
                .notify(
                        any(),
                        org.mockito.ArgumentMatchers.eq(NotificationType.SOLUTION_CHANGES_REQUESTED),
                        any(),
                        org.mockito.ArgumentMatchers.eq("Add steps"),
                        org.mockito.ArgumentMatchers.eq(DECISION.toString()));
    }

    @Test
    void AC_001_1_approveNotifiesTheAuthorWithoutText() {
        notifier.decided(List.of(ticket("SRC-12", WRITER)), List.of(decision(null)), Action.APPROVED);

        verify(notifications)
                .notify(
                        org.mockito.ArgumentMatchers.eq(Set.of(WRITER)),
                        org.mockito.ArgumentMatchers.eq(NotificationType.SOLUTION_APPROVED),
                        any(),
                        org.mockito.ArgumentMatchers.isNull(),
                        org.mockito.ArgumentMatchers.eq(DECISION.toString()));
    }

    @Test
    void AC_001_1_BUG_213_aDecisionWithoutAReviewerAccountStillNotifiesTheAuthor() {
        var orphaned = new TicketDecision(TICKET, null, "REJECTED", "Too vague", Instant.parse("2026-12-08T01:00:00Z"));
        ReflectionTestUtils.setField(orphaned, "id", DECISION);

        notifier.decided(List.of(ticket("SRC-12", WRITER)), List.of(orphaned), Action.REJECTED);

        verify(notifications)
                .notify(
                        eq(Set.of(WRITER)),
                        eq(NotificationType.SOLUTION_REJECTED),
                        any(),
                        eq("Too vague"),
                        eq(DECISION.toString()));
    }

    @Test
    void AC_001_1_BUG_213_aMissingProjectStillNotifiesWithoutAProjectName() {
        when(tickets.findProjectKey(PROJECT)).thenReturn(Optional.empty());

        notifier.decided(List.of(ticket("SRC-12", WRITER)), List.of(decision("Too vague")), Action.REJECTED);

        var target = ArgumentCaptor.forClass(NotificationTarget.class);
        verify(notifications).notify(any(), any(), target.capture(), any(), any());
        assertThat(target.getValue().projectName()).isNull();
    }

    @Test
    void AC_001_1_aTicketWithoutAnAuthorAccountNotifiesNobody() {
        notifier.decided(List.of(ticket("SRC-12", null)), List.of(decision("Too vague")), Action.REJECTED);

        verifyNoInteractions(notifications);
    }

    @Test
    void AC_001_5_shortensAReasonLongerThanTheLimitBeforeNotify() {
        String reason = "word ".repeat(400);

        notifier.decided(List.of(ticket("SRC-12", WRITER)), List.of(decision(reason)), Action.REJECTED);

        var text = ArgumentCaptor.forClass(String.class);
        verify(notifications).notify(any(), any(), any(), text.capture(), anyString());
        assertThat(text.getValue().length()).isLessThanOrEqualTo(1000);
        assertThat(text.getValue()).endsWith("word…");
    }

    @Test
    void AC_007_3_senderPassesOnlyNotificationSnapshot() {
        notifier.decided(List.of(ticket("SRC-12", WRITER)), List.of(decision("Too vague")), Action.REJECTED);

        var recipients = ArgumentCaptor.forClass(Set.class);
        var target = ArgumentCaptor.forClass(NotificationTarget.class);
        verify(notifications).notify(recipients.capture(), any(), target.capture(), any(), any());
        assertThat(recipients.getValue()).containsExactly(WRITER);
        assertThat(target.getValue())
                .extracting("targetType", "targetId", "title", "key", "jiraIssueKey", "projectName")
                .containsExactly(
                        NotificationTargetType.SOLUTION, TICKET.toString(), "Fix login", "SRC-12", "SRC-12", null);
    }

    @Test
    void AC_010_1_aNewVersionGetsNoJiraIssueKeySoItsEmailHasNoUpdateInJira() {
        Ticket version = ticket("SRC-12", WRITER);
        ReflectionTestUtils.setField(version, "source", TicketSource.UPDATE);

        for (Action action : List.of(Action.REJECTED, Action.CHANGES_REQUESTED)) {
            notifier.decided(List.of(version), List.of(decision("Add steps")), action);
        }

        var target = ArgumentCaptor.forClass(NotificationTarget.class);
        verify(notifications, org.mockito.Mockito.times(2)).notify(any(), any(), target.capture(), any(), any());
        assertThat(target.getAllValues())
                .allSatisfy(sent ->
                        assertThat(sent).extracting("key", "jiraIssueKey").containsExactly("SRC-12", null));
    }

    @Test
    void AC_010_1_aSolutionFormTicketKeepsItsJiraIssueKey() {
        notifier.decided(List.of(ticket("SRC-12", WRITER)), List.of(decision("Add steps")), Action.CHANGES_REQUESTED);

        var target = ArgumentCaptor.forClass(NotificationTarget.class);
        verify(notifications).notify(any(), any(), target.capture(), any(), any());
        assertThat(target.getValue().jiraIssueKey()).isEqualTo("SRC-12");
    }

    @Test
    void AC_001_1_waitingReviewNotifiesTheProjectManagersOfTheProject() {
        UUID manager = new UUID(7, 9);
        when(tickets.findProjectManagerIds(PROJECT)).thenReturn(List.of(manager));
        when(tickets.findProjectKey(PROJECT)).thenReturn(Optional.of("OPS"));

        notifier.waitingReview(PROJECT, TICKET, "SRC-12", "Fix login");

        var target = new NotificationTarget(
                NotificationTargetType.SOLUTION, TICKET.toString(), "Fix login", "SRC-12", "SRC-12", "OPS");
        verify(notifications).notify(Set.of(manager), NotificationType.SOLUTION_WAITING_REVIEW, target, null, null);
    }

    @Test
    void AC_001_1_waitingReviewWithoutProjectManagersNotifiesNobody() {
        when(tickets.findProjectManagerIds(PROJECT)).thenReturn(List.of());

        notifier.waitingReview(PROJECT, TICKET, "SRC-12", "Fix login");

        verify(notifications, never()).notify(any(), any(), any(), any(), any());
    }

    private static Ticket ticket(String key, UUID writer) {
        Ticket ticket = Ticket.imported(
                key,
                PROJECT,
                TicketSource.SOLUTION_FORM,
                null,
                "Fix login",
                null,
                null,
                null,
                new Ticket.Solution("s", "r", "steps", null, "scope"));
        ReflectionTestUtils.setField(ticket, "id", TICKET);
        ReflectionTestUtils.setField(ticket, "writerId", writer);
        return ticket;
    }

    private static TicketDecision decision(String feedback) {
        var decision =
                new TicketDecision(TICKET, REVIEWER, "REJECTED", feedback, Instant.parse("2026-12-08T01:00:00Z"));
        ReflectionTestUtils.setField(decision, "id", DECISION);
        return decision;
    }
}

package vn.tsolve.ticket.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import vn.tsolve.ticket.repository.TicketRepository.ProjectKeyRow;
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

    @ParameterizedTest
    @CsvSource(
            nullValues = "NULL",
            value = {
                "APPROVED,SOLUTION_APPROVED,NULL,OPS",
                "REJECTED,SOLUTION_REJECTED,Too vague,OPS",
                "CHANGES_REQUESTED,SOLUTION_CHANGES_REQUESTED,Add steps,NULL"
            })
    void AC_001_1_AC_007_3_AC_010_1_decidedNotifiesAuthorWithSnapshotAndDecisionKey(
            Action action, NotificationType type, String feedback, String projectKey) {
        var row = projectKey(PROJECT, projectKey);
        when(tickets.findProjectKeys(Set.of(PROJECT))).thenReturn(List.of(row));

        notifier.decided(List.of(ticket("SRC-12", WRITER)), List.of(decision(feedback)), action);

        var target = new NotificationTarget(
                NotificationTargetType.SOLUTION, TICKET.toString(), "Fix login", "SRC-12", "SRC-12", projectKey);
        verify(notifications).notify(Set.of(WRITER), type, target, feedback, DECISION.toString());
    }

    @Test
    void loadsProjectKeysOnceForBulkReject_AC_010_1_BUG_654() {
        UUID other = UUID.randomUUID();
        var projects = Set.of(PROJECT, other);
        var rows = List.of(projectKey(other, "IT"), projectKey(PROJECT, "OPS"));
        when(tickets.findProjectKeys(projects)).thenReturn(rows);
        List<Ticket> batch = new ArrayList<>();
        List<TicketDecision> decisions = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            Ticket ticket = ticket("SRC-" + i, WRITER);
            ReflectionTestUtils.setField(ticket, "id", UUID.randomUUID());
            ReflectionTestUtils.setField(ticket, "projectId", i % 2 == 0 ? PROJECT : other);
            batch.add(ticket);
            var decision = new TicketDecision(ticket.getId(), REVIEWER, "REJECTED", "Too vague", Instant.EPOCH);
            ReflectionTestUtils.setField(decision, "id", UUID.randomUUID());
            decisions.add(decision);
        }

        notifier.decided(batch, decisions, Action.REJECTED);

        verify(tickets).findProjectKeys(projects);
        verify(tickets, never()).findProjectKey(any());
        var targets = ArgumentCaptor.forClass(NotificationTarget.class);
        var keys = ArgumentCaptor.forClass(String.class);
        verify(notifications, times(100))
                .notify(
                        eq(Set.of(WRITER)),
                        eq(NotificationType.SOLUTION_REJECTED),
                        targets.capture(),
                        eq("Too vague"),
                        keys.capture());
        for (int i = 0; i < batch.size(); i++) {
            var target = targets.getAllValues().get(i);
            assertThat(target.projectName()).isEqualTo(i % 2 == 0 ? "OPS" : "IT");
            assertThat(target.targetId()).isEqualTo(batch.get(i).getId().toString());
            assertThat(keys.getAllValues().get(i))
                    .isEqualTo(decisions.get(i).getId().toString());
        }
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
        when(tickets.findProjectKeys(Set.of(PROJECT))).thenReturn(List.of());

        notifier.decided(List.of(ticket("SRC-12", WRITER)), List.of(decision("Too vague")), Action.REJECTED);

        var target = ArgumentCaptor.forClass(NotificationTarget.class);
        verify(notifications).notify(any(), any(), target.capture(), any(), any());
        assertThat(target.getValue().projectName()).isNull();
    }

    @Test
    void AC_001_1_aTicketWithoutAnAuthorAccountNotifiesNobodyAndStopsWhenDecisionsRunOut() {
        notifier.decided(List.of(ticket("SRC-12", null)), List.of(decision("Too vague")), Action.REJECTED);
        verifyNoInteractions(notifications);

        notifier.decided(
                List.of(ticket("SRC-12", WRITER), ticket("SRC-13", WRITER)),
                List.of(decision("Too vague")),
                Action.REJECTED);
        verify(notifications, times(1)).notify(any(), any(), any(), any(), any());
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
    void AC_010_1_aNewVersionGetsNoJiraIssueKeySoItsEmailHasNoUpdateInJira() {
        Ticket version = ticket("SRC-12", WRITER);
        ReflectionTestUtils.setField(version, "source", TicketSource.UPDATE);

        for (Action action : List.of(Action.REJECTED, Action.CHANGES_REQUESTED)) {
            notifier.decided(List.of(version), List.of(decision("Add steps")), action);
        }

        var target = ArgumentCaptor.forClass(NotificationTarget.class);
        verify(notifications, times(2)).notify(any(), any(), target.capture(), any(), any());
        assertThat(target.getAllValues())
                .allSatisfy(sent ->
                        assertThat(sent).extracting("key", "jiraIssueKey").containsExactly("SRC-12", null));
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

    private static ProjectKeyRow projectKey(UUID id, String key) {
        var row = mock(ProjectKeyRow.class);
        when(row.getProjectId()).thenReturn(id);
        when(row.getProjectKey()).thenReturn(key);
        return row;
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

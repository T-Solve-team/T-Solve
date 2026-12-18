package vn.tsolve.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import vn.tsolve.identity.service.ProjectRoles;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.service.NotificationService;
import vn.tsolve.review.dto.DeadlineNearTicket;

class ReviewDeadlineNearNotifierTest {

    private final NotificationService notifications = mock(NotificationService.class);
    private final ProjectRoles roles = mock(ProjectRoles.class);
    private final ReviewDeadlineNearNotifier notifier = new ReviewDeadlineNearNotifier(notifications, roles);

    private final UUID ticketId = UUID.randomUUID();
    private final UUID projectId = UUID.randomUUID();
    private final LocalDate due = LocalDate.of(2026, 12, 14);
    private final DeadlineNearTicket ticket =
            new DeadlineNearTicket(ticketId, "SRC-1", "Login restored", projectId, "HELP", due);

    @Test
    void AC_020_4_tellsTheProjectManagersWithTheSolutionTargetAndAKeyPerDueDate() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        when(roles.projectManagers(projectId)).thenReturn(Set.of(first, second));

        notifier.deadlineNear(ticket);

        ArgumentCaptor<NotificationTarget> target = ArgumentCaptor.forClass(NotificationTarget.class);
        verify(notifications)
                .notify(
                        eq(Set.of(first, second)),
                        eq(NotificationType.REVIEW_DEADLINE_NEAR),
                        target.capture(),
                        any(),
                        eq("deadline-near:" + ticketId + ":" + due));
        assertThat(target.getValue())
                .isEqualTo(new NotificationTarget(
                        NotificationTargetType.SOLUTION, ticketId.toString(), "Login restored", "SRC-1", null, "HELP"));
    }

    @Test
    void AC_020_4_aProjectWithoutProjectManagerIsSkipped() {
        when(roles.projectManagers(projectId)).thenReturn(Set.of());

        notifier.deadlineNear(ticket);

        verifyNoInteractions(notifications);
    }
}

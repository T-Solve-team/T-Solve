package vn.tsolve.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import vn.tsolve.identity.dto.ProjectHandedOver;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.service.NotificationService;
import vn.tsolve.notification.service.NotificationTexts;

class ProjectHandoverNotifierTest {

    private final NotificationService notifications = mock(NotificationService.class);
    private final ProjectHandoverNotifier notifier = new ProjectHandoverNotifier(notifications);

    @Test
    void mapsProjectHandedOverToNotifyCall_AC_016_2() {
        UUID projectId = UUID.randomUUID();
        UUID previous = UUID.randomUUID();
        UUID firstRecipient = UUID.randomUUID();
        UUID secondRecipient = UUID.randomUUID();
        String eventKey = UUID.randomUUID() + ":" + previous;
        var event = new ProjectHandedOver(
                projectId,
                previous,
                Set.of(firstRecipient, secondRecipient),
                Instant.parse("2026-12-08T10:00:00Z"),
                "HELP",
                "Support",
                "Handed over from Previous to First, Second",
                eventKey);

        notifier.onProjectHandedOver(event);

        verify(notifications)
                .notify(
                        eq(Set.of(previous, firstRecipient, secondRecipient)),
                        eq(NotificationType.PROJECT_HANDED_OVER),
                        eq(new NotificationTarget(
                                NotificationTargetType.PROJECT, projectId.toString(), "HELP", null, null, "Support")),
                        eq("Handed over from Previous to First, Second"),
                        eq(eventKey));
    }

    @Test
    void fitsOversizedNotificationText_AC_016_2() {
        UUID projectId = UUID.randomUUID();
        UUID previous = UUID.randomUUID();
        UUID recipient = UUID.randomUUID();
        String longText = "Handed over from Previous to " + "Manager ".repeat(200);
        var event = new ProjectHandedOver(
                projectId,
                previous,
                Set.of(recipient),
                Instant.parse("2026-12-08T10:00:00Z"),
                "HELP",
                "Support",
                longText,
                UUID.randomUUID() + ":" + previous);

        notifier.onProjectHandedOver(event);

        var textCaptor = ArgumentCaptor.forClass(String.class);
        verify(notifications)
                .notify(
                        eq(Set.of(previous, recipient)),
                        eq(NotificationType.PROJECT_HANDED_OVER),
                        any(),
                        textCaptor.capture(),
                        eq(event.eventKey()));
        assertThat(textCaptor.getValue())
                .isEqualTo(NotificationTexts.fit(longText))
                .hasSizeLessThanOrEqualTo(1000)
                .endsWith("…");
    }

    @Test
    void propagatesNotifyFailureForRetry_AC_016_4() {
        UUID projectId = UUID.randomUUID();
        UUID previous = UUID.randomUUID();
        UUID recipient = UUID.randomUUID();
        var event = new ProjectHandedOver(
                projectId,
                previous,
                Set.of(recipient),
                Instant.parse("2026-12-08T10:00:00Z"),
                "HELP",
                "Support",
                "Handed over from Previous to Incoming",
                UUID.randomUUID() + ":" + previous);
        doThrow(new IllegalStateException("notify failed"))
                .when(notifications)
                .notify(any(), any(), any(), any(), any());

        assertThatThrownBy(() -> notifier.onProjectHandedOver(event))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("notify failed");
    }
}

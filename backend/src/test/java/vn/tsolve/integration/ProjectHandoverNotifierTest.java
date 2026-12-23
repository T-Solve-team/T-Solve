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
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import vn.tsolve.identity.dto.ProjectHandedOver;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.service.NotificationService;
import vn.tsolve.notification.service.NotificationTexts;

class ProjectHandoverNotifierTest {

    private static final UUID PREVIOUS = UUID.randomUUID();
    private static final UUID FIRST_RECIPIENT = UUID.randomUUID();
    private static final UUID SECOND_RECIPIENT = UUID.randomUUID();

    private final NotificationService notifications = mock(NotificationService.class);
    private final ProjectHandoverNotifier notifier = new ProjectHandoverNotifier(notifications);

    @ParameterizedTest
    @MethodSource("handoverRecipients")
    void mapsProjectHandedOverToNotifyCall_AC_016_2(
            UUID previousAccountId, Set<UUID> recipientIds, Set<UUID> expectedRecipients) {
        UUID projectId = UUID.randomUUID();
        String eventKey = UUID.randomUUID() + ":" + previousAccountId;
        var event = new ProjectHandedOver(
                projectId,
                previousAccountId,
                recipientIds,
                Instant.parse("2026-12-08T10:00:00Z"),
                "HELP",
                "Support",
                "Handed over from Previous to First, Second",
                eventKey);

        notifier.onProjectHandedOver(event);

        verify(notifications)
                .notify(
                        eq(expectedRecipients),
                        eq(NotificationType.PROJECT_HANDED_OVER),
                        eq(new NotificationTarget(
                                NotificationTargetType.PROJECT, projectId.toString(), "HELP", null, null, "Support")),
                        eq("Handed over from Previous to First, Second"),
                        eq(eventKey));
    }

    private static Stream<Arguments> handoverRecipients() {
        return Stream.of(
                Arguments.of(
                        PREVIOUS,
                        Set.of(FIRST_RECIPIENT, SECOND_RECIPIENT),
                        Set.of(PREVIOUS, FIRST_RECIPIENT, SECOND_RECIPIENT)),
                Arguments.of(null, Set.of(FIRST_RECIPIENT), Set.of(FIRST_RECIPIENT)));
    }

    @Test
    void fitsOversizedNotificationText_AC_016_2() {
        UUID projectId = UUID.randomUUID();
        String longText = "Handed over from Previous to " + "Manager ".repeat(200);
        var event = new ProjectHandedOver(
                projectId,
                PREVIOUS,
                Set.of(FIRST_RECIPIENT),
                Instant.parse("2026-12-08T10:00:00Z"),
                "HELP",
                "Support",
                longText,
                UUID.randomUUID() + ":" + PREVIOUS);

        notifier.onProjectHandedOver(event);

        var textCaptor = ArgumentCaptor.forClass(String.class);
        verify(notifications)
                .notify(
                        eq(Set.of(PREVIOUS, FIRST_RECIPIENT)),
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
        var event = new ProjectHandedOver(
                projectId,
                PREVIOUS,
                Set.of(FIRST_RECIPIENT),
                Instant.parse("2026-12-08T10:00:00Z"),
                "HELP",
                "Support",
                "Handed over from Previous to Incoming",
                UUID.randomUUID() + ":" + PREVIOUS);
        doThrow(new IllegalStateException("notify failed"))
                .when(notifications)
                .notify(any(), any(), any(), any(), any());

        assertThatThrownBy(() -> notifier.onProjectHandedOver(event))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("notify failed");
    }
}

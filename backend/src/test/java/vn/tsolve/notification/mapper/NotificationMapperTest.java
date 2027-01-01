package vn.tsolve.notification.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import vn.tsolve.notification.dto.NotificationResponse;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.entity.Notification;

class NotificationMapperTest {

    private static final Instant CREATED = Instant.parse("2026-12-01T10:00:00Z");
    private static final Instant READ = Instant.parse("2026-12-01T11:00:00Z");

    private final NotificationMapper mapper = new NotificationMapperImpl();

    @ParameterizedTest
    @MethodSource("linkCases")
    void AC_003_2_AC_005_11_mapsEntityFieldsAndTargetLink(
            NotificationType type, NotificationTarget target, Instant readAt, String expectedLink) {
        var id = UUID.randomUUID();
        var notification = new Notification(id, UUID.randomUUID(), type, target, "Reason", "ev-1", CREATED, readAt);

        NotificationResponse response = mapper.toResponse(notification);

        assertThat(response)
                .isEqualTo(new NotificationResponse(
                        id,
                        type,
                        target.targetType(),
                        target.targetId(),
                        target.title(),
                        "Reason",
                        CREATED,
                        readAt,
                        expectedLink));
    }

    private static Stream<Arguments> linkCases() {
        return Stream.of(
                Arguments.of(
                        NotificationType.ISSUE_HANDED_OVER,
                        new NotificationTarget(NotificationTargetType.ISSUE, "OPS-1", "Title", "OPS-1", null, "Ops"),
                        null,
                        "/issue-assist/OPS-1"),
                Arguments.of(
                        NotificationType.ISSUE_HANDED_OVER,
                        new NotificationTarget(NotificationTargetType.ISSUE, "ev:1", "Title", null, null, null),
                        null,
                        null),
                Arguments.of(
                        NotificationType.ISSUE_ACTION_FAILED,
                        new NotificationTarget(NotificationTargetType.ISSUE, "ev:2", "Title", "   ", null, null),
                        READ,
                        null),
                Arguments.of(
                        NotificationType.SOLUTION_REJECTED,
                        new NotificationTarget(NotificationTargetType.SOLUTION, "sol-1", "Title", "SRC-1", null, null),
                        READ,
                        "/tickets/sol-1"),
                Arguments.of(
                        NotificationType.KNOWLEDGE_GAP_ASSIGNED,
                        new NotificationTarget(NotificationTargetType.KNOWLEDGE_GAP, "gap-1", "Gap", null, null, null),
                        null,
                        "/knowledge-gaps/gap-1"),
                Arguments.of(
                        NotificationType.PROJECT_HANDED_OVER,
                        new NotificationTarget(NotificationTargetType.PROJECT, "prj-1", "Project", null, null, null),
                        null,
                        "/review-queue"),
                Arguments.of(
                        NotificationType.DEFAULT_RESOLVER_CLEARED,
                        new NotificationTarget(NotificationTargetType.PROJECT, "prj-1", "Project", null, null, null),
                        null,
                        "/jira-integration/projects/prj-1"),
                Arguments.of(
                        NotificationType.JIRA_APP_REMOVED,
                        new NotificationTarget(
                                NotificationTargetType.WORKSPACE, "ws-1", "fake.atlassian.net", null, null, null),
                        null,
                        "/workspace-settings?tracker=jira"));
    }
}

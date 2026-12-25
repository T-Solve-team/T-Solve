package vn.tsolve.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.service.NotificationService;
import vn.tsolve.notification.service.NotificationTexts;
import vn.tsolve.tracker.dto.IssueNotice;

class IssueAssistNotificationBridgeTest {

    private static final UUID RESOLVER_A = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID RESOLVER_B = UUID.fromString("66666666-7777-8888-9999-aaaaaaaaaaaa");
    private static final UUID PM_ID = UUID.fromString("bbbbbbbb-cccc-dddd-eeee-ffffffffffff");
    private static final IssueNotice NOTICE = new IssueNotice("ITSUP-12", "VPN drops every hour", "ITSUP");
    private static final NotificationTarget ISSUE_TARGET = new NotificationTarget(
            NotificationTargetType.ISSUE, "ITSUP-12", "VPN drops every hour", "ITSUP-12", "ITSUP-12", "ITSUP");

    private final NotificationService notifications = mock(NotificationService.class);
    private final IssueAssistNotificationBridge bridge = new IssueAssistNotificationBridge(notifications);
    private final Logger logger = (Logger) LoggerFactory.getLogger(IssueAssistNotificationBridge.class);
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();

    @BeforeEach
    void captureLogs() {
        logs.start();
        logger.addAppender(logs);
    }

    @AfterEach
    void releaseLogs() {
        logger.detachAppender(logs);
        logs.stop();
    }

    @ParameterizedTest
    @MethodSource("notificationCases")
    void notifiesWithExpectedTargetAndText_AC_021_1_AC_021_2_AC_021_5_AC_005_11_BUG_459(
            Consumer<IssueAssistNotificationBridge> call,
            Set<UUID> expectedRecipients,
            NotificationType expectedType,
            NotificationTarget expectedTarget,
            String expectedText,
            String expectedEventKey) {
        call.accept(bridge);

        ArgumentCaptor<NotificationTarget> target = ArgumentCaptor.forClass(NotificationTarget.class);
        verify(notifications)
                .notify(
                        eq(expectedRecipients),
                        eq(expectedType),
                        target.capture(),
                        eq(expectedText),
                        eq(expectedEventKey));
        assertThat(target.getValue()).isEqualTo(expectedTarget);
    }

    private static Stream<Arguments> notificationCases() {
        String noDefaultText = "No Resolver is assigned yet: assign it in Jira";
        String reason = "Closing for no response failed: the workflow has no transition to Done.";
        NotificationTarget keyAsTitle = new NotificationTarget(
                NotificationTargetType.ISSUE, "ITSUP-12", "ITSUP-12", "ITSUP-12", "ITSUP-12", "ITSUP");
        return Stream.of(
                notifyCase(
                        b -> b.handedOver(NOTICE, Set.of(RESOLVER_A), "handover:s1:init"),
                        Set.of(RESOLVER_A),
                        NotificationType.ISSUE_HANDED_OVER,
                        ISSUE_TARGET,
                        null,
                        "handover:s1:init"),
                notifyCase(
                        b -> b.handedOver(
                                NOTICE, Set.of(RESOLVER_A, RESOLVER_B), noDefaultText, "handover:s1:no-default"),
                        Set.of(RESOLVER_A, RESOLVER_B),
                        NotificationType.ISSUE_HANDED_OVER,
                        ISSUE_TARGET,
                        noDefaultText,
                        "handover:s1:no-default"),
                notifyCase(
                        b -> b.handedOver(
                                new IssueNotice("ITSUP-12", "   ", "ITSUP"), Set.of(RESOLVER_A), "handover:s1:init"),
                        Set.of(RESOLVER_A),
                        NotificationType.ISSUE_HANDED_OVER,
                        keyAsTitle,
                        null,
                        "handover:s1:init"),
                notifyCase(
                        b -> b.handedOver(
                                new IssueNotice("ITSUP-12", null, "ITSUP"), Set.of(RESOLVER_A), "handover:s1:init"),
                        Set.of(RESOLVER_A),
                        NotificationType.ISSUE_HANDED_OVER,
                        keyAsTitle,
                        null,
                        "handover:s1:init"),
                notifyCase(
                        b -> b.actionFailed(NOTICE, Set.of(PM_ID), reason, "failed:s1:NO_DONE_TRANSITION:close"),
                        Set.of(PM_ID),
                        NotificationType.ISSUE_ACTION_FAILED,
                        ISSUE_TARGET,
                        reason,
                        "failed:s1:NO_DONE_TRANSITION:close"),
                notifyCase(
                        b -> b.actionFailed(
                                new IssueNotice("   ", "VPN drops every hour", "ITSUP"),
                                Set.of(PM_ID),
                                "reason",
                                "failed:s1:blank"),
                        Set.of(PM_ID),
                        NotificationType.ISSUE_ACTION_FAILED,
                        new NotificationTarget(
                                NotificationTargetType.ISSUE,
                                "failed:s1:blank",
                                "VPN drops every hour",
                                null,
                                null,
                                "ITSUP"),
                        "reason",
                        "failed:s1:blank"),
                notifyCase(
                        b -> b.handedOver(new IssueNotice(null, " ", "ITSUP"), Set.of(RESOLVER_A), "handover:s1:blank"),
                        Set.of(RESOLVER_A),
                        NotificationType.ISSUE_HANDED_OVER,
                        new NotificationTarget(
                                NotificationTargetType.ISSUE, "handover:s1:blank", "Jira issue", null, null, "ITSUP"),
                        null,
                        "handover:s1:blank"),
                notifyCase(
                        b -> b.handedOver(null, Set.of(RESOLVER_B), "handover:s1:no-notice"),
                        Set.of(RESOLVER_B),
                        NotificationType.ISSUE_HANDED_OVER,
                        new NotificationTarget(
                                NotificationTargetType.ISSUE, "handover:s1:no-notice", "Jira issue", null, null, null),
                        null,
                        "handover:s1:no-notice"));
    }

    private static Arguments notifyCase(
            Consumer<IssueAssistNotificationBridge> call,
            Set<UUID> recipients,
            NotificationType type,
            NotificationTarget target,
            String text,
            String eventKey) {
        return Arguments.of(call, recipients, type, target, text, eventKey);
    }

    @ParameterizedTest
    @MethodSource("emptyRecipientCalls")
    void sendsNothingWhenRecipientsEmptyOrNull_AC_021_2_AC_021_5(Consumer<IssueAssistNotificationBridge> call) {
        call.accept(bridge);

        verifyNoInteractions(notifications);
        assertThat(logs.list).isEmpty();
    }

    private static Stream<Consumer<IssueAssistNotificationBridge>> emptyRecipientCalls() {
        return Stream.of(
                b -> b.handedOver(NOTICE, Set.of(), "handover:s1:1"),
                b -> b.handedOver(NOTICE, null, "text", "handover:s1:2"),
                b -> b.actionFailed(NOTICE, Set.of(), "reason", "failed:s1:1"),
                b -> b.actionFailed(NOTICE, null, "reason", "failed:s1:2"));
    }

    @ParameterizedTest
    @MethodSource("notifyFailureCases")
    void neverThrowsOnNotifyFailureAndLogsOnlySafeFields_AC_021_1_AC_021_5_AC_021_7_AC_005_11_BUG_459(
            RuntimeException failure,
            Consumer<IssueAssistNotificationBridge> call,
            String[] expectedParts,
            String[] forbiddenParts) {
        doThrow(failure).when(notifications).notify(any(), any(), any(), any(), any());

        assertThatCode(() -> call.accept(bridge)).doesNotThrowAnyException();

        assertThat(logs.list).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getThrowableProxy()).isNull();
            assertThat(event.getFormattedMessage()).contains(expectedParts).doesNotContain(forbiddenParts);
        });
    }

    private static Stream<Arguments> notifyFailureCases() {
        return Stream.of(
                failureCase(
                        new IllegalStateException("Failed for pm@acme.test on Confidential summary"),
                        b -> b.actionFailed(
                                new IssueNotice("ITSUP-99", "Confidential VPN summary", "ITSUP"),
                                Set.of(PM_ID, RESOLVER_A),
                                "Private reporter comment body",
                                "failed:s1:ASSIGNEE_REFUSED:init"),
                        new String[] {"ISSUE_ACTION_FAILED", "ITSUP-99", "2"},
                        new String[] {
                            "Confidential VPN summary",
                            "Private reporter comment body",
                            "pm@acme.test",
                            "Confidential summary",
                            "failed:s1:ASSIGNEE_REFUSED:init"
                        }),
                failureCase(
                        new RuntimeException("Down for resolver@acme.test"),
                        b -> b.handedOver(
                                new IssueNotice("ITSUP-77", "Sensitive issue summary", "ITSUP"),
                                Set.of(RESOLVER_A),
                                "Private comment text",
                                "handover:s1:init"),
                        new String[] {"ISSUE_HANDED_OVER", "ITSUP-77", "1"},
                        new String[] {
                            "Sensitive issue summary", "Private comment text", "resolver@acme.test", "handover:s1:init"
                        }),
                failureCase(
                        new IllegalStateException("Down"),
                        b -> b.actionFailed(
                                new IssueNotice(" ", "Confidential VPN summary", "ITSUP"),
                                Set.of(PM_ID),
                                "Private reporter comment body",
                                "failed:s1:blank"),
                        new String[] {"ISSUE_ACTION_FAILED", "no key", "1"},
                        new String[] {"Confidential VPN summary", "Private reporter comment body", "failed:s1:blank"}));
    }

    private static Arguments failureCase(
            RuntimeException failure,
            Consumer<IssueAssistNotificationBridge> call,
            String[] expectedParts,
            String[] forbiddenParts) {
        return Arguments.of(failure, call, expectedParts, forbiddenParts);
    }

    @Test
    void shortensTextOver1000CharactersWithNotificationTextsFit_AC_021_5() {
        String longText = "Action failed in Jira: " + "word ".repeat(250);

        bridge.actionFailed(NOTICE, Set.of(PM_ID), longText, "failed:s1:long");

        ArgumentCaptor<String> sentText = ArgumentCaptor.forClass(String.class);
        verify(notifications)
                .notify(
                        eq(Set.of(PM_ID)),
                        eq(NotificationType.ISSUE_ACTION_FAILED),
                        any(NotificationTarget.class),
                        sentText.capture(),
                        eq("failed:s1:long"));
        assertThat(sentText.getValue())
                .isEqualTo(NotificationTexts.fit(longText))
                .endsWith("…");
        assertThat(sentText.getValue().length()).isLessThanOrEqualTo(1000);
    }

    @ParameterizedTest
    @MethodSource("missingKeysCalls")
    void blankIssueKeyAndEventKeyStoresNothing_AC_005_11_BUG_459(Consumer<IssueAssistNotificationBridge> call) {
        call.accept(bridge);

        verifyNoInteractions(notifications);
        assertThat(logs.list).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getThrowableProxy()).isNull();
            assertThat(event.getFormattedMessage()).contains("ISSUE_", "1").doesNotContain("Sensitive title");
        });
    }

    private static Stream<Consumer<IssueAssistNotificationBridge>> missingKeysCalls() {
        return Stream.of(
                b -> b.handedOver(null, Set.of(RESOLVER_A), null),
                b -> b.actionFailed(new IssueNotice("   ", "Sensitive title", "ITSUP"), Set.of(PM_ID), "reason", " "));
    }
}

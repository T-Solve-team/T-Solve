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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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

    @Test
    void sendsHandedOverWithIssueTargetAndEventKey_AC_021_1() {
        bridge.handedOver(NOTICE, Set.of(RESOLVER_A), "handover:s1:init");

        ArgumentCaptor<NotificationTarget> target = ArgumentCaptor.forClass(NotificationTarget.class);
        verify(notifications)
                .notify(
                        eq(Set.of(RESOLVER_A)),
                        eq(NotificationType.ISSUE_HANDED_OVER),
                        target.capture(),
                        eq(null),
                        eq("handover:s1:init"));
        assertThat(target.getValue())
                .isEqualTo(new NotificationTarget(
                        NotificationTargetType.ISSUE,
                        "ITSUP-12",
                        "VPN drops every hour",
                        "ITSUP-12",
                        "ITSUP-12",
                        "ITSUP"));
    }

    @Test
    void sendsHandedOverTextToEveryResolver_AC_021_2() {
        String text = "No Resolver is assigned yet: assign it in Jira";

        bridge.handedOver(NOTICE, Set.of(RESOLVER_A, RESOLVER_B), text, "handover:s1:no-default");

        ArgumentCaptor<NotificationTarget> target = ArgumentCaptor.forClass(NotificationTarget.class);
        verify(notifications)
                .notify(
                        eq(Set.of(RESOLVER_A, RESOLVER_B)),
                        eq(NotificationType.ISSUE_HANDED_OVER),
                        target.capture(),
                        eq(text),
                        eq("handover:s1:no-default"));
        assertThat(target.getValue())
                .isEqualTo(new NotificationTarget(
                        NotificationTargetType.ISSUE,
                        "ITSUP-12",
                        "VPN drops every hour",
                        "ITSUP-12",
                        "ITSUP-12",
                        "ITSUP"));
    }

    @Test
    void fallsBackToIssueKeyWhenNoticeTitleIsBlank_AC_021_1() {
        IssueNotice blankTitle = new IssueNotice("ITSUP-12", "   ", "ITSUP");

        bridge.handedOver(blankTitle, Set.of(RESOLVER_A), "handover:s1:init");

        ArgumentCaptor<NotificationTarget> target = ArgumentCaptor.forClass(NotificationTarget.class);
        verify(notifications)
                .notify(
                        eq(Set.of(RESOLVER_A)),
                        eq(NotificationType.ISSUE_HANDED_OVER),
                        target.capture(),
                        eq(null),
                        eq("handover:s1:init"));
        assertThat(target.getValue().title()).isEqualTo("ITSUP-12");
    }

    @Test
    void sendsActionFailedWithReasonTextAndEventKey_AC_021_5() {
        String reason = "Closing for no response failed: the workflow has no transition to Done.";

        bridge.actionFailed(NOTICE, Set.of(PM_ID), reason, "failed:s1:NO_DONE_TRANSITION:close");

        ArgumentCaptor<NotificationTarget> target = ArgumentCaptor.forClass(NotificationTarget.class);
        verify(notifications)
                .notify(
                        eq(Set.of(PM_ID)),
                        eq(NotificationType.ISSUE_ACTION_FAILED),
                        target.capture(),
                        eq(reason),
                        eq("failed:s1:NO_DONE_TRANSITION:close"));
        assertThat(target.getValue())
                .isEqualTo(new NotificationTarget(
                        NotificationTargetType.ISSUE,
                        "ITSUP-12",
                        "VPN drops every hour",
                        "ITSUP-12",
                        "ITSUP-12",
                        "ITSUP"));
    }

    @Test
    void sendsNothingWhenRecipientsEmptyOrNull_AC_021_2_AC_021_5() {
        bridge.handedOver(NOTICE, Set.of(), "handover:s1:1");
        bridge.handedOver(NOTICE, null, "text", "handover:s1:2");
        bridge.actionFailed(NOTICE, Set.of(), "reason", "failed:s1:1");
        bridge.actionFailed(NOTICE, null, "reason", "failed:s1:2");

        verifyNoInteractions(notifications);
        assertThat(logs.list).isEmpty();
    }

    @Test
    void neverThrowsOnActionFailedErrorAndLogsOnlyTypeIssueKeyAndRecipientCount_AC_021_5_AC_021_7() {
        doThrow(new IllegalStateException("Failed for pm@acme.test on Confidential summary"))
                .when(notifications)
                .notify(any(), any(), any(), any(), any());
        IssueNotice sensitiveNotice = new IssueNotice("ITSUP-99", "Confidential VPN summary", "ITSUP");

        assertThatCode(() -> bridge.actionFailed(
                        sensitiveNotice,
                        Set.of(PM_ID, RESOLVER_A),
                        "Private reporter comment body",
                        "failed:s1:ASSIGNEE_REFUSED:init"))
                .doesNotThrowAnyException();

        assertThat(logs.list).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getThrowableProxy()).isNull();
            assertThat(event.getFormattedMessage())
                    .contains("ISSUE_ACTION_FAILED")
                    .contains("ITSUP-99")
                    .contains("2")
                    .doesNotContain("Confidential VPN summary")
                    .doesNotContain("Private reporter comment body")
                    .doesNotContain("pm@acme.test")
                    .doesNotContain("Confidential summary")
                    .doesNotContain("failed:s1:ASSIGNEE_REFUSED:init");
        });
    }

    @Test
    void neverThrowsOnHandedOverErrorAndLogsOnlyTypeIssueKeyAndRecipientCount_AC_021_1_AC_021_7() {
        doThrow(new RuntimeException("Down for resolver@acme.test"))
                .when(notifications)
                .notify(any(), any(), any(), any(), any());
        IssueNotice sensitiveNotice = new IssueNotice("ITSUP-77", "Sensitive issue summary", "ITSUP");

        assertThatCode(() -> bridge.handedOver(
                        sensitiveNotice, Set.of(RESOLVER_A), "Private comment text", "handover:s1:init"))
                .doesNotThrowAnyException();

        assertThat(logs.list).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getThrowableProxy()).isNull();
            assertThat(event.getFormattedMessage())
                    .contains("ISSUE_HANDED_OVER")
                    .contains("ITSUP-77")
                    .contains("1")
                    .doesNotContain("Sensitive issue summary")
                    .doesNotContain("Private comment text")
                    .doesNotContain("resolver@acme.test")
                    .doesNotContain("handover:s1:init");
        });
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

    @Test
    void blankIssueKeyStillNotifiesWithEventKeyTarget_AC_005_11_BUG_459() {
        bridge.actionFailed(
                new IssueNotice("   ", "VPN drops every hour", "ITSUP"), Set.of(PM_ID), "reason", "failed:s1:blank");

        ArgumentCaptor<NotificationTarget> target = ArgumentCaptor.forClass(NotificationTarget.class);
        verify(notifications)
                .notify(
                        eq(Set.of(PM_ID)),
                        eq(NotificationType.ISSUE_ACTION_FAILED),
                        target.capture(),
                        eq("reason"),
                        eq("failed:s1:blank"));
        assertThat(target.getValue())
                .isEqualTo(new NotificationTarget(
                        NotificationTargetType.ISSUE, "failed:s1:blank", "VPN drops every hour", null, null, "ITSUP"));
    }

    @Test
    void blankIssueKeyAndTitleUsesJiraIssueTitle_AC_005_11_BUG_459() {
        bridge.handedOver(new IssueNotice(null, " ", "ITSUP"), Set.of(RESOLVER_A), "handover:s1:blank");
        bridge.handedOver(null, Set.of(RESOLVER_B), "handover:s1:no-notice");

        ArgumentCaptor<NotificationTarget> target = ArgumentCaptor.forClass(NotificationTarget.class);
        verify(notifications)
                .notify(
                        eq(Set.of(RESOLVER_A)),
                        eq(NotificationType.ISSUE_HANDED_OVER),
                        target.capture(),
                        eq(null),
                        eq("handover:s1:blank"));
        assertThat(target.getValue())
                .isEqualTo(new NotificationTarget(
                        NotificationTargetType.ISSUE, "handover:s1:blank", "Jira issue", null, null, "ITSUP"));
        ArgumentCaptor<NotificationTarget> noNotice = ArgumentCaptor.forClass(NotificationTarget.class);
        verify(notifications)
                .notify(
                        eq(Set.of(RESOLVER_B)),
                        eq(NotificationType.ISSUE_HANDED_OVER),
                        noNotice.capture(),
                        eq(null),
                        eq("handover:s1:no-notice"));
        assertThat(noNotice.getValue())
                .isEqualTo(new NotificationTarget(
                        NotificationTargetType.ISSUE, "handover:s1:no-notice", "Jira issue", null, null, null));
    }

    @Test
    void blankIssueKeyAndEventKeyStoresNothing_AC_005_11_BUG_459() {
        bridge.handedOver(null, Set.of(RESOLVER_A), null);
        bridge.actionFailed(new IssueNotice("   ", "Sensitive title", "ITSUP"), Set.of(PM_ID), "reason", " ");

        verifyNoInteractions(notifications);
        assertThat(logs.list).hasSize(2).allSatisfy(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getThrowableProxy()).isNull();
            assertThat(event.getFormattedMessage())
                    .contains("ISSUE_")
                    .contains("1")
                    .doesNotContain("Sensitive title");
        });
    }

    @Test
    void blankIssueKeyFailureLogsNoKeyAndNoTitle_AC_005_11_BUG_459() {
        doThrow(new IllegalStateException("Down")).when(notifications).notify(any(), any(), any(), any(), any());

        assertThatCode(() -> bridge.actionFailed(
                        new IssueNotice(" ", "Confidential VPN summary", "ITSUP"),
                        Set.of(PM_ID),
                        "Private reporter comment body",
                        "failed:s1:blank"))
                .doesNotThrowAnyException();

        assertThat(logs.list).singleElement().satisfies(event -> assertThat(event.getFormattedMessage())
                .contains("ISSUE_ACTION_FAILED", "no key", "1")
                .doesNotContain("Confidential VPN summary", "Private reporter comment body", "failed:s1:blank"));
    }
}

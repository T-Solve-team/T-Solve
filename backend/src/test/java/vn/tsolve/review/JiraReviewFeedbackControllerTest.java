package vn.tsolve.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.security.access.AccessDeniedException;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.review.controller.JiraReviewFeedbackController;
import vn.tsolve.review.service.ReviewJiraAccess;
import vn.tsolve.review.service.ReviewJiraAccess.WriterIssue;
import vn.tsolve.ticket.dto.TicketReviewView.Feedback;
import vn.tsolve.ticket.dto.TicketReviewView.StatusFeedback;
import vn.tsolve.ticket.service.TicketReviewReadService;

class JiraReviewFeedbackControllerTest {

    @Test
    void missingReviewerNameReturnsNoFeedback_BUG_135() {
        var reads = mock(TicketReviewReadService.class);
        var access = mock(ReviewJiraAccess.class);
        UUID writer = UUID.randomUUID();
        when(access.inWriterIssue(any(), anyString(), any())).thenAnswer(invocation -> {
            Function<WriterIssue, Object> read = invocation.getArgument(2);
            return read.apply(new WriterIssue(writer, new UUID(0, 10)));
        });
        when(reads.jiraFeedback(new UUID(0, 10), writer, "OPS-1"))
                .thenReturn(Optional.of(new Feedback(UUID.randomUUID(), "Explain the workaround")));
        var controller = new JiraReviewFeedbackController(reads, Optional.of(access));
        assertThat(controller
                        .feedback(new JiraAppPrincipal("cloud", "writer", null), "OPS-1")
                        .feedback())
                .isNull();
    }

    @Test
    void answersTheRejectReasonAsRejected_AC_009_13() {
        var reads = mock(TicketReviewReadService.class);
        var access = writerAccess();
        UUID reviewer = UUID.randomUUID();
        when(reads.jiraFeedback(new UUID(0, 10), WRITER, "OPS-1")).thenReturn(Optional.empty());
        when(reads.jiraRejection(new UUID(0, 10), WRITER, "OPS-1"))
                .thenReturn(Optional.of(new Feedback(reviewer, "Wrong root cause")));
        when(access.accountName(reviewer)).thenReturn(Optional.of("Review Manager"));
        var controller = new JiraReviewFeedbackController(reads, Optional.of(access));

        var feedback = controller
                .feedback(new JiraAppPrincipal("cloud", "writer", null), "OPS-1")
                .feedback();

        assertThat(feedback.code()).isEqualTo("REJECTED");
        assertThat(feedback.params())
                .containsExactlyInAnyOrderEntriesOf(
                        Map.of("manager_name", "Review Manager", "reason", "Wrong root cause"));
    }

    @Test
    void missingReviewerNameReturnsNoRejection_AC_009_13() {
        var reads = mock(TicketReviewReadService.class);
        var access = writerAccess();
        UUID reviewer = UUID.randomUUID();
        when(reads.jiraFeedback(new UUID(0, 10), WRITER, "OPS-1")).thenReturn(Optional.empty());
        when(reads.jiraRejection(new UUID(0, 10), WRITER, "OPS-1"))
                .thenReturn(Optional.of(new Feedback(reviewer, "Wrong root cause")));
        when(access.accountName(reviewer)).thenReturn(Optional.of(" "));
        var controller = new JiraReviewFeedbackController(reads, Optional.of(access));

        assertThat(controller
                        .feedback(new JiraAppPrincipal("cloud", "writer", null), "OPS-1")
                        .feedback())
                .isNull();
    }

    private static ReviewJiraAccess writerAccess() {
        var access = mock(ReviewJiraAccess.class);
        when(access.inWriterIssue(any(), anyString(), any())).thenAnswer(invocation -> {
            Function<WriterIssue, Object> read = invocation.getArgument(2);
            return read.apply(new WriterIssue(WRITER, new UUID(0, 10)));
        });
        return access;
    }

    private static final UUID WRITER = UUID.fromString("00000000-0000-0000-0000-0000000000aa");

    @Test
    void refusesToReadWithoutTrustedWorkspaceIntegration_AC_009_6() {
        var reads = mock(TicketReviewReadService.class);
        var controller = new JiraReviewFeedbackController(reads, Optional.empty());

        assertThatThrownBy(() -> controller.feedback(new JiraAppPrincipal("cloud", "writer", null), "OPS-1"))
                .isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(reads);
    }

    static Stream<Arguments> statusFeedback() {
        Map<String, String> unpublishedNoReason = new LinkedHashMap<>();
        unpublishedNoReason.put("manager_name", "Phạm Tùng Dương");
        unpublishedNoReason.put("reason", null);
        return Stream.of(
                // feedback of the issue's ticket, the actor's name, expected code, expected params (null = no feedback)
                Arguments.of(
                        new StatusFeedback("NEEDS_UPDATE", null, "Marked wrong"),
                        null,
                        "NEEDS_UPDATE",
                        Map.of("reason", "Marked wrong")),
                Arguments.of(new StatusFeedback("NEEDS_UPDATE", null, null), null, null, null),
                Arguments.of(new StatusFeedback("NEEDS_UPDATE", null, " "), null, null, null),
                Arguments.of(new StatusFeedback("NEW_VERSION_OPEN", null, null), null, "NEW_VERSION_OPEN", Map.of()),
                Arguments.of(new StatusFeedback("UNPUBLISHED", null, "Old"), "unused", null, null),
                Arguments.of(new StatusFeedback("UNPUBLISHED", MANAGER, null), null, null, null),
                Arguments.of(new StatusFeedback("UNPUBLISHED", MANAGER, null), " ", null, null),
                Arguments.of(
                        new StatusFeedback("UNPUBLISHED", MANAGER, null),
                        "Phạm Tùng Dương",
                        "UNPUBLISHED",
                        unpublishedNoReason),
                Arguments.of(
                        new StatusFeedback("UNPUBLISHED", MANAGER, " "),
                        "Phạm Tùng Dương",
                        "UNPUBLISHED",
                        unpublishedNoReason),
                Arguments.of(
                        new StatusFeedback("UNPUBLISHED", MANAGER, "Process changed"),
                        "Phạm Tùng Dương",
                        "UNPUBLISHED",
                        Map.of("manager_name", "Phạm Tùng Dương", "reason", "Process changed")),
                Arguments.of(new StatusFeedback("SOMETHING_ELSE", null, "x"), null, null, null));
    }

    @ParameterizedTest
    @MethodSource("statusFeedback")
    void answersEveryMemberWithTheStatusFeedbackOfTheIssuesTicket_AC_009_13_E11(
            StatusFeedback status, String actorName, String code, Map<String, String> params) {
        var reads = mock(TicketReviewReadService.class);
        var access = writerAccess();
        when(reads.jiraStatusFeedback(new UUID(0, 10), "OPS-1")).thenReturn(Optional.of(status));
        when(access.accountName(MANAGER)).thenReturn(Optional.ofNullable(actorName));

        var feedback = new JiraReviewFeedbackController(reads, Optional.of(access))
                .feedback(new JiraAppPrincipal("cloud", "member", null), "OPS-1")
                .feedback();

        if (code == null) {
            assertThat(feedback).isNull();
        } else {
            assertThat(feedback.code()).isEqualTo(code);
            assertThat(feedback.params()).containsExactlyInAnyOrderEntriesOf(params);
        }
    }

    private static final UUID MANAGER = UUID.fromString("00000000-0000-0000-0000-0000000000bb");

    @Test
    void keepsTheWritersChangeRequestBeforeTheStatusFeedback_AC_009_13() {
        var reads = mock(TicketReviewReadService.class);
        var access = writerAccess();
        UUID reviewer = UUID.randomUUID();
        when(reads.jiraFeedback(new UUID(0, 10), WRITER, "OPS-1"))
                .thenReturn(Optional.of(new Feedback(reviewer, "Explain the workaround")));
        when(access.accountName(reviewer)).thenReturn(Optional.of("Review Manager"));
        var feedback = new JiraReviewFeedbackController(reads, Optional.of(access))
                .feedback(new JiraAppPrincipal("cloud", "writer", null), "OPS-1")
                .feedback();

        assertThat(feedback.code()).isEqualTo("MSG64");
        verify(reads, never()).jiraStatusFeedback(any(), anyString());
    }
}

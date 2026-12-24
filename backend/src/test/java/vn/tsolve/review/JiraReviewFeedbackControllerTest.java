package vn.tsolve.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.security.access.AccessDeniedException;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.review.controller.JiraReviewFeedbackController;
import vn.tsolve.review.controller.JiraReviewFeedbackController.Message;
import vn.tsolve.review.service.ReviewJiraAccess;
import vn.tsolve.review.service.ReviewJiraAccess.WriterIssue;
import vn.tsolve.ticket.dto.TicketReviewView.Feedback;
import vn.tsolve.ticket.dto.TicketReviewView.StatusFeedback;
import vn.tsolve.ticket.service.TicketReviewReadService;

class JiraReviewFeedbackControllerTest {

    private static final UUID WRITER = UUID.fromString("00000000-0000-0000-0000-0000000000aa");
    private static final UUID MANAGER = UUID.fromString("00000000-0000-0000-0000-0000000000bb");
    private static final UUID PROJECT = new UUID(0, 10);

    @ParameterizedTest
    @MethodSource("feedbackCases")
    void answersJiraFeedbackRejectionAndStatusMessages_AC_009_13_E11_BUG_135(
            Optional<Feedback> changeRequest,
            Optional<Feedback> rejection,
            Optional<StatusFeedback> status,
            String actorName,
            Message expected) {
        var reads = mock(TicketReviewReadService.class);
        var access = writerAccess();
        when(reads.jiraFeedback(PROJECT, WRITER, "OPS-1")).thenReturn(changeRequest);
        when(reads.jiraRejection(PROJECT, WRITER, "OPS-1")).thenReturn(rejection);
        when(reads.jiraStatusFeedback(PROJECT, "OPS-1")).thenReturn(status);
        when(access.accountName(MANAGER)).thenReturn(Optional.ofNullable(actorName));

        var feedback = new JiraReviewFeedbackController(reads, Optional.of(access))
                .feedback(new JiraAppPrincipal("cloud", "writer", null), "OPS-1")
                .feedback();

        assertThat(feedback).isEqualTo(expected);
    }

    private static Stream<Arguments> feedbackCases() {
        Map<String, String> unpublishedNoReason = new LinkedHashMap<>();
        unpublishedNoReason.put("manager_name", "Phạm Tùng Dương");
        unpublishedNoReason.put("reason", null);
        return Stream.of(
                Arguments.of(
                        Optional.of(new Feedback(MANAGER, "Explain the workaround")),
                        Optional.empty(),
                        Optional.empty(),
                        null,
                        null),
                Arguments.of(
                        Optional.of(new Feedback(MANAGER, "Explain the workaround")),
                        Optional.empty(),
                        Optional.empty(),
                        "Review Manager",
                        new Message(
                                "MSG64",
                                Map.of("manager_name", "Review Manager", "comment", "Explain the workaround"))),
                Arguments.of(
                        Optional.empty(),
                        Optional.of(new Feedback(MANAGER, "Wrong root cause")),
                        Optional.empty(),
                        "Review Manager",
                        new Message(
                                "REJECTED", Map.of("manager_name", "Review Manager", "reason", "Wrong root cause"))),
                Arguments.of(
                        Optional.empty(),
                        Optional.of(new Feedback(MANAGER, "Wrong root cause")),
                        Optional.empty(),
                        " ",
                        null),
                Arguments.of(
                        Optional.empty(),
                        Optional.empty(),
                        Optional.of(new StatusFeedback("NEEDS_UPDATE", null, "Marked wrong")),
                        null,
                        new Message("NEEDS_UPDATE", Map.of("reason", "Marked wrong"))),
                Arguments.of(
                        Optional.empty(),
                        Optional.empty(),
                        Optional.of(new StatusFeedback("NEEDS_UPDATE", null, " ")),
                        null,
                        null),
                Arguments.of(
                        Optional.empty(),
                        Optional.empty(),
                        Optional.of(new StatusFeedback("NEW_VERSION_OPEN", null, null)),
                        null,
                        new Message("NEW_VERSION_OPEN", Map.of())),
                Arguments.of(
                        Optional.empty(),
                        Optional.empty(),
                        Optional.of(new StatusFeedback("UNPUBLISHED", MANAGER, null)),
                        " ",
                        null),
                Arguments.of(
                        Optional.empty(),
                        Optional.empty(),
                        Optional.of(new StatusFeedback("UNPUBLISHED", MANAGER, null)),
                        "Phạm Tùng Dương",
                        new Message("UNPUBLISHED", unpublishedNoReason)),
                Arguments.of(
                        Optional.empty(),
                        Optional.empty(),
                        Optional.of(new StatusFeedback("UNPUBLISHED", MANAGER, " ")),
                        "Phạm Tùng Dương",
                        new Message("UNPUBLISHED", unpublishedNoReason)),
                Arguments.of(
                        Optional.empty(),
                        Optional.empty(),
                        Optional.of(new StatusFeedback("UNPUBLISHED", MANAGER, "Process changed")),
                        "Phạm Tùng Dương",
                        new Message(
                                "UNPUBLISHED", Map.of("manager_name", "Phạm Tùng Dương", "reason", "Process changed"))),
                Arguments.of(
                        Optional.empty(),
                        Optional.empty(),
                        Optional.of(new StatusFeedback("SOMETHING_ELSE", null, "x")),
                        null,
                        null));
    }

    @ParameterizedTest
    @MethodSource("refusedCallers")
    void refusesCallerWithoutVerifiedJiraUserOrWorkspaceAccess_AC_009_6(
            JiraAppPrincipal caller, boolean hasAccess, String expectedMessage) {
        var reads = mock(TicketReviewReadService.class);
        var access = mock(ReviewJiraAccess.class);
        var controller = new JiraReviewFeedbackController(reads, hasAccess ? Optional.of(access) : Optional.empty());

        assertThatThrownBy(() -> controller.feedback(caller, "OPS-1"))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage(expectedMessage);

        verifyNoInteractions(reads, access);
    }

    private static Stream<Arguments> refusedCallers() {
        return Stream.of(
                Arguments.of(null, true, "Verified Jira user required"),
                Arguments.of(new JiraAppPrincipal("cloud", null, null), true, "Verified Jira user required"),
                Arguments.of(new JiraAppPrincipal("cloud", "   ", null), true, "Verified Jira user required"),
                Arguments.of(new JiraAppPrincipal("cloud", "writer", null), false, "Verified Jira access required"));
    }

    private static ReviewJiraAccess writerAccess() {
        var access = mock(ReviewJiraAccess.class);
        when(access.inWriterIssue(any(), anyString(), any())).thenAnswer(invocation -> {
            Function<WriterIssue, Object> read = invocation.getArgument(2);
            return read.apply(new WriterIssue(WRITER, PROJECT));
        });
        return access;
    }
}

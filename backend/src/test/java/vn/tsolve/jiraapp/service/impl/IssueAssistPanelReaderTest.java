package vn.tsolve.jiraapp.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;
import vn.tsolve.chatbot.answer.service.AskConversationLinks;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.identity.service.ProjectRoles;
import vn.tsolve.jiraapp.dto.AiReply;
import vn.tsolve.jiraapp.dto.IssueAssistPart;
import vn.tsolve.jiraapp.dto.JiraIssueContext.Member;
import vn.tsolve.jiraapp.dto.PossibleDuplicate;
import vn.tsolve.jiraapp.dto.SourceSolution;
import vn.tsolve.ticket.dto.OpenableSolution;
import vn.tsolve.ticket.service.SolutionFormTicketService;
import vn.tsolve.triage.dto.IssueAssistDecision;
import vn.tsolve.triage.dto.PanelDetail;
import vn.tsolve.triage.service.IssueAssistPanel;

/** One case per branch of the Issue Assist part of the panel (jira-app STORY-015). */
class IssueAssistPanelReaderTest {

    private static final String KEY = "SAM1-11";
    private static final String CLOUD = "cloud-1";
    private static final String ORIGIN = "https://acme.tsolve.io.vn";
    private static final Instant AT = Instant.parse("2026-12-14T02:12:00Z");
    private static final UUID BEST = UUID.fromString("00000000-0000-0000-0000-0000000000b1");
    private static final UUID PROJECT = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    private static final BigDecimal CONFIDENCE = new BigDecimal("0.875");
    private static final TSolveUser USER = new TSolveUser(UUID.randomUUID(), "an@acme.test", "An", Set.of());

    private final IssueAssistPanel issueAssist = mock(IssueAssistPanel.class);
    private final SolutionFormTicketService tickets = mock(SolutionFormTicketService.class);
    private final WorkspaceSiteOrigin origins = mock(WorkspaceSiteOrigin.class);
    private final AskConversationLinks askLogs = mock(AskConversationLinks.class);
    private final ProjectRoles roles = mock(ProjectRoles.class);
    private final IssueAssistPanelReader reader =
            new IssueAssistPanelReader(issueAssist, tickets, origins, askLogs, roles);

    @BeforeEach
    void site() {
        when(issueAssist.detailPath(KEY)).thenReturn("/issue-assist/SAM1-11");
        when(origins.of(CLOUD)).thenReturn(Optional.of(ORIGIN));
    }

    private void detail(Instant at, String commentId, BigDecimal confidence, UUID best, boolean asked) {
        when(issueAssist.detail(KEY, USER))
                .thenReturn(Optional.of(new PanelDetail(at, commentId, confidence, best, asked, null, false)));
    }

    @Test
    void suggestsTheOpenableSolutionToAResolverOnly_AC_004_14_BUG_629() {
        Member member = new Member(USER, PROJECT);
        detail(null, null, CONFIDENCE, BEST, false);
        when(tickets.findOpenableSolution(USER.id(), BEST))
                .thenReturn(Optional.of(new OpenableSolution(BEST, "Reset VPN profile", false)));

        assertThat(reader.suggested(member, KEY, CLOUD)).isNull();

        when(roles.isResolver(USER.id(), PROJECT)).thenReturn(true);
        assertThat(reader.suggested(member, KEY, CLOUD))
                .isEqualTo(new SourceSolution(BEST, "Reset VPN profile", ORIGIN + "/tickets/" + BEST, false));
    }

    @Test
    void suggestsNothingWhenTheReadFails_AC_004_14() {
        when(roles.isResolver(USER.id(), PROJECT)).thenReturn(true);
        when(issueAssist.detail(KEY, USER)).thenThrow(new IllegalStateException("down"));

        assertThat(reader.suggested(new Member(USER, PROJECT), KEY, CLOUD)).isNull();
    }

    static Stream<Optional<PanelDetail>> nothingToShow() {
        return Stream.of(
                Optional.empty(), Optional.of(new PanelDetail(AT, null, CONFIDENCE, BEST, false, null, false)));
    }

    @ParameterizedTest
    @MethodSource("nothingToShow")
    void showsNoPartWithoutAResultOrWithoutACommentIdAndNotAskedFirst_AC_015_13_E5(Optional<PanelDetail> detail) {
        when(issueAssist.detail(KEY, USER)).thenReturn(detail);

        assertThat(reader.read(USER, KEY, CLOUD)).isNull();
    }

    @Test
    void showsTheReplyItsTimeCommentConfidenceAndOpenableSource_AC_015_1_AC_015_2_AC_015_3() {
        detail(AT, "10042", CONFIDENCE, BEST, false);
        when(tickets.findOpenableSolution(USER.id(), BEST))
                .thenReturn(Optional.of(new OpenableSolution(BEST, "Reset VPN profile", true)));

        assertThat(reader.read(USER, KEY, CLOUD))
                .isEqualTo(new IssueAssistPart(
                        false,
                        ORIGIN + "/issue-assist/SAM1-11",
                        new AiReply(
                                AT,
                                "10042",
                                88,
                                new SourceSolution(BEST, "Reset VPN profile", ORIGIN + "/tickets/" + BEST, true)),
                        false,
                        false,
                        null));
    }

    @Test
    void showsAskedFirstWithoutAReplyOrALinkWhenNotCommentedAndNoSite_AC_015_15() {
        detail(null, "10042", CONFIDENCE, BEST, true);
        when(origins.of(CLOUD)).thenReturn(Optional.empty());

        assertThat(reader.read(USER, KEY, CLOUD)).isEqualTo(new IssueAssistPart(false, null, null, true, false, null));
    }

    @Test
    void showsAskedFirstAndTheLogLinkForAnIssueLinkedToAConversation_AC_015_15() {
        detail(null, null, CONFIDENCE, null, false);
        when(askLogs.hasLog(KEY)).thenReturn(true);

        assertThat(reader.read(USER, KEY, CLOUD))
                .isEqualTo(new IssueAssistPart(false, ORIGIN + "/issue-assist/SAM1-11", null, true, true, null));
    }

    @Test
    void showsAnOpenDuplicateWithoutAReply_AC_015_20_AC_015_21() {
        when(issueAssist.detail(KEY, USER))
                .thenReturn(Optional.of(new PanelDetail(null, null, CONFIDENCE, null, false, "SAM1-7", true)));

        assertThat(reader.read(USER, KEY, CLOUD))
                .isEqualTo(new IssueAssistPart(
                        false,
                        ORIGIN + "/issue-assist/SAM1-11",
                        null,
                        false,
                        false,
                        new PossibleDuplicate("SAM1-7", true)));
    }

    @Test
    void givesASourceWithoutTicketUrlAndZeroPercentWithoutSiteOrConfidence_AC_015_2() {
        detail(AT, "10042", null, BEST, false);
        when(origins.of(CLOUD)).thenReturn(Optional.empty());
        when(tickets.findOpenableSolution(USER.id(), BEST))
                .thenReturn(Optional.of(new OpenableSolution(BEST, "Reset VPN profile", false)));

        assertThat(reader.read(USER, KEY, CLOUD).reply())
                .isEqualTo(new AiReply(AT, "10042", 0, new SourceSolution(BEST, "Reset VPN profile", null, false)));
    }

    @Test
    void givesNoSourceWithoutABestTicket_AC_015_4() {
        detail(AT, "10042", CONFIDENCE, null, false);

        assertThat(reader.read(USER, KEY, CLOUD).reply().source()).isNull();
    }

    @Test
    void handsTheDuplicateDecisionOfTheAccountToTriage_AC_015_22() {
        reader.decideDuplicate(USER, KEY, "CONFIRM");

        verify(issueAssist).decideDuplicate(KEY, USER, new IssueAssistDecision("CONFIRM"));
    }

    @Test
    void marksThePartUnavailableAndLogsOnlyTheIssueAndTheErrorType_AC_015_13_E3_AC_015_14() {
        when(issueAssist.detail(KEY, USER))
                .thenThrow(new IllegalStateException("question of jira-acc-1: how do I reset my VPN password?"));
        Logger logger = (Logger) LoggerFactory.getLogger(IssueAssistPanelReader.class);
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);

        try {
            assertThat(reader.read(USER, KEY, CLOUD)).isEqualTo(IssueAssistPart.failed());
        } finally {
            logger.detachAppender(logs);
        }

        assertThat(logs.list).singleElement().satisfies(entry -> {
            assertThat(entry.getFormattedMessage())
                    .isEqualTo("Issue Assist part unavailable for SAM1-11: IllegalStateException");
            assertThat(entry.getThrowableProxy()).isNull();
        });
    }
}

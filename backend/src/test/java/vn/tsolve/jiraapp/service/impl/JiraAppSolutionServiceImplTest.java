package vn.tsolve.jiraapp.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.jiraapp.dto.IssueAssistPart;
import vn.tsolve.jiraapp.dto.IssuePanelResponse;
import vn.tsolve.jiraapp.dto.JiraIssueContext;
import vn.tsolve.jiraapp.dto.SolutionFormRequest;
import vn.tsolve.jiraapp.dto.SolutionFormResponse;
import vn.tsolve.jiraapp.dto.SolutionFormResponse.Origin;
import vn.tsolve.jiraapp.dto.SourceSolution;
import vn.tsolve.jiraapp.dto.SubmitSolutionRequest;
import vn.tsolve.jiraapp.dto.SubmittedTicketResponse;
import vn.tsolve.jiraapp.exception.JiraAskerNotLinkedException;
import vn.tsolve.jiraapp.exception.JiraIssueAccessDeniedException;
import vn.tsolve.jiraapp.service.JiraIssueAccess;
import vn.tsolve.jiraapp.service.SolutionFormAi;
import vn.tsolve.ticket.dto.SolutionFormSubmission;
import vn.tsolve.ticket.dto.SolutionSections;
import vn.tsolve.ticket.dto.SubmittedSolutionTicket;
import vn.tsolve.ticket.entity.SolutionScope;
import vn.tsolve.ticket.entity.TicketStatus;
import vn.tsolve.ticket.service.IssueSecurityLevels;
import vn.tsolve.ticket.service.SolutionDraftService;
import vn.tsolve.ticket.service.SolutionFormTicketService;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.dto.IssueOutcomeView;
import vn.tsolve.tracker.service.IssueAnswerService;
import vn.tsolve.tracker.service.IssueOutcomes;

class JiraAppSolutionServiceImplTest {

    private static final String ISSUE = "ITSUP-12";
    private static final UUID PROJECT = UUID.fromString("00000000-0000-0000-0000-000000000126");
    private static final UUID TICKET = UUID.fromString("00000000-0000-0000-0000-0000000000aa");
    private static final TSolveUser USER =
            new TSolveUser(UUID.fromString("00000000-0000-0000-0000-000000000001"), "b@x.test", "Ngo Bao", Set.of());
    private static final JiraAppPrincipal CALLER = new JiraAppPrincipal("cloud-1", "jira-1", null);
    private static final SolutionSections SECTIONS = new SolutionSections("Drops", "Old", "Update", "", "Laptops");
    private static final SolutionFormRequest ISSUE_TEXT = new SolutionFormRequest("VPN drops", "After sleep");
    private static final SolutionFormRequest RESUBMIT =
            new SolutionFormRequest("VPN drops", "After sleep", true, false);

    private final JiraIssueAccess access = mock(JiraIssueAccess.class);
    private final SolutionFormTicketService tickets = mock(SolutionFormTicketService.class);
    private final SolutionDraftService drafts = mock(SolutionDraftService.class);
    private final SolutionFormAi ai = mock(SolutionFormAi.class);
    private final IssueAssistPanelReader issueAssist = mock(IssueAssistPanelReader.class);
    private final IssueSecurityLevels securityLevels = mock(IssueSecurityLevels.class);
    private final IssueAnswerService answers = mock(IssueAnswerService.class);
    private final IssueOutcomes outcomes = mock(IssueOutcomes.class);
    private final JiraAppSolutionServiceImpl service = new JiraAppSolutionServiceImpl(
            access, tickets, drafts, ai, mock(RedisAskJobStore.class), issueAssist, securityLevels, answers, outcomes);

    static Stream<Arguments> openedForms() {
        SolutionSections draft = new SolutionSections("Drops", "Old", "Update 5.3", "", "Laptops");
        SolutionSections issueText = new SolutionSections("VPN drops\n\nAfter sleep", "", "", "", "");
        return Stream.of(
                Arguments.of(ISSUE_TEXT, Optional.of(draft), Optional.empty(), Origin.DRAFT, draft),
                Arguments.of(ISSUE_TEXT, Optional.empty(), Optional.empty(), Origin.ISSUE, issueText),
                Arguments.of(RESUBMIT, Optional.empty(), Optional.of(SECTIONS), Origin.TICKET, SECTIONS),
                Arguments.of(RESUBMIT, Optional.of(draft), Optional.of(SECTIONS), Origin.DRAFT, draft));
    }

    @ParameterizedTest
    @MethodSource("openedForms")
    void opensWithTheDraftElseTheTicketOrIssueTextAndCallsNoAi_AC_002_1_AC_005_2_AC_012_2_AC_012_6(
            SolutionFormRequest request,
            Optional<SolutionSections> draft,
            Optional<SolutionSections> resubmittable,
            Origin origin,
            SolutionSections sections) {
        givenContext(member());
        given(drafts.find(USER.id(), PROJECT, ISSUE)).willReturn(draft);
        given(tickets.findResubmittable(ISSUE, USER.id())).willReturn(resubmittable);

        SolutionFormResponse form = service.openForm(CALLER, ISSUE, request);

        assertThat(form).isEqualTo(new SolutionFormResponse(true, origin, sections, null));
        verifyNoInteractions(ai);
    }

    @Test
    void offersTheSuggestedSolutionButNotOnAResubmission_AC_004_14_AC_004_21() {
        SourceSolution suggested = new SourceSolution(UUID.randomUUID(), "Reset VPN profile", null, false);
        givenContext(member());
        given(issueAssist.suggested(any(), eq(ISSUE), any())).willReturn(suggested);
        given(tickets.findResubmittable(ISSUE, USER.id())).willReturn(Optional.of(SECTIONS));

        assertThat(service.openForm(CALLER, ISSUE, ISSUE_TEXT).suggested()).isEqualTo(suggested);
        assertThat(service.openForm(CALLER, ISSUE, RESUBMIT).suggested()).isNull();
    }

    @Test
    void doesNotOpenByItselfForAnIssueSolvedByTSolve_AC_001_6() {
        SolutionFormRequest automatic = new SolutionFormRequest("VPN drops", "After sleep", false, true);
        givenContext(member());
        given(outcomes.of(ISSUE))
                .willReturn(
                        Optional.of(new IssueOutcomeView(IssueOutcome.SOLVED_AUTOMATICALLY, null, null, null, null)));

        assertThat(service.openForm(CALLER, ISSUE, automatic).mayOpen()).isFalse();
        assertThat(service.openForm(CALLER, ISSUE, ISSUE_TEXT).mayOpen()).isTrue();

        given(outcomes.of(ISSUE))
                .willReturn(Optional.of(new IssueOutcomeView(IssueOutcome.HANDED_TO_PERSON, null, null, null, null)));
        assertThat(service.openForm(CALLER, ISSUE, automatic).mayOpen()).isTrue();
    }

    static Stream<Arguments> closedForms() {
        return Stream.of(
                Arguments.of(nonMember(), Optional.empty(), Optional.empty(), ISSUE_TEXT),
                Arguments.of(member(), Optional.of(TicketStatus.PUBLISHED), Optional.empty(), ISSUE_TEXT),
                Arguments.of(member(), Optional.empty(), Optional.empty(), RESUBMIT),
                Arguments.of(nonMember(), Optional.empty(), Optional.of(SECTIONS), RESUBMIT));
    }

    @ParameterizedTest
    @MethodSource("closedForms")
    void doesNotOpenForANonMemberATicketedOrANotResubmittableIssue_AC_001_2_AC_001_5_AC_012_3(
            JiraIssueContext context,
            Optional<TicketStatus> status,
            Optional<SolutionSections> resubmittable,
            SolutionFormRequest request) {
        givenContext(context);
        given(tickets.findStatus(ISSUE)).willReturn(status);
        given(tickets.findResubmittable(ISSUE, USER.id())).willReturn(resubmittable);

        assertThat(service.openForm(CALLER, ISSUE, request).mayOpen()).isFalse();

        verifyNoInteractions(ai);
        verify(drafts, never()).find(any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void refusesToSubmitOrResubmitForANonMember_AC_001_2_AC_012_3(boolean resubmit) {
        givenContext(nonMember());

        assertThatThrownBy(() -> service.submit(CALLER, ISSUE, new SubmitSolutionRequest("VPN", SECTIONS, resubmit)))
                .isInstanceOf(JiraIssueAccessDeniedException.class);
        verify(tickets, never()).submit(any());
        verify(tickets, never()).resubmit(any());
        verifyNoInteractions(securityLevels);
    }

    @ParameterizedTest
    @CsvSource(
            nullValues = "UNREADABLE",
            value = {
                // what Jira says about a security level, resubmission, expected scope
                "true, false, PROJECT",
                "false, false, DEPARTMENT",
                "UNREADABLE, false, PROJECT",
                "true, true, PROJECT",
                "false, true, DEPARTMENT",
                "UNREADABLE, true, PROJECT"
            })
    void submitsWithTheScopeFromTheIssuesSecurityLevel_AC_004_1_AC_004_16_AC_004_17_AC_012_4_AC_012_8_BUG_495(
            Boolean hasLevel, boolean resubmit, SolutionScope expected) {
        givenContext(member());
        given(securityLevels.hasSecurityLevel(ISSUE)).willReturn(Optional.ofNullable(hasLevel));
        SubmittedSolutionTicket stored = new SubmittedSolutionTicket(TICKET, ISSUE, TicketStatus.PENDING_REVIEW);
        given(tickets.submit(any())).willReturn(stored);
        given(tickets.resubmit(any())).willReturn(stored);
        SolutionFormSubmission submission = new SolutionFormSubmission(
                PROJECT, ISSUE, "VPN drops", USER.id(), "Ngo Bao", USER.email(), SECTIONS, expected);

        // Jira cannot block Finish: it is submitted in every case (AC-004.1, AC-012.4).
        SubmittedTicketResponse submitted =
                service.submit(CALLER, ISSUE, new SubmitSolutionRequest("VPN drops", SECTIONS, resubmit));

        assertThat(submitted).isEqualTo(new SubmittedTicketResponse(TICKET, ISSUE, TicketStatus.PENDING_REVIEW));
        var order = inOrder(securityLevels, tickets);
        order.verify(securityLevels).hasSecurityLevel(ISSUE);
        if (resubmit) {
            order.verify(tickets).resubmit(submission);
        } else {
            order.verify(tickets).submit(submission);
        }
        verifyNoMoreInteractions(tickets);
    }

    // A transaction here would hold a database connection while Jira answers.
    @Test
    void readsJiraOutsideAnyTransaction_AC_004_18() throws NoSuchMethodException {
        assertThat(AnnotatedElementUtils.hasAnnotation(JiraAppSolutionServiceImpl.class, Transactional.class))
                .isFalse();
        assertThat(AnnotatedElementUtils.hasAnnotation(
                        JiraAppSolutionServiceImpl.class.getMethod(
                                "submit", JiraAppPrincipal.class, String.class, SubmitSolutionRequest.class),
                        Transactional.class))
                .isFalse();
    }

    @Test
    void savesTheDraftOfTheLinkedMember_AC_005_1() {
        givenContext(member());

        service.saveDraft(CALLER, ISSUE, SECTIONS);

        verify(drafts).save(USER.id(), PROJECT, ISSUE, SECTIONS);
    }

    @Test
    void refusesToSaveADraftForAnUnlinkedAccount_AC_008_1() {
        givenContext(new JiraIssueContext(Optional.empty(), Optional.of(PROJECT), false));

        assertThatThrownBy(() -> service.saveDraft(CALLER, ISSUE, SECTIONS))
                .isInstanceOf(JiraAskerNotLinkedException.class);
    }

    @Test
    void AC_010_5_linkedReporterStillSeesTheDraftAndForm() {
        givenContext(member());
        given(drafts.find(USER.id(), PROJECT, ISSUE)).willReturn(Optional.of(SECTIONS));
        given(answers.canAnswerFromPanel(ISSUE, CALLER.accountId())).willReturn(true);
        IssuePanelResponse panel = service.panel(CALLER, ISSUE);
        assertThat(panel.suggestionQuestion().code()).isEqualTo("MSG81");
        assertThat(panel.hasDraft()).isTrue();
        assertThat(panel.mayOpenForm()).isTrue();
    }

    static Stream<Arguments> panels() {
        Optional<TicketStatus> returned = Optional.of(TicketStatus.CHANGES_REQUESTED);
        Optional<SolutionSections> sections = Optional.of(SECTIONS);
        return Stream.of(
                Arguments.of(
                        new JiraIssueContext(Optional.empty(), Optional.of(PROJECT), false),
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        IssuePanelResponse.notLinked()),
                Arguments.of(
                        member(),
                        Optional.empty(),
                        sections,
                        Optional.empty(),
                        new IssuePanelResponse(true, null, true, true)),
                Arguments.of(
                        member(),
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        new IssuePanelResponse(true, null, false, true)),
                Arguments.of(
                        member(),
                        Optional.of(TicketStatus.PENDING_REVIEW),
                        Optional.empty(),
                        Optional.empty(),
                        new IssuePanelResponse(true, TicketStatus.PENDING_REVIEW, false, false)),
                Arguments.of(
                        member(),
                        returned,
                        Optional.empty(),
                        sections,
                        new IssuePanelResponse(true, TicketStatus.CHANGES_REQUESTED, false, false, true)),
                Arguments.of(
                        member(),
                        returned,
                        Optional.empty(),
                        Optional.empty(),
                        new IssuePanelResponse(true, TicketStatus.CHANGES_REQUESTED, false, false)),
                Arguments.of(
                        nonMember(),
                        returned,
                        Optional.empty(),
                        sections,
                        new IssuePanelResponse(true, TicketStatus.CHANGES_REQUESTED, false, false)));
    }

    @ParameterizedTest
    @MethodSource("panels")
    void showsThePanelForTheAccountTicketAndDraft_AC_001_4_AC_008_1_AC_008_2_AC_008_3_AC_012_1_AC_012_3(
            JiraIssueContext context,
            Optional<TicketStatus> status,
            Optional<SolutionSections> draft,
            Optional<SolutionSections> resubmittable,
            IssuePanelResponse expected) {
        givenContext(context);
        given(tickets.findStatus(ISSUE)).willReturn(status);
        given(drafts.find(USER.id(), PROJECT, ISSUE)).willReturn(draft);
        given(tickets.findResubmittable(ISSUE, USER.id())).willReturn(resubmittable);

        assertThat(service.panel(CALLER, ISSUE)).isEqualTo(expected);
    }

    @Test
    void showsTheScopeOfAPublishedTicketAndTheIssueAssistPartToAMember_AC_008_10_AC_015_1() {
        givenContext(member());
        IssueAssistPart part = new IssueAssistPart(false, null, null, true, false, null);
        given(tickets.findStatus(ISSUE)).willReturn(Optional.of(TicketStatus.PUBLISHED));
        given(tickets.findPublishedScope(ISSUE)).willReturn(Optional.of(SolutionScope.PROJECT));
        given(issueAssist.read(USER, ISSUE, CALLER.cloudId())).willReturn(part);

        assertThat(service.panel(CALLER, ISSUE))
                .isEqualTo(new IssuePanelResponse(
                        true, TicketStatus.PUBLISHED, false, false, false, SolutionScope.PROJECT, part, null));
    }

    @Test
    void decidesADuplicateAsTheLinkedMemberOnly_AC_015_22_AC_015_24() {
        givenContext(member());
        service.decideDuplicate(CALLER, ISSUE, "CONFIRM");
        verify(issueAssist).decideDuplicate(USER, ISSUE, "CONFIRM");

        givenContext(new JiraIssueContext(Optional.of(USER), Optional.of(PROJECT), false));
        assertThatThrownBy(() -> service.decideDuplicate(CALLER, ISSUE, "DISMISS"))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        verify(issueAssist, org.mockito.Mockito.never()).decideDuplicate(USER, ISSUE, "DISMISS");
    }

    @Test
    void refusesADuplicateDecisionOnAnIssueOfNoProject_AC_015_14() {
        givenContext(new JiraIssueContext(Optional.of(USER), Optional.empty(), false));

        assertThatThrownBy(() -> service.decideDuplicate(CALLER, ISSUE, "CONFIRM"))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        verifyNoInteractions(issueAssist);
    }

    @Test
    void rewritesForALinkedUser_AC_007_1() {
        given(access.asUser(eq(CALLER), any())).willAnswer(call -> {
            Function<TSolveUser, Object> work = call.getArgument(1);
            return work.apply(USER);
        });

        assertThat(service.startRewrite(CALLER, SECTIONS).jobId()).isNotNull();
        verify(ai).startRewrite(eq(SECTIONS), any());
    }

    private static JiraIssueContext member() {
        return new JiraIssueContext(Optional.of(USER), Optional.of(PROJECT), true);
    }

    private static JiraIssueContext nonMember() {
        return new JiraIssueContext(Optional.of(USER), Optional.of(PROJECT), false);
    }

    private void givenContext(JiraIssueContext context) {
        given(access.inIssue(eq(CALLER), eq(ISSUE), any())).willAnswer(call -> {
            Function<JiraIssueContext, Object> work = call.getArgument(2);
            return work.apply(context);
        });
    }
}

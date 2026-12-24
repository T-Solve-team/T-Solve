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

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import vn.tsolve.tracker.service.IssueAnswerService;

class JiraAppSolutionServiceImplTest {

    private static final String ISSUE = "ITSUP-12";
    private static final UUID PROJECT = UUID.fromString("00000000-0000-0000-0000-000000000126");
    private static final UUID TICKET = UUID.fromString("00000000-0000-0000-0000-0000000000aa");
    private static final TSolveUser USER =
            new TSolveUser(UUID.fromString("00000000-0000-0000-0000-000000000001"), "b@x.test", "Ngo Bao", Set.of());
    private static final JiraAppPrincipal CALLER = new JiraAppPrincipal("cloud-1", "jira-1", null);
    private static final SolutionSections SECTIONS = new SolutionSections("Drops", "Old", "Update", "", "Laptops");
    private static final SolutionFormRequest ISSUE_TEXT = new SolutionFormRequest("VPN drops", "After sleep");
    private static final SolutionFormRequest RESUBMIT = new SolutionFormRequest("VPN drops", "After sleep", true);

    private final JiraIssueAccess access = mock(JiraIssueAccess.class);
    private final SolutionFormTicketService tickets = mock(SolutionFormTicketService.class);
    private final SolutionDraftService drafts = mock(SolutionDraftService.class);
    private final SolutionFormAi ai = mock(SolutionFormAi.class);
    private final IssueAssistPanelReader issueAssist = mock(IssueAssistPanelReader.class);
    private final IssueSecurityLevels securityLevels = mock(IssueSecurityLevels.class);
    private final IssueAnswerService answers = mock(IssueAnswerService.class);
    private final JiraAppSolutionServiceImpl service = new JiraAppSolutionServiceImpl(
            access, tickets, drafts, ai, mock(RedisAskJobStore.class), issueAssist, securityLevels, answers);

    @Test
    void opensWithTheUsersDraftFirst_AC_005_2() {
        givenContext(member());
        given(drafts.find(USER.id(), PROJECT, ISSUE)).willReturn(Optional.of(SECTIONS));

        SolutionFormResponse form = service.openForm(CALLER, ISSUE, ISSUE_TEXT);

        assertThat(form).isEqualTo(new SolutionFormResponse(true, Origin.DRAFT, SECTIONS, null));
        verifyNoInteractions(ai);
    }

    @Test
    void opensWithTheIssueTextWithoutADraftAndCallsNoAi_AC_002_1() {
        givenContext(member());
        given(drafts.find(USER.id(), PROJECT, ISSUE)).willReturn(Optional.empty());

        SolutionFormResponse form = service.openForm(CALLER, ISSUE, ISSUE_TEXT);

        assertThat(form)
                .isEqualTo(new SolutionFormResponse(
                        true, Origin.ISSUE, new SolutionSections("VPN drops\n\nAfter sleep", "", "", "", ""), null));
        verifyNoInteractions(ai);
    }

    @Test
    void doesNotOpenForANonMemberOrAnIssueWithATicket_AC_001_2_AC_001_5() {
        givenContext(new JiraIssueContext(Optional.of(USER), Optional.of(PROJECT), false));
        assertThat(service.openForm(CALLER, ISSUE, ISSUE_TEXT).mayOpen()).isFalse();

        givenContext(member());
        given(tickets.findStatus(ISSUE)).willReturn(Optional.of(TicketStatus.PUBLISHED));
        assertThat(service.openForm(CALLER, ISSUE, ISSUE_TEXT).mayOpen()).isFalse();
        verifyNoInteractions(ai);
    }

    @Test
    void submitsAsTheLinkedMemberOfTheProject_AC_004_1() {
        givenContext(member());
        given(securityLevels.hasSecurityLevel(ISSUE)).willReturn(Optional.of(false));
        given(tickets.submit(any()))
                .willReturn(new SubmittedSolutionTicket(TICKET, ISSUE, TicketStatus.PENDING_REVIEW));

        SubmittedTicketResponse submitted =
                service.submit(CALLER, ISSUE, new SubmitSolutionRequest("VPN drops", SECTIONS));

        assertThat(submitted).isEqualTo(new SubmittedTicketResponse(TICKET, ISSUE, TicketStatus.PENDING_REVIEW));
        verify(tickets)
                .submit(new SolutionFormSubmission(
                        PROJECT, ISSUE, "VPN drops", USER.id(), "Ngo Bao", SECTIONS, SolutionScope.DEPARTMENT));
    }

    @Test
    void refusesToSubmitForANonMember_AC_001_2() {
        givenContext(new JiraIssueContext(Optional.of(USER), Optional.of(PROJECT), false));

        assertThatThrownBy(() -> service.submit(CALLER, ISSUE, new SubmitSolutionRequest("VPN", SECTIONS)))
                .isInstanceOf(JiraIssueAccessDeniedException.class);
        verify(tickets, never()).submit(any());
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
    void takesTheScopeFromTheIssuesSecurityLevel_AC_004_16_AC_004_17_AC_012_8_BUG_495(
            Boolean hasLevel, boolean resubmit, SolutionScope expected) {
        givenContext(member());
        given(securityLevels.hasSecurityLevel(ISSUE)).willReturn(Optional.ofNullable(hasLevel));
        SubmittedSolutionTicket stored = new SubmittedSolutionTicket(TICKET, ISSUE, TicketStatus.PENDING_REVIEW);
        given(tickets.submit(any())).willReturn(stored);
        given(tickets.resubmit(any())).willReturn(stored);
        SolutionFormSubmission submission =
                new SolutionFormSubmission(PROJECT, ISSUE, "VPN drops", USER.id(), "Ngo Bao", SECTIONS, expected);

        // Jira cannot block Finish: it is submitted in every case.
        service.submit(CALLER, ISSUE, new SubmitSolutionRequest("VPN drops", SECTIONS, resubmit));

        var order = inOrder(securityLevels, tickets);
        order.verify(securityLevels).hasSecurityLevel(ISSUE);
        if (resubmit) {
            order.verify(tickets).resubmit(submission);
        } else {
            order.verify(tickets).submit(submission);
        }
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

    @Test
    void showsOnlyMsg62ForAnUnlinkedAccount_AC_008_1() {
        givenContext(new JiraIssueContext(Optional.empty(), Optional.of(PROJECT), false));

        assertThat(service.panel(CALLER, ISSUE)).isEqualTo(IssuePanelResponse.notLinked());
    }

    @Test
    void showsTheDraftAndTheFormButtonWhileNoTicketExists_AC_001_4_AC_008_3() {
        givenContext(member());
        given(drafts.find(USER.id(), PROJECT, ISSUE)).willReturn(Optional.of(SECTIONS));

        assertThat(service.panel(CALLER, ISSUE)).isEqualTo(new IssuePanelResponse(true, null, true, true));
    }

    @Test
    void showsTheTicketStatusAndNoFormButtonOnceSubmitted_AC_008_2() {
        givenContext(member());
        given(tickets.findStatus(ISSUE)).willReturn(Optional.of(TicketStatus.PENDING_REVIEW));

        assertThat(service.panel(CALLER, ISSUE))
                .isEqualTo(new IssuePanelResponse(true, TicketStatus.PENDING_REVIEW, false, false));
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
    void rewritesForALinkedUser_AC_007_1() {
        given(access.asUser(eq(CALLER), any())).willAnswer(call -> {
            Function<TSolveUser, Object> work = call.getArgument(1);
            return work.apply(USER);
        });

        assertThat(service.startRewrite(CALLER, SECTIONS).jobId()).isNotNull();
        verify(ai).startRewrite(eq(SECTIONS), any());
    }

    @Test
    void opensTheResubmissionFormWithTheTicketsSolution_AC_012_2() {
        givenContext(member());
        given(drafts.find(USER.id(), PROJECT, ISSUE)).willReturn(Optional.empty());
        given(tickets.findResubmittable(ISSUE, USER.id())).willReturn(Optional.of(SECTIONS));

        SolutionFormResponse form = service.openForm(CALLER, ISSUE, RESUBMIT);

        assertThat(form).isEqualTo(new SolutionFormResponse(true, Origin.TICKET, SECTIONS, null));
        verifyNoInteractions(ai);
    }

    @Test
    void opensTheResubmissionFormWithTheDraftFirst_AC_012_2_AC_012_6() {
        givenContext(member());
        SolutionSections draft = new SolutionSections("Drops", "Old", "Update 5.3", "", "Laptops");
        given(tickets.findResubmittable(ISSUE, USER.id())).willReturn(Optional.of(SECTIONS));
        given(drafts.find(USER.id(), PROJECT, ISSUE)).willReturn(Optional.of(draft));

        assertThat(service.openForm(CALLER, ISSUE, RESUBMIT))
                .isEqualTo(new SolutionFormResponse(true, Origin.DRAFT, draft, null));
    }

    @Test
    void doesNotOpenTheResubmissionFormWhenTheTicketIsNotResubmittableOrForANonMember_AC_012_3() {
        givenContext(member());
        given(tickets.findResubmittable(ISSUE, USER.id())).willReturn(Optional.empty());
        assertThat(service.openForm(CALLER, ISSUE, RESUBMIT).mayOpen()).isFalse();

        givenContext(new JiraIssueContext(Optional.of(USER), Optional.of(PROJECT), false));
        assertThat(service.openForm(CALLER, ISSUE, RESUBMIT).mayOpen()).isFalse();
        verify(drafts, never()).find(any(), any(), any());
    }

    @Test
    void resubmitsAsTheLinkedMemberOfTheProject_AC_012_4() {
        givenContext(member());
        given(securityLevels.hasSecurityLevel(ISSUE)).willReturn(Optional.of(false));
        given(tickets.resubmit(any()))
                .willReturn(new SubmittedSolutionTicket(TICKET, ISSUE, TicketStatus.PENDING_REVIEW));

        SubmittedTicketResponse submitted =
                service.submit(CALLER, ISSUE, new SubmitSolutionRequest("VPN drops", SECTIONS, true));

        assertThat(submitted).isEqualTo(new SubmittedTicketResponse(TICKET, ISSUE, TicketStatus.PENDING_REVIEW));
        verify(tickets)
                .resubmit(new SolutionFormSubmission(
                        PROJECT, ISSUE, "VPN drops", USER.id(), "Ngo Bao", SECTIONS, SolutionScope.DEPARTMENT));
        verify(tickets, never()).submit(any());
    }

    @Test
    void refusesToResubmitForANonMember_AC_012_3() {
        givenContext(new JiraIssueContext(Optional.of(USER), Optional.of(PROJECT), false));

        assertThatThrownBy(() -> service.submit(CALLER, ISSUE, new SubmitSolutionRequest("VPN", SECTIONS, true)))
                .isInstanceOf(JiraIssueAccessDeniedException.class);
        verify(tickets, never()).resubmit(any());
    }

    @Test
    void showsEditAndResubmitForTheWritersTicketInChangesRequested_AC_012_1() {
        givenContext(member());
        given(tickets.findStatus(ISSUE)).willReturn(Optional.of(TicketStatus.CHANGES_REQUESTED));
        given(tickets.findResubmittable(ISSUE, USER.id())).willReturn(Optional.of(SECTIONS));

        assertThat(service.panel(CALLER, ISSUE))
                .isEqualTo(new IssuePanelResponse(true, TicketStatus.CHANGES_REQUESTED, false, false, true));
    }

    @Test
    void showsNoResubmitButtonForAnotherWritersTicketOrANonMember_AC_012_3() {
        givenContext(member());
        given(tickets.findStatus(ISSUE)).willReturn(Optional.of(TicketStatus.CHANGES_REQUESTED));
        given(tickets.findResubmittable(ISSUE, USER.id())).willReturn(Optional.empty());
        assertThat(service.panel(CALLER, ISSUE).mayResubmit()).isFalse();

        givenContext(new JiraIssueContext(Optional.of(USER), Optional.of(PROJECT), false));
        given(tickets.findResubmittable(ISSUE, USER.id())).willReturn(Optional.of(SECTIONS));
        assertThat(service.panel(CALLER, ISSUE).mayResubmit()).isFalse();
    }

    private static JiraIssueContext member() {
        return new JiraIssueContext(Optional.of(USER), Optional.of(PROJECT), true);
    }

    private void givenContext(JiraIssueContext context) {
        given(access.inIssue(eq(CALLER), eq(ISSUE), any())).willAnswer(call -> {
            Function<JiraIssueContext, Object> work = call.getArgument(2);
            return work.apply(context);
        });
    }
}

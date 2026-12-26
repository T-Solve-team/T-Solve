package vn.tsolve.jiraapp.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import vn.tsolve.ai.dto.SensitiveKind;
import vn.tsolve.ai.dto.SolutionSection;
import vn.tsolve.ai.exception.AiRewriteUnavailableException;
import vn.tsolve.chatbot.answer.dto.AskLogEntry;
import vn.tsolve.common.security.JiraAppAuthentication;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.common.security.JiraAppSecurityConfig;
import vn.tsolve.common.security.Roles;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.jiraapp.dto.IssuePanelResponse;
import vn.tsolve.jiraapp.dto.JiraAppJobStatus;
import vn.tsolve.jiraapp.dto.SensitiveText;
import vn.tsolve.jiraapp.dto.SolutionCheckJob;
import vn.tsolve.jiraapp.dto.SolutionCheckJobResult;
import vn.tsolve.jiraapp.dto.SolutionCheckRequest;
import vn.tsolve.jiraapp.dto.SolutionFormRequest;
import vn.tsolve.jiraapp.dto.SolutionFormResponse;
import vn.tsolve.jiraapp.dto.SolutionRewriteJob;
import vn.tsolve.jiraapp.dto.SolutionRewriteJobResult;
import vn.tsolve.jiraapp.dto.SubmitSolutionRequest;
import vn.tsolve.jiraapp.dto.SubmittedTicketResponse;
import vn.tsolve.jiraapp.exception.JiraIssueAccessDeniedException;
import vn.tsolve.jiraapp.exception.SolutionRewriteJobNotFoundException;
import vn.tsolve.jiraapp.service.JiraAppAskLogService;
import vn.tsolve.jiraapp.service.JiraAppSolutionService;
import vn.tsolve.jiraapp.service.SolutionCheckService;
import vn.tsolve.ticket.dto.SolutionSections;
import vn.tsolve.ticket.entity.TicketStatus;
import vn.tsolve.ticket.exception.SolutionSectionRequiredException;
import vn.tsolve.ticket.exception.TicketAlreadyExistsException;

@WebMvcTest({
    JiraAppSolutionController.class,
    JiraAppSolutionCheckController.class,
    JiraAppPanelController.class,
    JiraAppAskLogController.class
})
@Import({JiraAppSecurityConfig.class, SecurityConfig.class})
class JiraAppSolutionControllerTest {

    private static final JiraAppPrincipal CALLER = new JiraAppPrincipal("cloud-1", "jira-1", null);
    private static final UUID TICKET = UUID.fromString("70000000-0000-0000-0000-000000000126");
    private static final String SECTIONS =
            "{\"symptoms\":\"Drops\",\"rootCause\":\"Old\",\"resolutionSteps\":\"Update\",\"workaround\":\"\","
                    + "\"scopeOfApplicability\":\"Laptops\"}";

    @Autowired
    private MockMvc mvc;

    @MockBean
    private JiraAppSolutionService solutions;

    @MockBean
    private JiraAppAskLogService askLogs;

    @MockBean
    private SolutionCheckService checks;

    @MockBean
    private JwtDecoder fitJwtDecoder;

    @Test
    void opensTheSolutionFormWithTheIssueTextOfTheRequest_AC_002_1() throws Exception {
        var sections = new SolutionSections("Drops", "Old", "Update", "", "Laptops");
        when(solutions.openForm(eq(CALLER), eq("ITSUP-12"), any()))
                .thenReturn(new SolutionFormResponse(true, SolutionFormResponse.Origin.ISSUE, sections, null));

        mvc.perform(post("/api/v1/jira-app/issues/ITSUP-12/solution-form")
                        .with(authentication(fit()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"summary\":\"VPN drops\",\"description\":\"It drops\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mayOpen").value(true))
                .andExpect(jsonPath("$.origin").value("ISSUE"))
                .andExpect(jsonPath("$.sections.symptoms").value("Drops"));
        verify(solutions).openForm(CALLER, "ITSUP-12", new SolutionFormRequest("VPN drops", "It drops"));
    }

    @Test
    void linksTheConversationToTheIssuesAndAnswers204_AC_010_20() throws Exception {
        UUID conversation = UUID.fromString("80000000-0000-0000-0000-000000000001");

        mvc.perform(post("/api/v1/jira-app/questions/conversations/" + conversation + "/issues")
                        .with(authentication(fit()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"issueIds\":[\"12002\",\"12003\"]}"))
                .andExpect(status().isNoContent());
        verify(askLogs).linkIssues(CALLER, conversation, List.of("12002", "12003"));
    }

    @Test
    void returnsTheAskLogOfTheIssue_AC_015_16() throws Exception {
        when(askLogs.logOf(CALLER, "ITSUP-12"))
                .thenReturn(List.of(new AskLogEntry(
                        "How do I fix VPN?",
                        Instant.parse("2026-05-01T03:00:00Z"),
                        "ANSWERED",
                        "Restart it",
                        List.of())));

        mvc.perform(get("/api/v1/jira-app/issues/ITSUP-12/ask-log").with(authentication(fit())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].question").value("How do I fix VPN?"))
                .andExpect(jsonPath("$[0].outcome").value("ANSWERED"))
                .andExpect(jsonPath("$[0].answerText").value("Restart it"));
    }

    static Stream<Arguments> finishes() {
        SolutionSections sections = new SolutionSections("Drops", "Old", "Update", "", "Laptops");
        return Stream.of(
                Arguments.of("", new SubmitSolutionRequest("VPN drops", sections)),
                Arguments.of(",\"resubmit\":true", new SubmitSolutionRequest("VPN drops", sections, true)));
    }

    @ParameterizedTest
    @MethodSource("finishes")
    void createsTheTicketAndAnswers201PassingTheResubmitFlag_AC_004_1_AC_012_4(
            String flag, SubmitSolutionRequest expected) throws Exception {
        when(solutions.submit(eq(CALLER), eq("ITSUP-12"), any()))
                .thenReturn(new SubmittedTicketResponse(TICKET, "ITSUP-12", TicketStatus.PENDING_REVIEW));

        mvc.perform(finish("{\"summary\":\"VPN drops\",\"sections\":" + SECTIONS + flag + "}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ticketId").value("ITSUP-12"))
                .andExpect(jsonPath("$.status").value("PENDING_REVIEW"));
        verify(solutions).submit(CALLER, "ITSUP-12", expected);
    }

    static Stream<Arguments> refusedSubmissions() {
        return Stream.of(
                Arguments.of(new SolutionSectionRequiredException("Root cause", "rootCause"), 400, "MSG01"),
                Arguments.of(new TicketAlreadyExistsException("ITSUP-12"), 409, "MSG31"),
                Arguments.of(new JiraIssueAccessDeniedException(), 403, "MSG08"));
    }

    @ParameterizedTest
    @MethodSource("refusedSubmissions")
    void answersTheMessageCodeWhenFinishIsRefused_AC_001_2_AC_002_5_AC_004_3(
            RuntimeException refusal, int httpStatus, String code) throws Exception {
        when(solutions.submit(eq(CALLER), eq("ITSUP-12"), any())).thenThrow(refusal);

        mvc.perform(finish("{\"summary\":\"VPN drops\",\"sections\":" + SECTIONS + "}"))
                .andExpect(status().is(httpStatus))
                .andExpect(jsonPath("$.code").value(code));
    }

    @Test
    void refusesAMalformedIssueKey() throws Exception {
        mvc.perform(put("/api/v1/jira-app/issues/itsup-0/solution-draft")
                        .with(authentication(fit()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(SECTIONS))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(solutions);
    }

    static Stream<Arguments> unauthorisedCalls() {
        return Stream.of(
                Arguments.of(get("/api/v1/jira-app/issues/ITSUP-12/panel"), 401),
                Arguments.of(
                        get("/api/v1/jira-app/solution-rewrites/" + TICKET)
                                .with(user("resolver").roles(Roles.TICKET_RESOLVER)),
                        403));
    }

    @ParameterizedTest
    @MethodSource("unauthorisedCalls")
    void refusesACallWithoutFitOrTheJiraAppRole_AC_007_6(MockHttpServletRequestBuilder call, int httpStatus)
            throws Exception {
        mvc.perform(call).andExpect(status().is(httpStatus));
        verifyNoInteractions(solutions);
    }

    @Test
    void savesTheDraftAndAnswers204_AC_005_1() throws Exception {
        mvc.perform(put("/api/v1/jira-app/issues/ITSUP-12/solution-draft")
                        .with(authentication(fit()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(SECTIONS))
                .andExpect(status().isNoContent());
        verify(solutions).saveDraft(CALLER, "ITSUP-12", new SolutionSections("Drops", "Old", "Update", "", "Laptops"));
    }

    @Test
    void acceptsRewriteWithoutWaitingForAi_AC_007_5() throws Exception {
        when(solutions.startRewrite(eq(CALLER), any())).thenReturn(new SolutionRewriteJob(TICKET));
        mvc.perform(post("/api/v1/jira-app/solution-rewrites")
                        .with(authentication(fit()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(SECTIONS))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.jobId").value(TICKET.toString()));
    }

    @Test
    void startsTheChecksWithoutWaitingAndReadsTheirAnswer_AC_004_19_BUG_629() throws Exception {
        var sections = new SolutionSections("Drops", "Old", "Update", "", "Laptops");
        when(checks.start(CALLER, "ITSUP-12", new SolutionCheckRequest("VPN drops", sections)))
                .thenReturn(new SolutionCheckJob(TICKET));
        when(checks.result(CALLER, TICKET))
                .thenReturn(new SolutionCheckJobResult(
                        JiraAppJobStatus.DONE,
                        null,
                        List.of(new SensitiveText(SensitiveKind.EMAIL, null, SolutionSection.SYMPTOMS, "a***@x.test")),
                        true));

        mvc.perform(post("/api/v1/jira-app/issues/ITSUP-12/solution-checks")
                        .with(authentication(fit()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"summary\":\"VPN drops\",\"sections\":" + SECTIONS + "}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.jobId").value(TICKET.toString()));
        mvc.perform(get("/api/v1/jira-app/solution-checks/" + TICKET).with(authentication(fit())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.merge").doesNotExist())
                .andExpect(jsonPath("$.findings[0].kind").value("EMAIL"))
                .andExpect(jsonPath("$.aiChecked").value(true));
    }

    @Test
    void recordsAnExistingSolutionAndNeedsItsId_AC_004_14() throws Exception {
        String url = "/api/v1/jira-app/issues/ITSUP-12/solution-use";
        mvc.perform(post(url)
                        .with(authentication(fit()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"solutionId\":\"" + TICKET + "\"}"))
                .andExpect(status().isNoContent());
        verify(checks).useExisting(CALLER, "ITSUP-12", TICKET);

        mvc.perform(post(url)
                        .with(authentication(fit()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    static Stream<Arguments> unauthorisedCheckCalls() {
        String issue = "/api/v1/jira-app/issues/ITSUP-12";
        String check = "{\"summary\":\"VPN drops\",\"sections\":" + SECTIONS + "}";
        String use = "{\"solutionId\":\"" + TICKET + "\"}";
        List<Supplier<MockHttpServletRequestBuilder>> calls = List.of(
                () -> post(issue + "/solution-checks")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(check),
                () -> get("/api/v1/jira-app/solution-checks/" + TICKET),
                () -> post(issue + "/solution-use")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(use));
        return calls.stream()
                .flatMap(call -> Stream.of(
                        Arguments.of(call.get(), 401),
                        Arguments.of(call.get().with(user("resolver").roles(Roles.TICKET_RESOLVER)), 403)));
    }

    @ParameterizedTest
    @MethodSource("unauthorisedCheckCalls")
    void refusesACheckCallWithoutFitOrTheJiraAppRole_AC_004_14_AC_004_19(
            MockHttpServletRequestBuilder call, int httpStatus) throws Exception {
        mvc.perform(call).andExpect(status().is(httpStatus));
        verifyNoInteractions(checks);
    }

    static Stream<Arguments> rewriteFailures() {
        Function<JiraAppSolutionService, Object> start = service -> service.startRewrite(eq(CALLER), any());
        Function<JiraAppSolutionService, Object> poll = service -> service.rewriteResult(CALLER, TICKET);
        MockHttpServletRequestBuilder started = post("/api/v1/jira-app/solution-rewrites")
                .contentType(MediaType.APPLICATION_JSON)
                .content(SECTIONS);
        MockHttpServletRequestBuilder polled = get("/api/v1/jira-app/solution-rewrites/" + TICKET);
        return Stream.of(
                Arguments.of(start, new AiRewriteUnavailableException(), started, 503),
                Arguments.of(poll, new SolutionRewriteJobNotFoundException(), polled, 404),
                Arguments.of(poll, new AiRewriteUnavailableException(), polled, 503));
    }

    @ParameterizedTest
    @MethodSource("rewriteFailures")
    void answersMsg68ForAFailedUnknownOrUnreadableRewrite_AC_007_4_AC_007_6_AC_007_8(
            Function<JiraAppSolutionService, Object> call,
            RuntimeException failure,
            MockHttpServletRequestBuilder request,
            int httpStatus)
            throws Exception {
        when(call.apply(solutions)).thenThrow(failure);

        mvc.perform(request.with(authentication(fit())))
                .andExpect(status().is(httpStatus))
                .andExpect(jsonPath("$.code").value("MSG68"));
    }

    static Stream<Arguments> rewriteResults() {
        ResultMatcher noSections = jsonPath("$.sections").doesNotExist();
        return Stream.of(
                Arguments.of(
                        new SolutionRewriteJobResult(
                                JiraAppJobStatus.DONE,
                                new SolutionSections("Drops.", "Old.", "Update.", "", "Laptops.")),
                        jsonPath("$.sections.symptoms").value("Drops.")),
                Arguments.of(new SolutionRewriteJobResult(JiraAppJobStatus.PENDING, null), noSections),
                Arguments.of(new SolutionRewriteJobResult(JiraAppJobStatus.FAILED, null), noSections));
    }

    @ParameterizedTest
    @MethodSource("rewriteResults")
    void returnsTheSectionsOnlyForADoneRewrite_AC_007_5(SolutionRewriteJobResult result, ResultMatcher sections)
            throws Exception {
        when(solutions.rewriteResult(CALLER, TICKET)).thenReturn(result);

        mvc.perform(get("/api/v1/jira-app/solution-rewrites/" + TICKET).with(authentication(fit())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(result.status().name()))
                .andExpect(sections);
    }

    @Test
    void showsThePanelState_AC_008_2() throws Exception {
        when(solutions.panel(CALLER, "ITSUP-12"))
                .thenReturn(new IssuePanelResponse(true, TicketStatus.PENDING_REVIEW, false, false));

        mvc.perform(get("/api/v1/jira-app/issues/ITSUP-12/panel").with(authentication(fit())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.linked").value(true))
                .andExpect(jsonPath("$.ticketStatus").value("PENDING_REVIEW"))
                .andExpect(jsonPath("$.canSearch").doesNotExist());
    }

    private static MockHttpServletRequestBuilder finish(String body) {
        return post("/api/v1/jira-app/issues/ITSUP-12/solution")
                .with(authentication(fit()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private static JiraAppAuthentication fit() {
        return new JiraAppAuthentication(CALLER, List.of(new SimpleGrantedAuthority("ROLE_" + Roles.JIRA_APP)));
    }

    @Test
    void decidesADuplicateAndRefusesAnyOtherDecision_AC_015_22_AC_015_23() throws Exception {
        String url = "/api/v1/jira-app/issues/ITSUP-12/duplicate";
        for (String decision : java.util.List.of("CONFIRM", "DISMISS")) {
            mvc.perform(post(url)
                            .with(authentication(fit()))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"decision\":\"" + decision + "\"}"))
                    .andExpect(status().isNoContent());
            org.mockito.Mockito.verify(solutions).decideDuplicate(CALLER, "ITSUP-12", decision);
        }
        for (String body : java.util.List.of("{}", "{\"decision\":\"LINK\"}")) {
            mvc.perform(post(url)
                            .with(authentication(fit()))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"CONFIRM\"}"))
                .andExpect(status().isUnauthorized());
        org.mockito.Mockito.verifyNoMoreInteractions(solutions);
    }
}

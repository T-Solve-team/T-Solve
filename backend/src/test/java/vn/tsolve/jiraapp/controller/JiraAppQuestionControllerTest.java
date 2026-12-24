package vn.tsolve.jiraapp.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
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
import vn.tsolve.ai.exception.AiUnavailableException;
import vn.tsolve.chatbot.answer.dto.ChatbotAnswerResponse;
import vn.tsolve.chatbot.answer.dto.ChatbotAnswerResponse.Outcome;
import vn.tsolve.chatbot.answer.dto.ChatbotTurnRequest;
import vn.tsolve.chatbot.rating.entity.ChatbotRating;
import vn.tsolve.chatbot.rating.exception.ChatbotAnswerNotFoundException;
import vn.tsolve.common.security.JiraAppAuthentication;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.common.security.JiraAppSecurityConfig;
import vn.tsolve.common.security.Roles;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.jiraapp.dto.JiraAppJobStatus;
import vn.tsolve.jiraapp.dto.JiraAppQuestionJob;
import vn.tsolve.jiraapp.dto.JiraAppQuestionJobResult;
import vn.tsolve.jiraapp.dto.JiraAppQuestionRequest;
import vn.tsolve.jiraapp.dto.JiraAppRatingRequest;
import vn.tsolve.jiraapp.dto.JiraAskerEligibility;
import vn.tsolve.jiraapp.dto.JiraAskerEligibility.Status;
import vn.tsolve.jiraapp.exception.JiraAppQuestionJobNotFoundException;
import vn.tsolve.jiraapp.exception.JiraIssueAccessDeniedException;
import vn.tsolve.jiraapp.exception.JiraSiteNotConnectedException;
import vn.tsolve.jiraapp.service.JiraAppQuestionService;

@WebMvcTest(JiraAppQuestionController.class)
@Import({JiraAppSecurityConfig.class, SecurityConfig.class})
class JiraAppQuestionControllerTest {

    private static final String QUESTIONS = "/api/v1/jira-app/questions";
    private static final String ELIGIBILITY = "/api/v1/jira-app/questions/eligibility";
    private static final JiraAppPrincipal CALLER =
            new JiraAppPrincipal("cloud-1", "jira-1", "https://api.atlassian.com/ex/jira/cloud-1", "DP");
    private static final ChatbotAnswerResponse ANSWER = new ChatbotAnswerResponse(
            UUID.fromString("70000000-0000-0000-0000-000000000001"),
            Outcome.ANSWERED,
            "Restart the VPN [1]",
            List.of());

    private static final UUID JOB_ID = UUID.randomUUID();

    @Autowired
    private MockMvc mvc;

    @MockBean
    private JiraAppQuestionService questions;

    @MockBean
    private JwtDecoder fitJwtDecoder;

    @Test
    void acceptsWithoutWaitingForTheChatbot_AC_010_4_BUG_343() throws Exception {
        when(questions.start(eq(CALLER), any())).thenReturn(new JiraAppQuestionJob(JOB_ID));

        mvc.perform(ask("{\"question\":\"VPN fails\",\"history\":[{\"question\":\"q\",\"answer\":\"a\"}]}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.jobId").value(JOB_ID.toString()))
                .andExpect(jsonPath("$.answer").doesNotExist());
        verify(questions)
                .start(
                        CALLER,
                        new JiraAppQuestionRequest(
                                "VPN fails", List.of(new ChatbotTurnRequest("q", "a")), UUID.fromString(CONVERSATION)));
    }

    static Stream<ChatbotAnswerResponse> completedAnswers() {
        return Stream.of(ANSWER, new ChatbotAnswerResponse(ANSWER.answerId(), Outcome.NO_SOURCE, "", List.of()));
    }

    @ParameterizedTest
    @MethodSource("completedAnswers")
    void readsTheCompletedAnswerWithOrWithoutASource_AC_010_4_AC_010_7(ChatbotAnswerResponse answer) throws Exception {
        when(questions.result(CALLER, JOB_ID)).thenReturn(new JiraAppQuestionJobResult(JiraAppJobStatus.DONE, answer));
        mvc.perform(get(QUESTIONS + "/" + JOB_ID).with(authentication(fit())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.answer.answerId").value(answer.answerId().toString()))
                .andExpect(jsonPath("$.answer.outcome").value(answer.outcome().name()))
                .andExpect(jsonPath("$.answer.text").value(answer.text()))
                .andExpect(jsonPath("$.answer.citations").isArray());
        verify(questions).result(CALLER, JOB_ID);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PENDING", "FAILED"})
    void readsStatusWithoutAnAnswer_AC_010_4(String state) throws Exception {
        when(questions.result(CALLER, JOB_ID))
                .thenReturn(new JiraAppQuestionJobResult(JiraAppJobStatus.valueOf(state), null));
        mvc.perform(get(QUESTIONS + "/" + JOB_ID).with(authentication(fit())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(state))
                .andExpect(jsonPath("$.answer").doesNotExist());
    }

    @Test
    void answers404Msg06ForAnUnknownOrOtherOwnersJob_AC_010_16() throws Exception {
        when(questions.result(CALLER, JOB_ID)).thenThrow(new JiraAppQuestionJobNotFoundException());
        mvc.perform(get(QUESTIONS + "/" + JOB_ID).with(authentication(fit())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG06"));
    }

    static Stream<MockHttpServletRequestBuilder> callsWithoutFit() {
        return Stream.of(
                get(QUESTIONS + "/" + JOB_ID),
                post(QUESTIONS)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"VPN fails\",\"history\":[]}"),
                get(ELIGIBILITY));
    }

    @ParameterizedTest
    @MethodSource("callsWithoutFit")
    void refusesACallWithoutFit_AC_010_16(MockHttpServletRequestBuilder call) throws Exception {
        mvc.perform(call).andExpect(status().isUnauthorized());
        verifyNoInteractions(questions);
    }

    static Stream<Arguments> badQuestions() {
        String turns = String.join(",", Collections.nCopies(11, "{\"question\":\"q\",\"answer\":\"a\"}"));
        return Stream.of(
                Arguments.of("{\"history\":[]}", "MSG01", "question"),
                Arguments.of("{\"question\":null,\"history\":[]}", "MSG01", "question"),
                Arguments.of("{\"question\":\" \\n \",\"history\":[]}", "MSG01", "question"),
                Arguments.of("{\"question\":\"" + "a".repeat(1001) + "\",\"history\":[]}", "MSG02", "question"),
                Arguments.of("{\"question\":\"VPN fails\",\"history\":[" + turns + "]}", "MSG02", "history"));
    }

    @ParameterizedTest
    @MethodSource("badQuestions")
    void rejectsABlankOrTooLongQuestionAndTooMuchHistory_AC_010_3_AC_010_5(String body, String code, String field)
            throws Exception {
        mvc.perform(ask(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.fieldErrors[0].field").value(field));
        verifyNoInteractions(questions);
    }

    @Test
    void acceptsAQuestionOfExactly1000Characters_AC_010_5() throws Exception {
        when(questions.start(eq(CALLER), any())).thenReturn(new JiraAppQuestionJob(JOB_ID));

        mvc.perform(ask("{\"question\":\"" + "a".repeat(1000) + "\",\"history\":[]}"))
                .andExpect(status().isAccepted());
    }

    static Stream<Arguments> refusedQuestions() {
        ResultMatcher noParam = jsonPath("$.params.tracker_name").doesNotExist();
        return Stream.of(
                Arguments.of(
                        new JiraSiteNotConnectedException(),
                        403,
                        "MSG124",
                        jsonPath("$.params.tracker_name").value("Jira")),
                Arguments.of(new JiraIssueAccessDeniedException(), 403, "MSG08", noParam),
                Arguments.of(new AiUnavailableException(), 503, "MSG06", noParam));
    }

    @ParameterizedTest
    @MethodSource("refusedQuestions")
    void answersTheMessageCodeWhenAQuestionIsRefused_AC_010_11_AC_010_18(
            RuntimeException refusal, int httpStatus, String code, ResultMatcher params) throws Exception {
        when(questions.start(eq(CALLER), any())).thenThrow(refusal);

        mvc.perform(ask("{\"question\":\"VPN fails\",\"history\":[]}"))
                .andExpect(status().is(httpStatus))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(params);
    }

    @Test
    void ratesTheAnswerAnd204_AC_010_15() throws Exception {
        UUID answerId = UUID.randomUUID();

        mvc.perform(put(QUESTIONS + "/" + answerId + "/rating")
                        .with(authentication(fit()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rating\":\"HELPFUL\"}"))
                .andExpect(status().isNoContent());
        verify(questions).rate(CALLER, answerId, new JiraAppRatingRequest(ChatbotRating.HELPFUL));
    }

    @Test
    void rejectsARatingWithoutAValueAndAnswersMsg04ForAnotherProjectsAnswer_AC_010_15() throws Exception {
        UUID answerId = UUID.randomUUID();
        mvc.perform(put(QUESTIONS + "/" + answerId + "/rating")
                        .with(authentication(fit()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(questions);

        doThrow(new ChatbotAnswerNotFoundException()).when(questions).rate(eq(CALLER), eq(answerId), any());
        mvc.perform(put(QUESTIONS + "/" + answerId + "/rating")
                        .with(authentication(fit()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rating\":\"NOT_HELPFUL\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG04"));
    }

    @Test
    void reportsWhetherTheProjectIsConnected_AC_010_14() throws Exception {
        when(questions.eligibility(CALLER)).thenReturn(new JiraAskerEligibility(Status.PROJECT_NOT_CONNECTED));

        mvc.perform(get(ELIGIBILITY).with(authentication(fit())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PROJECT_NOT_CONNECTED"));
    }

    // Every question carries the page's conversation id (AC-010.3); the tests vary the other fields.
    private static MockHttpServletRequestBuilder ask(String body) {
        return post(QUESTIONS)
                .with(authentication(fit()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body.replaceFirst("\\{", "{\"conversationId\":\"" + CONVERSATION + "\","));
    }

    private static final String CONVERSATION = "00000000-0000-0000-0000-0000000000c1";

    private static JiraAppAuthentication fit() {
        return new JiraAppAuthentication(CALLER, List.of(new SimpleGrantedAuthority("ROLE_" + Roles.JIRA_APP)));
    }
}

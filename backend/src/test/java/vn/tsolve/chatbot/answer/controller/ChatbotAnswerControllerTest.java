package vn.tsolve.chatbot.answer.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import vn.tsolve.ai.exception.AiUnavailableException;
import vn.tsolve.chatbot.answer.dto.ChatbotAnswerResponse;
import vn.tsolve.chatbot.answer.dto.ChatbotAnswerResponse.Outcome;
import vn.tsolve.chatbot.answer.dto.ChatbotAskRequest;
import vn.tsolve.chatbot.answer.dto.CitedSolution;
import vn.tsolve.chatbot.answer.dto.TicketSolutionCitation;
import vn.tsolve.chatbot.answer.dto.WikiDocumentCitation;
import vn.tsolve.chatbot.answer.service.ChatbotAnswerService;
import vn.tsolve.chatbot.conversation.exception.ChatbotConversationNotFoundException;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.security.WithTSolveUser;

@WebMvcTest(
        useDefaultFilters = false,
        includeFilters =
                @ComponentScan.Filter(type = FilterType.REGEX, pattern = "vn.tsolve.chatbot.answer.controller.*"))
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class ChatbotAnswerControllerTest {
    private static final String PATH = "/api/v1/chatbot/answers";
    private static final UUID ANSWER_ID = UUID.fromString("70000000-0000-0000-0000-000000000001");
    private static final UUID DOCUMENT_ID = UUID.fromString("80000000-0000-0000-0000-000000000001");
    private static final UUID SESSION_ID = UUID.fromString("90000000-0000-0000-0000-000000000001");

    @Autowired
    private MockMvc mvc;

    @MockBean
    private ChatbotAnswerService answers;

    static Stream<Arguments> invalidQuestions() {
        return Stream.of(
                Arguments.of("{}", "MSG01"),
                Arguments.of("{\"question\":null}", "MSG01"),
                Arguments.of("{\"question\":\"  \"}", "MSG01"),
                Arguments.of("{\"question\":\"" + "x".repeat(1001) + "\"}", "MSG02"));
    }

    @ParameterizedTest
    @MethodSource("invalidQuestions")
    @WithTSolveUser
    void rejectsInvalidQuestion_AC_005_8(String body, String code) throws Exception {
        mvc.perform(post(PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("question"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value(code));
        verifyNoInteractions(answers);
    }

    static Stream<Arguments> ignoredFieldRequests() {
        return Stream.of(
                Arguments.of(
                        post(PATH)
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"question\":\"question\",\"chatSessionId\":\"" + SESSION_ID
                                        + "\",\"history\":[null]}"),
                        new ChatbotAskRequest("question", SESSION_ID.toString())),
                Arguments.of(
                        post(PATH)
                                .param("workspaceId", "other")
                                .header("X-Workspace-Id", "other")
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"question\":\"question\",\"workspaceId\":\"other\"}"),
                        new ChatbotAskRequest("question", null)));
    }

    @ParameterizedTest
    @MethodSource("ignoredFieldRequests")
    @WithTSolveUser
    void ignoresUnknownInputsAndReturnsSessionWithoutJiraIssue_AC_005_10_AC_007_3_AC_013_2_AC_017_3(
            MockHttpServletRequestBuilder request, ChatbotAskRequest expected) throws Exception {
        when(answers.ask(any(), any()))
                .thenReturn(new ChatbotAnswerResponse(ANSWER_ID, Outcome.NO_SOURCE, "", List.of(), SESSION_ID, null));

        mvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chatSessionId").value(SESSION_ID.toString()))
                .andExpect(jsonPath("$.jiraIssue").doesNotHaveJsonPath());
        verify(answers).ask(any(), eq(expected));
    }

    static Stream<Arguments> serviceErrors() {
        return Stream.of(
                Arguments.of(
                        new ChatbotConversationNotFoundException(),
                        "{\"question\":\"question\",\"chatSessionId\":\"not-a-uuid\"}",
                        404,
                        "MSG04"),
                Arguments.of(new AiUnavailableException(), "{\"question\":\"question\"}", 503, "MSG06"));
    }

    @ParameterizedTest
    @MethodSource("serviceErrors")
    @WithTSolveUser
    void mapsServiceErrors_AC_005_7_AC_013_4(RuntimeException failure, String body, int status, String code)
            throws Exception {
        when(answers.ask(any(), any())).thenThrow(failure);

        mvc.perform(post(PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code));
    }

    @Test
    void answers401WithoutSession_AC_005_9() throws Exception {
        mvc.perform(post(PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"question\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"));
        verifyNoInteractions(answers);
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    @WithTSolveUser
    void letsAnySignedInUserAskWithTypedCitations_AC_005_9_AC_006_1(Role role) throws Exception {
        TSolveUser user = new TSolveUser(ANSWER_ID, "asker@example.test", "Asker", Set.of(role));
        when(answers.ask(any(), any()))
                .thenReturn(new ChatbotAnswerResponse(
                        ANSWER_ID,
                        Outcome.ANSWERED,
                        "Policy [1] and fixes [2][3]",
                        List.of(
                                new WikiDocumentCitation(1, DOCUMENT_ID, "Policy"),
                                new TicketSolutionCitation(
                                        2, new CitedSolution("symptoms", "cause", "steps", null, "scope", "PUBLISHED")),
                                new TicketSolutionCitation(
                                        3,
                                        new CitedSolution(
                                                "symptoms", "cause", "steps", "workaround", "scope", "PUBLISHED")))));

        mvc.perform(post(PATH)
                        .with(authentication(new UsernamePasswordAuthenticationToken(user, null, user.authorities())))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"question\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answerId").value(ANSWER_ID.toString()))
                .andExpect(jsonPath("$.outcome").value("ANSWERED"))
                .andExpect(jsonPath("$.text").value("Policy [1] and fixes [2][3]"))
                .andExpect(jsonPath("$.citations.length()").value(3))
                .andExpect(jsonPath("$.citations[0].type").value("WIKI_DOCUMENT"))
                .andExpect(jsonPath("$.citations[0].number").value(1))
                .andExpect(jsonPath("$.citations[0].wikiDocumentId").value(DOCUMENT_ID.toString()))
                .andExpect(jsonPath("$.citations[0].title").value("Policy"))
                .andExpect(jsonPath("$.citations[1].type").value("TICKET_SOLUTION"))
                .andExpect(jsonPath("$.citations[1].solution.workaround").isEmpty())
                .andExpect(jsonPath("$.citations[2].type").value("TICKET_SOLUTION"))
                .andExpect(jsonPath("$.citations[2].number").value(3))
                .andExpect(jsonPath("$.citations[2].solution.workaround").value("workaround"))
                .andExpect(jsonPath("$.citations[2].ticketId").doesNotExist())
                .andExpect(jsonPath("$.citations[2].title").doesNotExist());
        verify(answers).ask(eq(user), any());
    }
}

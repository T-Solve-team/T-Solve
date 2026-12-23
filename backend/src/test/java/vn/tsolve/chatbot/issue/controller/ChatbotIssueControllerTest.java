package vn.tsolve.chatbot.issue.controller;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import vn.tsolve.chatbot.issue.dto.ChatbotIssueAccessResponse;
import vn.tsolve.chatbot.issue.dto.ChatbotIssueCreateResult;
import vn.tsolve.chatbot.issue.dto.ChatbotIssueDraftResponse;
import vn.tsolve.chatbot.issue.dto.ChatbotIssueRequest;
import vn.tsolve.chatbot.issue.dto.ChatbotJiraIssueResponse;
import vn.tsolve.chatbot.issue.dto.IssueDepartment;
import vn.tsolve.chatbot.issue.service.ChatbotIssueService;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.exception.MessageCodeException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.WithTSolveUser;

@WebMvcTest(
        useDefaultFilters = false,
        includeFilters =
                @ComponentScan.Filter(type = FilterType.REGEX, pattern = "vn.tsolve.chatbot.issue.controller.*"))
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class ChatbotIssueControllerTest {
    private static final String ANSWER_ID = "70000000-0000-0000-0000-000000000001";
    private static final String PATH = "/api/v1/chatbot/answers/{answerId}/issue-draft";
    private static final String CREATE_PATH = "/api/v1/chatbot/answers/{answerId}/jira-issue";
    private static final String ACCESS_PATH = "/api/v1/chatbot/issue-access";

    @Autowired
    private MockMvc mvc;

    @MockBean
    private ChatbotIssueService issues;

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @WithTSolveUser(roles = {})
    void returnsJiraAccountMatchForSignedInUserWithoutRoles_AC_017_1_AC_017_2(boolean matched) throws Exception {
        when(issues.getIssueAccess(any())).thenReturn(new ChatbotIssueAccessResponse(matched));

        mvc.perform(get(ACCESS_PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jiraAccountMatched").value(matched));
        verify(issues).getIssueAccess(any());
    }

    static Stream<Arguments> protectedEndpoints() {
        return Stream.of(
                Arguments.of(get(ACCESS_PATH)),
                Arguments.of(post(PATH, ANSWER_ID).with(csrf())),
                Arguments.of(post(CREATE_PATH, ANSWER_ID)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"summary\":\"Help\",\"departmentId\":7}")));
    }

    @ParameterizedTest
    @MethodSource("protectedEndpoints")
    void requiresWebSessionForAllEndpoints_AC_010_8_AC_011_9_AC_017_2(MockHttpServletRequestBuilder request)
            throws Exception {
        mvc.perform(request)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"));
        verifyNoInteractions(issues);
    }

    static Stream<Arguments> invalidCreateBodies() {
        return Stream.of(
                Arguments.of("{}", Map.of("summary", "MSG01", "departmentId", "MSG01")),
                Arguments.of("{\"summary\":null,\"departmentId\":7}", Map.of("summary", "MSG01")),
                Arguments.of("{\"summary\":\"   \",\"departmentId\":7}", Map.of("summary", "MSG01")),
                Arguments.of("{\"summary\":\"\",\"departmentId\":7}", Map.of("summary", "MSG01")),
                Arguments.of(
                        "{\"summary\":\"" + "s".repeat(256) + "\",\"departmentId\":7}", Map.of("summary", "MSG02")),
                Arguments.of(
                        "{\"summary\":\"Help\",\"description\":\"" + "d".repeat(10001) + "\",\"departmentId\":7}",
                        Map.of("description", "MSG02")),
                Arguments.of("{\"summary\":\"Help\",\"departmentId\":null}", Map.of("departmentId", "MSG01")));
    }

    @ParameterizedTest
    @MethodSource("invalidCreateBodies")
    @WithTSolveUser
    void rejectsInvalidCreateFieldsBeforeService_AC_011_5(String body, Map<String, String> expectedErrors)
            throws Exception {
        var result = mvc.perform(post(CREATE_PATH, ANSWER_ID)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
        for (var entry : expectedErrors.entrySet()) {
            result.andExpect(jsonPath("$.fieldErrors[?(@.field == '" + entry.getKey() + "')].code")
                    .value(entry.getValue()));
        }
        verifyNoInteractions(issues);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @WithTSolveUser(roles = {})
    void returnsCreatedOrExistingIssueForAnySignedInUser_AC_011_1_AC_011_3_AC_011_9(boolean created) throws Exception {
        when(issues.create(any(), eq(ANSWER_ID), any()))
                .thenReturn(new ChatbotIssueCreateResult(
                        new ChatbotJiraIssueResponse("HELP-12", "https://workspace.atlassian.net/browse/HELP-12"),
                        created));

        mvc.perform(post(CREATE_PATH, ANSWER_ID)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"summary\":\"Help\",\"description\":\"Details\",\"departmentId\":9000000000}"))
                .andExpect(status().is(created ? 201 : 200))
                .andExpect(jsonPath("$.issueKey").value("HELP-12"))
                .andExpect(jsonPath("$.issueUrl").value("https://workspace.atlassian.net/browse/HELP-12"))
                .andExpect(jsonPath("$.created").doesNotExist())
                .andExpect(jsonPath("$.issue").doesNotExist());
        verify(issues).create(any(), eq(ANSWER_ID), eq(new ChatbotIssueRequest("Help", "Details", 9000000000L)));
    }

    static Stream<Arguments> validCreateBodies() {
        return Stream.of(
                Arguments.of("{\"summary\":\"Help\",\"departmentId\":7}", new ChatbotIssueRequest("Help", null, 7L)),
                Arguments.of(
                        "{\"summary\":\"Help\",\"description\":null,\"departmentId\":7}",
                        new ChatbotIssueRequest("Help", null, 7L)),
                Arguments.of(
                        "{\"summary\":\"Help\",\"description\":\"\",\"departmentId\":7}",
                        new ChatbotIssueRequest("Help", "", 7L)),
                Arguments.of(
                        "{\"summary\":\"Help\",\"description\":\"  \",\"departmentId\":7}",
                        new ChatbotIssueRequest("Help", "  ", 7L)),
                Arguments.of(
                        "{\"summary\":\"" + "s".repeat(255) + "\",\"description\":\"" + "d".repeat(10000)
                                + "\",\"departmentId\":7}",
                        new ChatbotIssueRequest("s".repeat(255), "d".repeat(10000), 7L)));
    }

    @ParameterizedTest
    @MethodSource("validCreateBodies")
    @WithTSolveUser
    void acceptsValidCreateBodies_AC_011_5(String body, ChatbotIssueRequest expected) throws Exception {
        when(issues.create(any(), any(), any()))
                .thenReturn(new ChatbotIssueCreateResult(
                        new ChatbotJiraIssueResponse("HELP-12", "https://workspace.atlassian.net/browse/HELP-12"),
                        true));

        mvc.perform(post(CREATE_PATH, ANSWER_ID)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated());
        verify(issues).create(any(), eq(ANSWER_ID), eq(expected));
    }

    static Stream<Arguments> createErrors() {
        return Stream.of(
                Arguments.of(
                        ANSWER_ID,
                        new MessageCodeException(HttpStatus.BAD_REQUEST, "MSG06", Map.of()) {},
                        400,
                        "MSG06"),
                Arguments.of(ANSWER_ID, new BusinessRuleException("MSG146", Map.of()), 409, "MSG146"),
                Arguments.of(
                        ANSWER_ID,
                        new MessageCodeException(HttpStatus.BAD_GATEWAY, "MSG148", Map.of()) {},
                        502,
                        "MSG148"),
                Arguments.of(
                        ANSWER_ID,
                        new MessageCodeException(HttpStatus.BAD_GATEWAY, "MSG157", Map.of()) {},
                        502,
                        "MSG157"),
                Arguments.of(
                        ANSWER_ID,
                        new MessageCodeException(HttpStatus.SERVICE_UNAVAILABLE, "MSG149", Map.of()) {},
                        503,
                        "MSG149"),
                Arguments.of(ANSWER_ID, new NotFoundException("MSG04", Map.of()), 404, "MSG04"),
                Arguments.of("not-a-uuid", new NotFoundException("MSG04", Map.of()), 404, "MSG04"));
    }

    @ParameterizedTest
    @MethodSource("createErrors")
    @WithTSolveUser
    void mapsCreateErrors_AC_011_4_AC_011_5_AC_011_6_AC_011_7_AC_011_8_AC_011_9(
            String id, RuntimeException failure, int status, String code) throws Exception {
        when(issues.create(any(), eq(id), any())).thenThrow(failure);

        mvc.perform(post(CREATE_PATH, id)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"summary\":\"Help\",\"departmentId\":7}"))
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
        verify(issues).create(any(), eq(id), any());
    }

    @Test
    @WithTSolveUser(roles = {})
    void returnsDraftWithoutRequestBodyForUserWithoutRoles_AC_010_1_AC_010_8() throws Exception {
        when(issues.draft(any(), eq(ANSWER_ID)))
                .thenReturn(new ChatbotIssueDraftResponse(
                        "Help", "Details", 7L, List.of(new IssueDepartment(7L, "Support"))));

        mvc.perform(post(PATH, ANSWER_ID).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary").value("Help"))
                .andExpect(jsonPath("$.description").value("Details"))
                .andExpect(jsonPath("$.departmentId").value(7))
                .andExpect(jsonPath("$.departments[0].departmentId").value(7))
                .andExpect(jsonPath("$.departments[0].name").value("Support"))
                .andExpect(jsonPath("$.departments[0].jiraProjectKey").doesNotExist());
        verify(issues).draft(any(), eq(ANSWER_ID));
    }

    @Test
    @WithTSolveUser
    void returnsEmptyDraftWithExplicitNullDepartment_AC_010_6() throws Exception {
        when(issues.draft(any(), any())).thenReturn(new ChatbotIssueDraftResponse("", "", null, List.of()));

        mvc.perform(post(PATH, ANSWER_ID).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary").value(""))
                .andExpect(jsonPath("$.description").value(""))
                .andExpect(jsonPath("$.departmentId").value(nullValue()))
                .andExpect(jsonPath("$.departments").isEmpty());
    }

    static Stream<Arguments> draftErrors() {
        return Stream.of(
                Arguments.of(ANSWER_ID, new BusinessRuleException("MSG146", Map.of()), 409, "MSG146"),
                Arguments.of(ANSWER_ID, new NotFoundException("MSG04", Map.of()), 404, "MSG04"),
                Arguments.of("not-a-uuid", new NotFoundException("MSG04", Map.of()), 404, "MSG04"));
    }

    @ParameterizedTest
    @MethodSource("draftErrors")
    @WithTSolveUser
    void mapsDraftErrors_AC_010_7_AC_010_8(String id, RuntimeException failure, int status, String code)
            throws Exception {
        when(issues.draft(any(), eq(id))).thenThrow(failure);

        mvc.perform(post(PATH, id).with(csrf()))
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
        verify(issues).draft(any(), eq(id));
    }
}

package vn.tsolve.search.feedback.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.search.feedback.dto.TicketFeedbackRequest;
import vn.tsolve.search.feedback.service.TicketFeedbackService;

@WebMvcTest(
        useDefaultFilters = false,
        includeFilters =
                @ComponentScan.Filter(type = FilterType.REGEX, pattern = "vn.tsolve.search.feedback.controller.*"))
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class TicketFeedbackControllerTest {
    private static final UUID TICKET = UUID.fromString("70000000-0000-0000-0000-000000000001");
    private static final String PATH = "/api/v1/tickets/" + TICKET + "/feedback";

    @Autowired
    private MockMvc mvc;

    @MockBean
    private TicketFeedbackService feedback;

    @ParameterizedTest
    @MethodSource("invalidRequests")
    @WithTSolveUser(roles = Role.TICKET_RESOLVER)
    void rejectsInvalidRequestsBeforeCallingTheService_AC_008_4(String path, String body, String code, String field)
            throws Exception {
        var result = mvc.perform(put(path)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(code));
        if (field != null) {
            result.andExpect(jsonPath("$.fieldErrors[0].field").value(field))
                    .andExpect(jsonPath("$.fieldErrors[0].code").value(code));
        }
        verifyNoInteractions(feedback);
    }

    static Stream<Arguments> invalidRequests() {
        String longComment = "{\"isHelpful\":true,\"comment\":\"" + "x".repeat(501) + "\"}";
        return Stream.of(
                Arguments.of(PATH, "{}", "MSG01", "isHelpful"),
                Arguments.of(PATH, "{\"isHelpful\":null}", "MSG01", "isHelpful"),
                Arguments.of(PATH, longComment, "MSG02", "comment"),
                Arguments.of("/api/v1/tickets/not-a-uuid/feedback", "{\"isHelpful\":true}", "MSG06", null));
    }

    @Test
    @WithTSolveUser
    void answers401And403_AC_008_5() throws Exception {
        mvc.perform(put(PATH)
                        .with(anonymous())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"isHelpful\":true}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"));
        mvc.perform(put(PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"isHelpful\":true}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        verifyNoInteractions(feedback);
    }

    @ParameterizedTest
    @MethodSource("acceptedRequests")
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void returnsNoBodyAndIgnoresWorkspaceParameter_AC_008_1_AC_006_10(String body, TicketFeedbackRequest expected)
            throws Exception {
        mvc.perform(put(PATH)
                        .with(csrf())
                        .param("workspaceId", "other-workspace")
                        .header("workspaceId", "other-workspace")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
        ArgumentCaptor<TSolveUser> caller = ArgumentCaptor.forClass(TSolveUser.class);
        verify(feedback).give(caller.capture(), eq(TICKET), eq(expected));
        assertThat(caller.getValue().id()).isEqualTo(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    }

    static Stream<Arguments> acceptedRequests() {
        return Stream.of(
                Arguments.of("{\"isHelpful\":false,\"comment\":null}", new TicketFeedbackRequest(false, null)),
                Arguments.of(
                        "{\"isHelpful\":true,\"comment\":\"" + "x".repeat(500) + "\"}",
                        new TicketFeedbackRequest(true, "x".repeat(500))));
    }

    @Test
    @WithTSolveUser(roles = Role.TICKET_RESOLVER)
    void mapsInvisibleTicketToMsg04_AC_008_3() throws Exception {
        doThrow(new NotFoundException("MSG04", Map.of())).when(feedback).give(any(), eq(TICKET), any());
        mvc.perform(put(PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"isHelpful\":true}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG04"));
    }
}

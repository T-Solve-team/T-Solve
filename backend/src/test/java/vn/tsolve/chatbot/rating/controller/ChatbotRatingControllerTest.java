package vn.tsolve.chatbot.rating.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import vn.tsolve.chatbot.rating.dto.ChatbotRatingRequest;
import vn.tsolve.chatbot.rating.entity.ChatbotRating;
import vn.tsolve.chatbot.rating.exception.ChatbotAnswerNotFoundException;
import vn.tsolve.chatbot.rating.exception.InvalidChatbotRatingException;
import vn.tsolve.chatbot.rating.service.ChatbotRatingService;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.security.WithTSolveUser;

@WebMvcTest(
        useDefaultFilters = false,
        includeFilters =
                @ComponentScan.Filter(type = FilterType.REGEX, pattern = "vn.tsolve.chatbot.rating.controller.*"))
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class ChatbotRatingControllerTest {
    private static final String ANSWER_ID = "70000000-0000-0000-0000-000000000001";
    private static final String PATH = "/api/v1/chatbot/answers/{answerId}/rating";
    private static final TSolveUser USER = new TSolveUser(
            UUID.fromString("00000000-0000-0000-0000-000000000001"), "user@example.test", "Test User", Set.of());

    @Autowired
    private MockMvc mvc;

    @MockBean
    private ChatbotRatingService ratings;

    @ParameterizedTest
    @EnumSource(ChatbotRating.class)
    @WithTSolveUser(roles = {})
    void savesRatingForAnySignedInUser_AC_008_1_AC_008_5(ChatbotRating rating) throws Exception {
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(put(PATH, ANSWER_ID)
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"rating\":\"" + rating.name() + "\"}"))
                    .andExpect(status().isNoContent());
        }
        verify(ratings, times(2)).rate(USER, ANSWER_ID, new ChatbotRatingRequest(rating));
    }

    @Test
    @WithTSolveUser(roles = {})
    void removesRatingForAnySignedInUser_AC_008_2_AC_008_5() throws Exception {
        mvc.perform(delete(PATH, ANSWER_ID).with(csrf())).andExpect(status().isNoContent());
        verify(ratings).remove(USER, ANSWER_ID);
    }

    static Stream<Arguments> notFoundRequests() {
        return Stream.of(ANSWER_ID, "80000000-0000-0000-0000-000000000001", "not-a-uuid")
                .flatMap(answerId -> Stream.of(
                        Arguments.of(
                                answerId,
                                put(PATH, answerId)
                                        .with(csrf())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content("{\"rating\":\"HELPFUL\"}"),
                                1,
                                0),
                        Arguments.of(answerId, delete(PATH, answerId).with(csrf()), 0, 1)));
    }

    @ParameterizedTest
    @MethodSource("notFoundRequests")
    @WithTSolveUser
    void answers404ForUnknownOrOthersAnswer_AC_008_3(
            String answerId, MockHttpServletRequestBuilder request, int rateCalls, int removeCalls) throws Exception {
        doThrow(new ChatbotAnswerNotFoundException()).when(ratings).rate(any(), eq(answerId), any());
        doThrow(new ChatbotAnswerNotFoundException()).when(ratings).remove(any(), eq(answerId));

        mvc.perform(request)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG04"));
        verify(ratings, times(rateCalls)).rate(USER, answerId, new ChatbotRatingRequest(ChatbotRating.HELPFUL));
        verify(ratings, times(removeCalls)).remove(USER, answerId);
    }

    static Stream<Arguments> badBodies() {
        return Stream.of(
                Arguments.of(put(PATH, ANSWER_ID).with(csrf()).contentType(MediaType.APPLICATION_JSON), 1),
                Arguments.of(
                        put(PATH, ANSWER_ID)
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"),
                        1),
                Arguments.of(
                        put(PATH, ANSWER_ID)
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"rating\":null}"),
                        1),
                Arguments.of(
                        put(PATH, ANSWER_ID)
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"rating\":\"MAYBE\"}"),
                        0),
                Arguments.of(
                        put(PATH, ANSWER_ID)
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("not json"),
                        0));
    }

    @ParameterizedTest
    @MethodSource("badBodies")
    @WithTSolveUser
    void rejectsBadBody_AC_008_4(MockHttpServletRequestBuilder request, int serviceCalls) throws Exception {
        doThrow(new InvalidChatbotRatingException())
                .when(ratings)
                .rate(any(), eq(ANSWER_ID), argThat(body -> body == null || body.rating() == null));

        mvc.perform(request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG06"))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
        verify(ratings, times(serviceCalls))
                .rate(eq(USER), eq(ANSWER_ID), argThat(value -> value == null || value.rating() == null));
    }

    static Stream<Arguments> unauthenticatedRequests() {
        return Stream.of(
                Arguments.of(put(PATH, ANSWER_ID)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rating\":\"HELPFUL\"}")),
                Arguments.of(delete(PATH, ANSWER_ID).with(csrf())));
    }

    @ParameterizedTest
    @MethodSource("unauthenticatedRequests")
    void answers401WithoutSession_AC_008_5(MockHttpServletRequestBuilder request) throws Exception {
        mvc.perform(request)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"));
        verifyNoInteractions(ratings);
    }
}

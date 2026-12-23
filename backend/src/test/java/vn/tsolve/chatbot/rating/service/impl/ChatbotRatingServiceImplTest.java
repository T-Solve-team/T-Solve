package vn.tsolve.chatbot.rating.service.impl;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import vn.tsolve.chatbot.answer.repository.ChatbotAnswerRepository;
import vn.tsolve.chatbot.rating.dto.ChatbotRatingRequest;
import vn.tsolve.chatbot.rating.entity.ChatbotRating;
import vn.tsolve.chatbot.rating.exception.ChatbotAnswerNotFoundException;
import vn.tsolve.chatbot.rating.exception.InvalidChatbotRatingException;
import vn.tsolve.common.security.TSolveUser;

class ChatbotRatingServiceImplTest {
    private static final UUID ANSWER_ID = UUID.fromString("70000000-0000-0000-0000-000000000001");
    private static final Instant NOW = Instant.parse("2026-11-01T10:00:00Z");
    private static final TSolveUser USER = new TSolveUser(new UUID(0, 1), "user@example.test", "Test User", Set.of());

    private final ChatbotAnswerRepository answers = mock(ChatbotAnswerRepository.class);
    private final ChatbotRatingServiceImpl service =
            new ChatbotRatingServiceImpl(answers, Clock.fixed(NOW, ZoneOffset.UTC));

    @ParameterizedTest
    @EnumSource(ChatbotRating.class)
    void storesTheRatingWithItsTime_AC_008_1(ChatbotRating rating) {
        when(answers.updateRating(ANSWER_ID, USER.id(), rating, NOW)).thenReturn(1);

        service.rate(USER, ANSWER_ID.toString(), new ChatbotRatingRequest(rating));

        verify(answers).updateRating(ANSWER_ID, USER.id(), rating, NOW);
    }

    @Test
    void clearsTheRatingAndItsTime_AC_008_2() {
        when(answers.updateRating(ANSWER_ID, USER.id(), null, null)).thenReturn(1);

        service.remove(USER, ANSWER_ID.toString());

        verify(answers).updateRating(ANSWER_ID, USER.id(), null, null);
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
        "RATE,not-a-uuid",
        "RATE,70000000-0000-0000-0000-000000000001",
        "REMOVE,not-a-uuid",
        "REMOVE,70000000-0000-0000-0000-000000000001"
    })
    void answersNotFoundForAnIdThatIsNotAUuidOrNotTheUsers_AC_008_3(String operation, String answerId) {
        boolean parsable = answerId.equals(ANSWER_ID.toString());

        assertThatThrownBy(() -> {
                    if (operation.equals("RATE")) {
                        service.rate(USER, answerId, new ChatbotRatingRequest(ChatbotRating.HELPFUL));
                    } else {
                        service.remove(USER, answerId);
                    }
                })
                .isInstanceOf(ChatbotAnswerNotFoundException.class);
        if (parsable) {
            verify(answers)
                    .updateRating(
                            ANSWER_ID,
                            USER.id(),
                            operation.equals("RATE") ? ChatbotRating.HELPFUL : null,
                            operation.equals("RATE") ? NOW : null);
        } else {
            verifyNoInteractions(answers);
        }
    }

    static Stream<Arguments> badRequests() {
        return Stream.of(Arguments.of((ChatbotRatingRequest) null), Arguments.of(new ChatbotRatingRequest(null)));
    }

    @ParameterizedTest
    @MethodSource("badRequests")
    void rejectsAMissingBodyOrRating_AC_008_4(ChatbotRatingRequest request) {
        assertThatThrownBy(() -> service.rate(USER, ANSWER_ID.toString(), request))
                .isInstanceOf(InvalidChatbotRatingException.class);
        verifyNoInteractions(answers);
    }
}

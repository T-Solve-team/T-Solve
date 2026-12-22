package vn.tsolve.chatbot.conversation.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import vn.tsolve.chatbot.answer.dto.ChatbotCitation;
import vn.tsolve.chatbot.answer.dto.ChatbotTurnRequest;
import vn.tsolve.chatbot.answer.dto.WikiDocumentCitation;
import vn.tsolve.chatbot.conversation.entity.ChatMessage;
import vn.tsolve.chatbot.conversation.entity.ChatSession;
import vn.tsolve.chatbot.conversation.exception.ChatbotConversationNotFoundException;
import vn.tsolve.chatbot.conversation.repository.ChatMessageRepository;
import vn.tsolve.chatbot.conversation.repository.ChatSessionRepository;

class ChatConversationServiceImplTest {
    private static final UUID USER_ID = new UUID(0, 1);
    private static final UUID SESSION_ID = new UUID(0, 2);
    private static final UUID ANSWER_ID = new UUID(0, 3);
    private static final List<ChatbotCitation> CITATIONS = List.of(new WikiDocumentCitation(1, new UUID(0, 4), "Guide"));

    private final ChatSessionRepository sessions = mock(ChatSessionRepository.class);
    private final ChatMessageRepository messages = mock(ChatMessageRepository.class);
    private final ChatConversationServiceImpl service =
            new ChatConversationServiceImpl(sessions, messages, new ObjectMapper());

    private static ChatSession session() {
        var session = mock(ChatSession.class);
        when(session.getId()).thenReturn(SESSION_ID);
        return session;
    }

    @Test
    void readsTheLastTurnsOfTheOwnConversationOldestFirst_AC_013_2() {
        var own = session();
        when(sessions.findByIdAndUserId(SESSION_ID, USER_ID)).thenReturn(Optional.of(own));
        when(messages.findTop10ByChatSessionIdOrderByCreatedAtDesc(SESSION_ID))
                .thenReturn(List.of(
                        new ChatMessage(SESSION_ID, ANSWER_ID, "Second?", "OFF_TOPIC", "", "[]"),
                        new ChatMessage(SESSION_ID, ANSWER_ID, "First?", "ANSWERED", "Answer one.", "[]")));

        assertThat(service.history(USER_ID, SESSION_ID.toString()))
                .containsExactly(
                        new ChatbotTurnRequest("First?", "Answer one."), new ChatbotTurnRequest("Second?", ""));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"not-a-uuid", "00000000-0000-0000-0000-000000000002"})
    void answersNotFoundForAnIdThatIsNotAUuidOrNotTheUsers_AC_013_4(String chatSessionId) {
        assertThatThrownBy(() -> service.history(USER_ID, chatSessionId))
                .isInstanceOf(ChatbotConversationNotFoundException.class);
        verify(messages, never()).findTop10ByChatSessionIdOrderByCreatedAtDesc(any());
    }

    @ParameterizedTest(name = "title {0}")
    @CsvSource(
            value = {"Given title,Given title", "NULL,What is X?"},
            nullValues = "NULL")
    void createsAConversationTitledWithTheTitleOrTheQuestion_AC_013_1_AC_013_3(String title, String expectedTitle) {
        var saved = session();
        when(sessions.saveAndFlush(any(ChatSession.class))).thenReturn(saved);

        UUID id = service.record(USER_ID, null, title, ANSWER_ID, "What is X?", "ANSWERED", "It is Y.", CITATIONS);

        assertThat(id).isEqualTo(SESSION_ID);
        var created = ArgumentCaptor.forClass(ChatSession.class);
        verify(sessions).saveAndFlush(created.capture());
        assertThat(created.getValue().getUserId()).isEqualTo(USER_ID);
        assertThat(created.getValue().getTitle()).isEqualTo(expectedTitle);
        verify(sessions, never()).touch(any());
        assertStored("What is X?", "It is Y.");
    }

    @Test
    void addsTheTurnToTheOwnConversationAndMovesItsLastMessageTime_AC_013_3() {
        when(sessions.touch(SESSION_ID)).thenReturn(1);

        UUID id = service.record(USER_ID, SESSION_ID, null, ANSWER_ID, "What is X?", "ANSWERED", "It is Y.", CITATIONS);

        assertThat(id).isEqualTo(SESSION_ID);
        verify(sessions, never()).saveAndFlush(any());
        assertStored("What is X?", "It is Y.");
    }

    @Test
    void rollsBackWhenTheConversationWasDeletedMeanwhile_AC_013_3_BUG_374() {
        when(sessions.touch(SESSION_ID)).thenReturn(0);

        assertThatThrownBy(() ->
                        service.record(USER_ID, SESSION_ID, null, ANSWER_ID, "Q", "ANSWERED", "A", CITATIONS))
                .isInstanceOf(ChatbotConversationNotFoundException.class);
        verify(messages, never()).saveAndFlush(any());
    }

    @Test
    void failsWithoutLeakingContentWhenTheCitationsCannotBeWritten_AC_013_3() throws Exception {
        var mapper = mock(ObjectMapper.class);
        var writer = mock(ObjectWriter.class);
        when(mapper.writerFor(ArgumentMatchers.<TypeReference<?>>any())).thenReturn(writer);
        when(writer.writeValueAsString(any())).thenThrow(new JsonProcessingException("private content") {});
        var failing = new ChatConversationServiceImpl(sessions, messages, mapper);
        when(sessions.touch(SESSION_ID)).thenReturn(1);

        assertThatThrownBy(() ->
                        failing.record(USER_ID, SESSION_ID, null, ANSWER_ID, "Q", "ANSWERED", "A", CITATIONS))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Citations not serializable")
                .hasNoCause();
        verify(messages, never()).saveAndFlush(any());
    }

    @Test
    void readsTheTurnsBeforeAnAnswerOldestFirst_AC_010_3() {
        Instant createdAt = Instant.parse("2026-11-01T10:00:00Z");
        var message = mock(ChatMessage.class);
        when(message.getChatSessionId()).thenReturn(SESSION_ID);
        when(message.getCreatedAt()).thenReturn(createdAt);
        when(messages.findByChatbotAnswerId(ANSWER_ID)).thenReturn(Optional.of(message));
        when(messages.findTop10ByChatSessionIdAndCreatedAtLessThanOrderByCreatedAtDesc(SESSION_ID, createdAt))
                .thenReturn(List.of(
                        new ChatMessage(SESSION_ID, ANSWER_ID, "Second?", "ANSWERED", "Two.", "[]"),
                        new ChatMessage(SESSION_ID, ANSWER_ID, "First?", "ANSWERED", "One.", "[]")));

        assertThat(service.turnsBefore(ANSWER_ID))
                .containsExactly(new ChatbotTurnRequest("First?", "One."), new ChatbotTurnRequest("Second?", "Two."));
    }

    @Test
    void readsNoTurnsForAnAnswerWithoutAConversation_AC_010_3() {
        when(messages.findByChatbotAnswerId(ANSWER_ID)).thenReturn(Optional.empty());

        assertThat(service.turnsBefore(ANSWER_ID)).isEmpty();
    }

    private void assertStored(String question, String answerText) {
        var stored = ArgumentCaptor.forClass(ChatMessage.class);
        verify(messages).saveAndFlush(stored.capture());
        assertThat(stored.getValue().getChatSessionId()).isEqualTo(SESSION_ID);
        assertThat(stored.getValue().getChatbotAnswerId()).isEqualTo(ANSWER_ID);
        assertThat(stored.getValue().getQuestion()).isEqualTo(question);
        assertThat(stored.getValue().getOutcome()).isEqualTo("ANSWERED");
        assertThat(stored.getValue().getAnswerText()).isEqualTo(answerText);
        assertThat(stored.getValue().getCitations()).contains("WIKI_DOCUMENT", "Guide");
    }
}

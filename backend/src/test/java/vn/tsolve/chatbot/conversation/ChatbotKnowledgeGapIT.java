package vn.tsolve.chatbot.conversation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.event.TransactionalEventListener;
import vn.tsolve.ai.client.EmbeddingClient;
import vn.tsolve.ai.client.LlmClient;
import vn.tsolve.chatbot.answer.dto.ChatbotAnswerResponse;
import vn.tsolve.chatbot.answer.dto.ChatbotAnswerResponse.Outcome;
import vn.tsolve.chatbot.answer.dto.ChatbotAskRequest;
import vn.tsolve.chatbot.answer.event.ChatbotKnowledgeGapEvent;
import vn.tsolve.chatbot.answer.repository.ChatbotAnswerRepository;
import vn.tsolve.chatbot.answer.service.ChatbotAnswerService;
import vn.tsolve.chatbot.answer.service.ChatbotRetrieval;
import vn.tsolve.chatbot.answer.service.impl.ChatbotAnswerServiceImpl;
import vn.tsolve.chatbot.conversation.repository.ChatMessageRepository;
import vn.tsolve.chatbot.conversation.repository.ChatSessionRepository;
import vn.tsolve.chatbot.conversation.service.impl.ChatConversationServiceImpl;
import vn.tsolve.chatbot.source.service.WikiSources;
import vn.tsolve.identity.repository.UserDetailRepository;
import vn.tsolve.identity.repository.UserRoleUpdateRepository;
import vn.tsolve.identity.service.impl.UserDetailServiceImpl;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.knowledgegap.repository.KnowledgeGapSignalRepository;
import vn.tsolve.knowledgegap.service.impl.ChatbotGapListener;
import vn.tsolve.knowledgegap.service.impl.GapJobQueue;
import vn.tsolve.knowledgegap.service.impl.GapSignalServiceImpl;
import vn.tsolve.project.service.ProjectService;
import vn.tsolve.search.retrieval.service.SolutionRetrieval;

class ChatbotKnowledgeGapIT extends ConversationDatabaseITSupport {
    private static final String QUESTION = "VPN fails after sign-in";
    private static final String TITLE = "VPN sign-in";

    @Test
    void storesSignalThroughTheRealListenerAfterCommit_AC_018_1() {
        UUID department =
                jdbc.queryForObject("INSERT INTO department (name) VALUES ('Support') RETURNING public_id", UUID.class);
        jdbc.update(
                "UPDATE app_user SET department_id = (SELECT department_id FROM department WHERE public_id = ?) WHERE id = ?",
                department,
                owner.id());

        gapContext().run(context -> {
            assertThat(context).hasNotFailed();
            var response = ask(context.getBean(ChatbotAnswerService.class));
            assertStoredAnswerAndResponse(response);

            var signal = jdbc.queryForMap("""
                    SELECT s.kind, s.department_id, s.project_id, s.text, vector_dims(s.vector) AS dimensions,
                           s.occurred_at = a.created_at AS same_timestamp
                    FROM knowledge_gap_signal s
                    JOIN chatbot_answer a ON a.chatbot_answer_id::text = s.source_ref
                    WHERE a.chatbot_answer_id = ?
                    """, response.answerId());
            assertThat(signal)
                    .containsEntry("kind", "CHATBOT_WEB")
                    .containsEntry("department_id", department)
                    .containsEntry("project_id", null)
                    .containsEntry("text", QUESTION)
                    .containsEntry("dimensions", 1024)
                    .containsEntry("same_timestamp", true);
        });
    }

    @Test
    void keepsStoredAnswerAndResponseWhenAfterCommitListenerThrows_AC_018_5() {
        var listener = new ThrowingGapListener();
        gapContext().withBean(ThrowingGapListener.class, () -> listener).run(context -> {
            assertThat(context).hasNotFailed();
            var response = ask(context.getBean(ChatbotAnswerService.class));

            assertThat(listener.received).isEqualTo(response.answerId());
            assertStoredAnswerAndResponse(response);
        });
    }

    private ChatbotAnswerResponse ask(ChatbotAnswerService service) {
        return service.ask(owner, new ChatbotAskRequest("  " + QUESTION + "  ", null));
    }

    private void assertStoredAnswerAndResponse(ChatbotAnswerResponse response) {
        assertThat(response.answerId()).isNotNull();
        assertThat(response.chatSessionId()).isNotNull();
        assertThat(response)
                .isEqualTo(new ChatbotAnswerResponse(
                        response.answerId(), Outcome.NO_SOURCE, "", List.of(), response.chatSessionId(), TITLE));
        assertThat(jdbc.queryForMap("""
                        SELECT a.question, a.outcome, a.answer_text, m.chat_session_id
                        FROM chatbot_answer a JOIN chat_message m ON m.chatbot_answer_id = a.chatbot_answer_id
                        WHERE a.chatbot_answer_id = ?
                        """, response.answerId()))
                .containsEntry("question", QUESTION)
                .containsEntry("outcome", "NO_SOURCE")
                .containsEntry("answer_text", "")
                .containsEntry("chat_session_id", response.chatSessionId());
    }

    private ApplicationContextRunner gapContext() {
        var embeddings = mock(EmbeddingClient.class);
        float[] vector = new float[1024];
        vector[0] = 1.0f;
        when(embeddings.embed(List.of(QUESTION))).thenReturn(List.of(vector));
        var llm = mock(LlmClient.class);
        when(llm.chat(any(), any()))
                .thenReturn("{\"category\":\"QUESTION\",\"query\":\"VPN sign-in\",\"title\":\"" + TITLE + "\"}");
        var repositories =
                new JpaRepositoryFactory(SharedEntityManagerCreator.createSharedEntityManager(factory.getObject()));
        return new ApplicationContextRunner()
                .withUserConfiguration(
                        Transactions.class,
                        ChatbotRetrieval.class,
                        ChatbotAnswerServiceImpl.class,
                        ChatConversationServiceImpl.class,
                        UserDetailServiceImpl.class,
                        UserDetailRepository.class,
                        UserRoleUpdateRepository.class,
                        ChatbotGapListener.class,
                        GapSignalServiceImpl.class)
                .withBean(EmbeddingClient.class, () -> embeddings)
                .withBean(LlmClient.class, () -> llm)
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withBean(SolutionRetrieval.class, () -> mock(SolutionRetrieval.class))
                .withBean(WikiSources.class, () -> mock(WikiSources.class))
                .withBean(ProjectService.class, () -> mock(ProjectService.class))
                .withBean(TenantScope.class, () -> mock(TenantScope.class))
                .withBean(NamedParameterJdbcTemplate.class, () -> new NamedParameterJdbcTemplate(jdbc))
                .withBean(ChatbotAnswerRepository.class, () -> answers)
                .withBean(ChatSessionRepository.class, () -> sessions)
                .withBean(ChatMessageRepository.class, () -> messages)
                .withBean(
                        KnowledgeGapSignalRepository.class,
                        () -> repositories.getRepository(KnowledgeGapSignalRepository.class))
                .withBean(GapJobQueue.class, () -> mock(GapJobQueue.class))
                .withBean(PlatformTransactionManager.class, () -> new JpaTransactionManager(factory.getObject()))
                .withBean("applicationTaskExecutor", Executor.class, () -> Runnable::run);
    }

    static class ThrowingGapListener {
        private UUID received;

        @Order(Ordered.HIGHEST_PRECEDENCE)
        @TransactionalEventListener
        public void on(ChatbotKnowledgeGapEvent event) {
            received = event.answerId();
            throw new IllegalStateException("Test listener failure");
        }
    }
}

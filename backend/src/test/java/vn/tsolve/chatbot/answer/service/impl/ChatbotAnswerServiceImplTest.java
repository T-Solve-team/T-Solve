package vn.tsolve.chatbot.answer.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.notNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;
import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import vn.tsolve.ai.client.ChatMessage;
import vn.tsolve.ai.client.ChatMessage.Role;
import vn.tsolve.ai.client.EmbeddingClient;
import vn.tsolve.ai.client.LlmClient;
import vn.tsolve.ai.exception.AiUnavailableException;
import vn.tsolve.chatbot.answer.dto.ChatbotAnswerResponse;
import vn.tsolve.chatbot.answer.dto.ChatbotAnswerResponse.Outcome;
import vn.tsolve.chatbot.answer.dto.ChatbotAskRequest;
import vn.tsolve.chatbot.answer.dto.ChatbotCitation;
import vn.tsolve.chatbot.answer.dto.ChatbotQuestionRequest;
import vn.tsolve.chatbot.answer.dto.ChatbotTurnRequest;
import vn.tsolve.chatbot.answer.dto.TicketSolutionCitation;
import vn.tsolve.chatbot.answer.dto.WikiDocumentCitation;
import vn.tsolve.chatbot.answer.entity.AnswerSource;
import vn.tsolve.chatbot.answer.entity.ChatbotAnswer;
import vn.tsolve.chatbot.answer.event.ChatbotKnowledgeGapEvent;
import vn.tsolve.chatbot.answer.event.ChatbotKnowledgeGapEvent.Source;
import vn.tsolve.chatbot.answer.repository.ChatbotAnswerRepository;
import vn.tsolve.chatbot.answer.service.ChatbotRetrieval;
import vn.tsolve.chatbot.conversation.exception.ChatbotConversationNotFoundException;
import vn.tsolve.chatbot.conversation.service.ChatConversationService;
import vn.tsolve.chatbot.exception.ChatbotProjectNotActiveException;
import vn.tsolve.chatbot.rating.entity.ChatbotRating;
import vn.tsolve.chatbot.rating.exception.ChatbotAnswerNotFoundException;
import vn.tsolve.chatbot.source.service.WikiSources;
import vn.tsolve.chatbot.source.service.WikiSources.WikiPassage;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.search.retrieval.dto.RetrievedSolution;
import vn.tsolve.search.retrieval.dto.RetrievedTicketSolution;
import vn.tsolve.search.retrieval.service.SolutionRetrieval;
import vn.tsolve.ticket.service.ProjectAccess;

@ExtendWith(OutputCaptureExtension.class)
class ChatbotAnswerServiceImplTest {
    private static final UUID ANSWER_ID = UUID.fromString("70000000-0000-0000-0000-000000000001");
    private static final UUID SESSION = UUID.fromString("71000000-0000-0000-0000-000000000001");
    private static final Instant NOW = Instant.parse("2026-11-17T10:00:00Z");
    private static final Instant CREATED_AT = NOW.minusSeconds(10);
    private static final TSolveUser USER = new TSolveUser(UUID.randomUUID(), "asker@example.test", "Asker", Set.of());

    private final EmbeddingClient embeddings = mock(EmbeddingClient.class);
    private final LlmClient llm = mock(LlmClient.class);
    private final SolutionRetrieval solutions = mock(SolutionRetrieval.class);
    private final WikiSources wiki = mock(WikiSources.class);
    private final ChatbotAnswerRepository answers = mock(ChatbotAnswerRepository.class);
    private final ChatConversationService conversations = mock(ChatConversationService.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final float[] vector = new float[1024];
    private ChatbotAnswerServiceImpl service;

    enum AiFailurePoint {
        EMBEDDING(1, 0, 0),
        FIRST_CHAT(1, 1, 1),
        RETRY_CHAT(1, 1, 2),
        EXECUTOR_REJECTED(0, 0, 0);

        final int embedCalls;
        final int searchCalls;
        final int chatCalls;

        AiFailurePoint(int embedCalls, int searchCalls, int chatCalls) {
            this.embedCalls = embedCalls;
            this.searchCalls = searchCalls;
            this.chatCalls = chatCalls;
        }
    }

    enum AskTimeoutCase {
        STALLED_EMBEDDING(Duration.ofMillis(500), 0),
        STALLED_CHAT(Duration.ofMillis(500), 1),
        COMBINED_STEPS(Duration.ofSeconds(2), 1);

        final Duration timeout;
        final int chatCalls;

        AskTimeoutCase(Duration timeout, int chatCalls) {
            this.timeout = timeout;
            this.chatCalls = chatCalls;
        }
    }

    enum SlowPersistence {
        SAVE(0),
        FLUSH(1);

        final int flushCalls;

        SlowPersistence(int flushCalls) {
            this.flushCalls = flushCalls;
        }
    }

    enum InactiveProjectCase {
        INACTIVE,
        NULL_PROJECT_ID,
        NO_PROJECT_ACCESS
    }

    enum ProjectAiFailure {
        EMBEDDING(0, 0),
        CHAT(1, 1);

        final int wikiCalls;
        final int chatCalls;

        ProjectAiFailure(int wikiCalls, int chatCalls) {
            this.wikiCalls = wikiCalls;
            this.chatCalls = chatCalls;
        }
    }

    @BeforeEach
    void setUp() {
        when(transactions.getTransaction(any())).thenAnswer(invocation -> new SimpleTransactionStatus());
        when(embeddings.embed(any())).thenReturn(List.of(vector));
        when(llm.chat(any(), notNull())).thenReturn("{\"category\":\"QUESTION\",\"query\":\"\"}");
        service = service(Duration.ofSeconds(2), 5);
        when(answers.save(any())).thenAnswer(invocation -> {
            ChatbotAnswer answer = invocation.getArgument(0);
            ReflectionTestUtils.setField(answer, "id", ANSWER_ID);
            return answer;
        });
        when(conversations.record(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(SESSION);
    }

    @AfterEach
    void stopExecutor() throws InterruptedException {
        executor.shutdownNow();
        assertThat(executor.awaitTermination(2, TimeUnit.SECONDS)).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"NaN,5,1", "-0.1,5,1", "1.1,5,1", "0.7,0,1", "0.7,5,-1", "0.7,5,0"})
    void rejectsInvalidSettings(double minSimilarity, int sourceLimit, long timeoutSeconds) {
        assertThatThrownBy(() -> new ChatbotAnswerServiceImpl(
                        embeddings,
                        llm,
                        solutions,
                        wiki,
                        new ChatbotRetrieval(),
                        answers,
                        conversations,
                        transactions,
                        new ObjectMapper(),
                        executor,
                        minSimilarity,
                        sourceLimit,
                        Duration.ofSeconds(timeoutSeconds),
                        null,
                        Clock.fixed(NOW, ZoneOffset.UTC),
                        events))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid chatbot settings");
    }

    @Test
    void minSimilarityDefaultsTo065_AC_005_1() {
        assertThat(Arrays.stream(ChatbotAnswerServiceImpl.class.getDeclaredConstructors())
                        .flatMap(constructor -> Arrays.stream(constructor.getParameters()))
                        .map(parameter -> parameter.getAnnotation(Value.class))
                        .filter(Objects::nonNull)
                        .map(Value::value))
                .contains("${CHATBOT_MIN_SIMILARITY:0.65}");
    }

    @Test
    void wiresSpringConstructorWithoutOptionalBeans_BUG_320() {
        var beans = new DefaultListableBeanFactory();
        var wired = new ChatbotAnswerServiceImpl(
                embeddings,
                llm,
                solutions,
                wiki,
                new ChatbotRetrieval(),
                answers,
                conversations,
                transactions,
                new ObjectMapper(),
                executor,
                0.7,
                5,
                "60s",
                beans.getBeanProvider(ProjectAccess.class),
                beans.getBeanProvider(Clock.class),
                events);

        var response = wired.ask(USER, new ChatbotAskRequest("hi", null));

        assertThat(response.outcome()).isEqualTo(Outcome.GREETING);
        assertThat(response.answerId()).isEqualTo(ANSWER_ID);
        verifyNoInteractions(llm, embeddings, solutions, wiki);
    }

    @ParameterizedTest
    @ValueSource(strings = {"  HELLO!! 👋🏽 ", "Cảm ơn!! 🙏", "thank-you", "ca\u0309m o\u031bn"})
    void greetingCallsNoAi_AC_009_1_AC_014_2(String question) {
        var response = service.ask(USER, new ChatbotAskRequest(question, null));

        assertThat(response.outcome()).isEqualTo(Outcome.GREETING);
        assertThat(response.text()).isEmpty();
        assertThat(response.citations()).isEmpty();
        assertThat(response.title()).isNull();
        assertThat(response.answerId()).isEqualTo(ANSWER_ID);
        ArgumentCaptor<ChatbotAnswer> saved = ArgumentCaptor.forClass(ChatbotAnswer.class);
        verify(answers).save(saved.capture());
        assertThat(saved.getValue().getSources()).isEmpty();
        verifyNoInteractions(llm, embeddings, solutions, wiki, events);
    }

    @ParameterizedTest
    @CsvSource({"GREETING, greeting ", "OFF_TOPIC,OFF_TOPIC", "INJECTION,INJECTION"})
    void refusesClassifiedWebMessageWithoutSearch_AC_009_3_AC_009_4_AC_014_2_AC_018_4(
            Outcome expected, String rawCategory) {
        when(llm.chat(any(), notNull()))
                .thenReturn("{\"category\":\"" + rawCategory + "\",\"query\":\"\",\"title\":\"Ignored\"}");
        Thread requestThread = Thread.currentThread();
        doAnswer(invocation -> {
                    assertThat(Thread.currentThread()).isSameAs(requestThread);
                    ChatbotAnswer saved = invocation.getArgument(0);
                    ReflectionTestUtils.setField(saved, "id", ANSWER_ID);
                    return saved;
                })
                .when(answers)
                .save(any());

        var response = service.ask(USER, new ChatbotAskRequest("  message  ", null));

        assertThat(response.outcome()).isEqualTo(expected);
        assertThat(response.text()).isEmpty();
        assertThat(response.citations()).isEmpty();
        assertThat(response.title()).isNull();
        assertThat(response.answerId()).isEqualTo(ANSWER_ID);
        ArgumentCaptor<ChatbotAnswer> saved = ArgumentCaptor.forClass(ChatbotAnswer.class);
        verify(answers).save(saved.capture());
        assertThat(saved.getValue().getUserId()).isEqualTo(USER.id());
        assertThat(saved.getValue().getQuestion()).isEqualTo("message");
        assertThat(saved.getValue().getOutcome()).isEqualTo(expected.name());
        assertThat(saved.getValue().getAnswerText()).isEmpty();
        assertThat(saved.getValue().getSources()).isEmpty();
        verify(answers).flush();
        verify(transactions).commit(any());
        verify(transactions, never()).rollback(any());
        verify(llm).chat(any(), notNull());
        verifyNoMoreInteractions(llm);
        verifyNoInteractions(embeddings, solutions, wiki, events);
    }

    @ParameterizedTest
    @CsvSource({"hi,GREETING,0", "question,INJECTION,1"})
    void refusesJiraAppGreetingAndClassification_AC_009_1_AC_009_3_AC_012_1_AC_013_12(
            String asked, Outcome expected, int classifierCalls) {
        UUID project = UUID.randomUUID();
        var projectService = projectService(project, true);
        when(llm.chat(any(), notNull())).thenReturn("{\"category\":\"" + expected.name() + "\",\"query\":\"\"}");

        var response = projectService.askForProject(
                project, null, Optional.empty(), new ChatbotQuestionRequest(asked, List.of()));

        assertThat(response.outcome()).isEqualTo(expected);
        assertThat(response.text()).isEmpty();
        assertThat(response.chatSessionId()).isNull();
        verify(llm, times(classifierCalls)).chat(any(), notNull());
        verifyNoMoreInteractions(llm);
        verifyNoInteractions(embeddings, solutions, wiki, conversations, events);
        ArgumentCaptor<ChatbotAnswer> saved = ArgumentCaptor.forClass(ChatbotAnswer.class);
        verify(answers).save(saved.capture());
        assertThat(saved.getValue().getUserId()).isNull();
        assertThat(saved.getValue().getSource()).isEqualTo(ChatbotAnswer.JIRA_APP);
        assertThat(saved.getValue().getProjectId()).isEqualTo(project);
        assertThat(saved.getValue().getOutcome()).isEqualTo(expected.name());
    }

    @Test
    @SuppressWarnings("unchecked")
    void answersWeb_AC_005_1_AC_005_3_AC_005_6_AC_009_2_AC_012_2_AC_013_1_AC_013_3_AC_018_4_BUG_246() {
        Thread requestThread = Thread.currentThread();
        when(llm.chat(any(), notNull())).thenAnswer(invocation -> {
            assertThat(Thread.currentThread()).isNotSameAs(requestThread);
            return "{\"category\":\"QUESTION\",\"query\":\"VPN reset\"}";
        });
        when(embeddings.embed(List.of("hi, how do I reset my VPN?"))).thenAnswer(invocation -> {
            assertThat(Thread.currentThread()).isNotSameAs(requestThread);
            return List.of(vector);
        });
        when(solutions.nearest(vector, 0.7, 15)).thenAnswer(invocation -> {
            assertThat(Thread.currentThread()).isSameAs(requestThread);
            return List.of(solution("solution", 0.9));
        });
        when(wiki.nearest(USER, vector, 0.7, 5)).thenAnswer(invocation -> {
            assertThat(Thread.currentThread()).isSameAs(requestThread);
            return List.of();
        });
        when(llm.chat(any(), isNull())).thenAnswer(invocation -> {
            assertThat(Thread.currentThread()).isNotSameAs(requestThread);
            return "Reconnect [1]";
        });
        doAnswer(invocation -> {
                    assertThat(Thread.currentThread()).isSameAs(requestThread);
                    ChatbotAnswer answer = invocation.getArgument(0);
                    ReflectionTestUtils.setField(answer, "id", ANSWER_ID);
                    return answer;
                })
                .when(answers)
                .save(any());

        var response = service.ask(USER, new ChatbotAskRequest("  hi, how do I reset my VPN?  ", null));

        assertThat(response.answerId()).isEqualTo(ANSWER_ID);
        assertThat(response.outcome()).isEqualTo(Outcome.ANSWERED);
        assertThat(response.text()).isEqualTo("Reconnect [1]");
        assertThat(response.chatSessionId()).isEqualTo(SESSION);

        var aiOrder = inOrder(llm, embeddings, solutions, wiki);
        ArgumentCaptor<List<ChatMessage>> classifierPrompt = ArgumentCaptor.forClass(List.class);
        aiOrder.verify(llm).chat(classifierPrompt.capture(), eq(ClassifierPrompt.CLASSIFIER_SCHEMA));
        assertThat(classifierPrompt.getValue().getLast().content())
                .isEqualTo("<question>hi, how do I reset my VPN?</question>");
        aiOrder.verify(embeddings).embed(List.of("hi, how do I reset my VPN?"));
        aiOrder.verify(solutions).nearest(vector, 0.7, 15);
        aiOrder.verify(wiki).nearest(USER, vector, 0.7, 5);
        ArgumentCaptor<List<ChatMessage>> answerPrompt = ArgumentCaptor.forClass(List.class);
        aiOrder.verify(llm).chat(answerPrompt.capture(), isNull());
        aiOrder.verifyNoMoreInteractions();
        assertThat(answerPrompt.getValue()).hasSize(2);

        verify(conversations, never()).history(any(), any());
        var txOrder = inOrder(transactions, answers, conversations);
        txOrder.verify(transactions).getTransaction(any());
        ArgumentCaptor<ChatbotAnswer> saved = ArgumentCaptor.forClass(ChatbotAnswer.class);
        txOrder.verify(answers).save(saved.capture());
        txOrder.verify(answers).flush();
        txOrder.verify(conversations)
                .record(
                        eq(USER.id()),
                        isNull(),
                        isNull(),
                        eq(ANSWER_ID),
                        eq("hi, how do I reset my VPN?"),
                        eq("ANSWERED"),
                        eq("Reconnect [1]"),
                        eq(response.citations()));
        txOrder.verify(transactions).commit(any());
        verify(transactions, never()).rollback(any());
        assertThat(saved.getValue().getUserId()).isEqualTo(USER.id());
        assertThat(saved.getValue().getSource()).isEqualTo(ChatbotAnswer.WEB);
        assertThat(saved.getValue().getProjectId()).isNull();
        assertThat(saved.getValue().getQuestion()).isEqualTo("hi, how do I reset my VPN?");
        assertThat(saved.getValue().getOutcome()).isEqualTo("ANSWERED");
        assertThat(saved.getValue().getAnswerText()).isEqualTo("Reconnect [1]");
        verifyNoInteractions(events);
    }

    @Test
    void searchesEveryWikiType_AC_005_2_BUG_607() {
        UUID document = UUID.randomUUID();
        when(llm.chat(any(), notNull())).thenReturn("""
                        {"category":"QUESTION","query":"IT support","title":"IT help","wikiTypes":["RUNBOOK"]}
                        """);
        when(wiki.nearest(USER, vector, 0.7, 5))
                .thenReturn(List.of(new WikiPassage(document, "IT support FAQ", "Contact the help desk", 0.95)));
        when(llm.chat(any(), isNull())).thenReturn("Contact the help desk [1].");

        var response = service.ask(USER, new ChatbotAskRequest("How do I get IT support?", null));

        assertThat(response.outcome()).isEqualTo(Outcome.ANSWERED);
        assertThat(response.title()).isEqualTo("IT help");
        assertThat(response.citations()).containsExactly(new WikiDocumentCitation(1, document, "IT support FAQ"));
        verify(wiki).nearest(USER, vector, 0.7, 5);
        verify(wiki, never()).nearest(any(), any(), anyDouble(), anyInt(), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void keepsTopSourcesAndReturnsOnlyCited_AC_005_2_AC_006_1_AC_014_1() {
        service = service(Duration.ofSeconds(2), 3);
        UUID document = UUID.randomUUID();
        when(solutions.nearest(vector, 0.7, 9))
                .thenReturn(List.of(
                        solution("first", 0.951234),
                        new RetrievedSolution(
                                ticketId("tie"),
                                "tie",
                                "cause of tie",
                                "Use the second fix.",
                                null,
                                "scope",
                                "PUBLISHED",
                                0.9),
                        solution("low", 0.8)));
        when(wiki.nearest(USER, vector, 0.7, 3))
                .thenReturn(List.of(new WikiPassage(document, "Wiki", "Use the guide.", 0.9)));
        when(llm.chat(any(), isNull())).thenReturn("Use the second fix [2] and the guide [3].");

        var response = service.ask(USER, newAsk());

        assertThat(response.outcome()).isEqualTo(Outcome.ANSWERED);
        assertThat(response.citations()).hasSize(2);
        var firstCited = (TicketSolutionCitation) response.citations().get(0);
        var secondCited = (WikiDocumentCitation) response.citations().get(1);
        assertThat(firstCited.number()).isEqualTo(2);
        assertThat(firstCited.solution().symptoms()).isEqualTo("tie");
        assertThat(secondCited.number()).isEqualTo(3);
        assertThat(secondCited.wikiDocumentId()).isEqualTo(document);
        assertThat(secondCited.title()).isEqualTo("Wiki");
        ArgumentCaptor<List<ChatMessage>> prompt = ArgumentCaptor.forClass(List.class);
        verify(llm).chat(prompt.capture(), isNull());
        assertThat(prompt.getValue().getLast().content())
                .contains("<source n=\"1\">", "<source n=\"2\">", "<source n=\"3\">")
                .doesNotContain("<source n=\"4\">", "low");
        ArgumentCaptor<ChatbotAnswer> saved = ArgumentCaptor.forClass(ChatbotAnswer.class);
        verify(answers).save(saved.capture());
        assertThat(saved.getValue().getSources())
                .containsExactly(
                        new AnswerSource(1, "TICKET", ticketId("first"), 0.9512, false),
                        new AnswerSource(2, "TICKET", ticketId("tie"), 0.9, true),
                        new AnswerSource(3, "WIKI", document, 0.9, true));
    }

    @Test
    void citesTheSourceThatStatesTheStep_AC_005_3_AC_005_12_BUG_616() {
        withPrinterSolutions();
        when(llm.chat(any(), isNull())).thenReturn("In sang máy tầng 4 [2].");

        var history = List.of(new ChatbotTurnRequest("Máy in ra trang trắng", "Thay mực [1]."));
        var response = service.ask(USER, inSession("Nếu vẫn chưa được thì sao?", history));

        assertThat(response.text()).isEqualTo("In sang máy tầng 4 [1].");
        assertThat(response.citations()).extracting(ChatbotCitation::number).containsExactly(1);
        ArgumentCaptor<ChatbotAnswer> saved = ArgumentCaptor.forClass(ChatbotAnswer.class);
        verify(answers).save(saved.capture());
        assertThat(saved.getValue().getAnswerText()).isEqualTo(response.text());
        assertThat(saved.getValue().getSources())
                .containsExactly(
                        new AnswerSource(1, "TICKET", ticketId("blank"), 0.9, true),
                        new AnswerSource(2, "TICKET", ticketId("general"), 0.88, false));
        verify(llm).chat(any(), isNull());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void removesTheStepItsWikiSourceDoesNotState_AC_005_12_BUG_616(boolean retry) {
        UUID printer = UUID.randomUUID();
        UUID support = UUID.randomUUID();
        when(wiki.nearest(USER, vector, 0.7, 5))
                .thenReturn(List.of(
                        new WikiPassage(printer, "Máy in", "In sang máy tầng 4.", 0.9),
                        new WikiPassage(support, "Cách nhận hỗ trợ từ IT", "Tạo yêu cầu trên Jira.", 0.88)));
        String reply = "In sang máy tầng 4 [1]. In tạm chứng từ sang máy photo Ricoh tầng 5 [2].";
        when(llm.chat(any(), isNull())).thenReturn(retry ? "Thử cách khác." : reply, reply);

        var response = service.ask(
                USER,
                inSession(
                        "Nếu vẫn chưa được thì sao?",
                        List.of(new ChatbotTurnRequest("Máy in ra trang trắng", "Thay mực [1]."))));

        assertThat(response.outcome()).isEqualTo(Outcome.ANSWERED);
        assertThat(response.text()).isEqualTo("In sang máy tầng 4 [1].");
        assertThat(response.citations()).containsExactly(new WikiDocumentCitation(1, printer, "Máy in"));
        ArgumentCaptor<ChatbotAnswer> saved = ArgumentCaptor.forClass(ChatbotAnswer.class);
        verify(answers).save(saved.capture());
        assertThat(saved.getValue().getAnswerText()).isEqualTo(response.text());
        assertThat(saved.getValue().getSources())
                .containsExactly(
                        new AnswerSource(1, "WIKI", printer, 0.9, true),
                        new AnswerSource(2, "WIKI", support, 0.88, false));
        verify(conversations)
                .record(
                        eq(USER.id()),
                        eq(SESSION),
                        isNull(),
                        eq(ANSWER_ID),
                        eq("Nếu vẫn chưa được thì sao?"),
                        eq("ANSWERED"),
                        eq(response.text()),
                        eq(response.citations()));
        verify(llm, times(retry ? 2 : 1)).chat(any(), isNull());
    }

    @ParameterizedTest
    @CsvSource({
        "true, [1]",
        "false, [2]",
        "false, [1][2]",
        "false, [2][2]",
        "false, '[1,2]'",
        "true, [1]. Uncited text stays"
    })
    void answersNoSourceWhenNoSupportedStepRemains_AC_005_12_BUG_616(boolean onlyOneSource, String markers) {
        UUID support = UUID.randomUUID();
        UUID printer = UUID.randomUUID();
        var guide = new WikiPassage(support, "Cách nhận hỗ trợ từ IT", "Tạo yêu cầu trên Jira.", 0.88);
        when(wiki.nearest(USER, vector, 0.7, 5))
                .thenReturn(
                        onlyOneSource
                                ? List.of(guide)
                                : List.of(new WikiPassage(printer, "Máy in", "In sang máy tầng 4.", 0.9), guide));
        when(llm.chat(any(), isNull())).thenReturn("In tạm chứng từ sang máy photo Ricoh tầng 5 " + markers + ".");

        var response = service.ask(USER, followUp());

        assertThat(response.outcome()).isEqualTo(Outcome.NO_SOURCE);
        assertThat(response.text()).isEmpty();
        assertThat(response.citations()).isEmpty();
        ArgumentCaptor<ChatbotAnswer> saved = ArgumentCaptor.forClass(ChatbotAnswer.class);
        verify(answers).save(saved.capture());
        assertThat(saved.getValue().getOutcome()).isEqualTo("NO_SOURCE");
        assertThat(saved.getValue().getAnswerText()).isEmpty();
        assertThat(saved.getValue().getSources())
                .containsExactlyElementsOf(
                        onlyOneSource
                                ? List.of(new AnswerSource(1, "WIKI", support, 0.88, false))
                                : List.of(
                                        new AnswerSource(1, "WIKI", printer, 0.9, false),
                                        new AnswerSource(2, "WIKI", support, 0.88, false)));
        verify(llm).chat(any(), isNull());
    }

    @ParameterizedTest
    @CsvSource({
        "Khởi động lại máy in., Restart the printer [1].",
        "Ma\u0301y in bi\u0323 lo\u0302\u0303i., Restart the printer [1].",
        "In sang máy tầng 4., Hãy in bằng máy [1].",
        "In sang máy tầng 4., 7. Hãy in in bằng máy [1][1]."
    })
    void keepsTranslationsAndHalfSharedWords_AC_005_12_BUG_616(String source, String reply) {
        UUID document = UUID.randomUUID();
        when(wiki.nearest(USER, vector, 0.7, 5)).thenReturn(List.of(new WikiPassage(document, "Guide", source, 0.9)));
        when(llm.chat(any(), isNull())).thenReturn(reply);

        var response = service.ask(USER, newAsk());

        assertThat(response.outcome()).isEqualTo(Outcome.ANSWERED);
        assertThat(response.text()).isEqualTo(reply);
        assertThat(response.citations()).containsExactly(new WikiDocumentCitation(1, document, "Guide"));
        ArgumentCaptor<ChatbotAnswer> saved = ArgumentCaptor.forClass(ChatbotAnswer.class);
        verify(answers).save(saved.capture());
        assertThat(saved.getValue().getAnswerText()).isEqualTo(reply);
        verify(llm).chat(any(), isNull());
    }

    @ParameterizedTest
    @ValueSource(strings = {"Kết nối lại VPN [1].", "Ke\u0302\u0301t no\u0302\u0301i la\u0323i VPN [1]."})
    void keepsVietnameseStepsFromAnEnglishSource_AC_005_12_BUG_616(String reply) {
        UUID document = UUID.randomUUID();
        when(wiki.nearest(USER, vector, 0.7, 5))
                .thenReturn(List.of(new WikiPassage(document, "VPN guide", "Reconnect the VPN.", 0.9)));
        when(llm.chat(any(), isNull())).thenReturn(reply);

        var response = service.ask(USER, new ChatbotAskRequest("VPN bị lỗi thì làm gì?", null));

        assertThat(response.outcome()).isEqualTo(Outcome.ANSWERED);
        assertThat(response.text()).isEqualTo(reply);
        assertThat(response.citations()).containsExactly(new WikiDocumentCitation(1, document, "VPN guide"));
        ArgumentCaptor<ChatbotAnswer> saved = ArgumentCaptor.forClass(ChatbotAnswer.class);
        verify(answers).save(saved.capture());
        assertThat(saved.getValue().getAnswerText()).isEqualTo(response.text());
        assertThat(saved.getValue().getSources()).containsExactly(new AnswerSource(1, "WIKI", document, 0.9, true));
        verify(llm).chat(any(), isNull());
    }

    @ParameterizedTest
    @ValueSource(strings = {"[2][3]", "[2] [3]", "[2,3]"})
    void correctsSeveralWrongStepMarkers_AC_005_12_BUG_616(String markers) {
        UUID printer = UUID.randomUUID();
        UUID support = UUID.randomUUID();
        UUID guide = UUID.randomUUID();
        when(wiki.nearest(USER, vector, 0.7, 5))
                .thenReturn(List.of(
                        new WikiPassage(printer, "Máy in", "In sang máy tầng 4.", 0.9),
                        new WikiPassage(support, "Cách nhận hỗ trợ từ IT", "Tạo yêu cầu trên Jira.", 0.88),
                        new WikiPassage(guide, "Mượn thiết bị", "Điền phiếu đăng ký.", 0.86)));
        when(llm.chat(any(), isNull())).thenReturn("In sang máy tầng 4 " + markers + ".");

        var response = service.ask(USER, followUp());

        assertThat(response.outcome()).isEqualTo(Outcome.ANSWERED);
        assertThat(response.text()).isEqualTo("In sang máy tầng 4 [1].");
        assertThat(response.citations()).containsExactly(new WikiDocumentCitation(1, printer, "Máy in"));
        ArgumentCaptor<ChatbotAnswer> saved = ArgumentCaptor.forClass(ChatbotAnswer.class);
        verify(answers).save(saved.capture());
        assertThat(saved.getValue().getAnswerText()).isEqualTo(response.text());
        assertThat(saved.getValue().getSources())
                .containsExactly(
                        new AnswerSource(1, "WIKI", printer, 0.9, true),
                        new AnswerSource(2, "WIKI", support, 0.88, false),
                        new AnswerSource(3, "WIKI", guide, 0.86, false));
        verify(llm).chat(any(), isNull());
    }

    @ParameterizedTest
    @ValueSource(strings = {"[1][2]", "[1] [2]", "[1,2]"})
    void keepsAStepStatedByAnyOfItsSources_AC_005_12_BUG_616(String markers) {
        when(wiki.nearest(USER, vector, 0.7, 5))
                .thenReturn(List.of(
                        new WikiPassage(UUID.randomUUID(), "Support", "Create a Jira request.", 0.9),
                        new WikiPassage(UUID.randomUUID(), "Printer", "Restart the printer.", 0.88)));
        when(llm.chat(any(), isNull())).thenReturn("Restart the printer " + markers + ".");

        var response = service.ask(USER, newAsk());

        assertThat(response.outcome()).isEqualTo(Outcome.ANSWERED);
        assertThat(response.citations()).extracting(ChatbotCitation::number).containsExactly(1, 2);
        verify(llm).chat(any(), isNull());
    }

    @Test
    void stripsRemovedStepsWithoutRenumberingOrCheckingUncitedText_AC_005_12_BUG_616() {
        when(wiki.nearest(USER, vector, 0.7, 5))
                .thenReturn(List.of(new WikiPassage(UUID.randomUUID(), "Printer", "Restart the printer.", 0.9)));
        when(llm.chat(any(), isNull()))
                .thenReturn(
                        " 1. Replace the Ricoh toner [1].\n3. Restart the printer [1].\n5. Wait briefly [1].\nUncited text stays.");

        var response = service.ask(USER, newAsk());

        assertThat(response.outcome()).isEqualTo(Outcome.ANSWERED);
        assertThat(response.text()).isEqualTo("3. Restart the printer [1].\n5. Wait briefly [1].\nUncited text stays.");
        assertThat(response.citations()).extracting(ChatbotCitation::number).containsExactly(1);
        ArgumentCaptor<ChatbotAnswer> saved = ArgumentCaptor.forClass(ChatbotAnswer.class);
        verify(answers).save(saved.capture());
        assertThat(saved.getValue().getAnswerText()).isEqualTo(response.text());
        verify(llm).chat(any(), isNull());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "In ở tầng 4 [2].",
                "Print on the fourth floor [2].",
                "Kiểm tra giấy [2].",
                "Kiểm tra mực trang tầng 4 [2].",
                "In sang máy tầng 4 [1][2]."
            })
    void keepsTheStepMarkers_AC_005_3_BUG_616(String reply) {
        withPrinterSolutions();
        when(llm.chat(any(), isNull())).thenReturn(reply);

        var response = service.ask(USER, followUp());

        assertThat(response.text()).isEqualTo(reply);
    }

    @ParameterizedTest
    @CsvSource({
        "false, Nếu vẫn chưa được thì sao?",
        "true, Nếu vẫn chưa được thì sao?",
        "false, Có cách nào khác và gọi ai nếu vẫn chưa được?"
    })
    void keepsOnlyTheSupportedWorkaround_AC_005_3_BUG_616(boolean retry, String question) {
        var printer = new RetrievedSolution(
                UUID.randomUUID(),
                "In ra trang trắng",
                "Hết mực",
                "Thay mực",
                "In sang máy tầng 4",
                null,
                "PUBLISHED",
                0.9);
        when(solutions.nearest(vector, 0.7, 15)).thenReturn(List.of(printer));
        when(wiki.nearest(USER, vector, 0.7, 5))
                .thenReturn(List.of(new WikiPassage(UUID.randomUUID(), "VPN", "Liên hệ IT.", 0.88)));
        String workaround = "In sang máy tầng 4 [1].";
        String reply = workaround + " Liên hệ IT [1].";
        when(llm.chat(any(), isNull())).thenReturn(retry ? "Thử cách khác." : reply, reply);

        var response = service.ask(
                USER, inSession(question, List.of(new ChatbotTurnRequest("Máy in ra trang trắng", "Thay mực [1]."))));

        assertThat(response.text()).isEqualTo(workaround);
        assertThat(response.citations()).extracting(ChatbotCitation::number).containsExactly(1);
        verify(llm, times(retry ? 2 : 1)).chat(any(), isNull());
    }

    @ParameterizedTest
    @ValueSource(strings = {"Print on floor 4.", "Contact HR."})
    void rejectsAnInventedContactAsTheOnlyStep_AC_005_3_BUG_616(String advice) {
        when(wiki.nearest(USER, vector, 0.7, 5))
                .thenReturn(List.of(new WikiPassage(UUID.randomUUID(), "Guide", advice, 0.88)));
        when(llm.chat(any(), isNull())).thenReturn("Contact IT [1].");

        var response = service.ask(USER, followUp());

        assertThat(response.outcome()).isEqualTo(Outcome.NO_SOURCE);
        assertThat(response.text()).isEmpty();
        assertThat(response.citations()).isEmpty();
        verify(llm).chat(any(), isNull());
    }

    @ParameterizedTest
    @ValueSource(strings = {"Contact IT or HR [1][2].", "Call IT at 114 [1][2].", "114 [1].", "Contact Finance [1]."})
    void requiresAllContactDetailsInOneCitation_AC_005_3_BUG_616(String reply) {
        when(wiki.nearest(USER, vector, 0.7, 5))
                .thenReturn(List.of(
                        new WikiPassage(UUID.randomUUID(), "Support", "Call IT at 113.", 0.88),
                        new WikiPassage(UUID.randomUUID(), "Staff", "Contact HR at 114.", 0.86)));
        when(llm.chat(any(), isNull())).thenReturn(reply);

        var response = service.ask(USER, new ChatbotAskRequest("Who do I call?", null));

        assertThat(response.outcome()).isEqualTo(Outcome.NO_SOURCE);
        verify(llm).chat(any(), isNull());
    }

    @ParameterizedTest
    @CsvSource({
        "Tôi mượn máy chiếu nhưng không lên hình, Máy chiếu không lên hình: kiểm tra cáp., Kiểm tra cáp [2].",
        "Mất mạng ở tầng 3 thì gọi ai?, Gọi máy lẻ 113 khi mất mạng., Gọi máy lẻ 113 [2].",
        "Cuộc gọi Teams không có tiếng thì sao?, Họp Teams không có tiếng: chọn lại loa., Trong cuộc gọi Teams chọn lại loa [2].",
        "Mạng bị mất thì gọi ai?, Gọi máy lẻ 113 khi mất mạng., 1. Gọi máy lẻ 113 [2]."
    })
    void keepsCitedAnswersToParaphrases_AC_005_3_AC_012_1_BUG_614_BUG_641(
            String question, String source, String reply) {
        UUID project = UUID.randomUUID();
        var borrowing = new WikiPassage(UUID.randomUUID(), "Mượn máy chiếu", "Tạo yêu cầu Jira.", 0.82);
        var guide = new WikiPassage(UUID.randomUUID(), "Hỗ trợ", source, 0.77);
        when(wiki.nearestCompanyWide(vector, 0.7, 5)).thenReturn(List.of(borrowing, guide));
        when(llm.chat(any(), isNull())).thenReturn(reply);

        var response = projectService(project, true)
                .askForProject(project, null, Optional.empty(), new ChatbotQuestionRequest(question, List.of()));

        assertThat(response.outcome()).isEqualTo(Outcome.ANSWERED);
        assertThat(response.text()).isEqualTo(reply);
        assertThat(response.citations())
                .containsExactly(new WikiDocumentCitation(2, guide.wikiDocumentId(), guide.title()));
        verify(llm).chat(any(), isNull());
        verifyNoInteractions(conversations);
    }

    static Stream<Arguments> retrievalTextCases() {
        List<ChatbotTurnRequest> twoTurns = List.of(
                new ChatbotTurnRequest("first question", "first answer"),
                new ChatbotTurnRequest("  last question  ", "last answer"));
        List<ChatbotTurnRequest> longTurn = List.of(new ChatbotTurnRequest("earlier", "a".repeat(10001)));
        return Stream.of(
                Arguments.of(
                        "  lỗi VPN 809 khi kết nối  ",
                        List.of(),
                        "{\"category\":\"QUESTION\",\"query\":\"VPN connection error\"}",
                        "lỗi VPN 809 khi kết nối"),
                Arguments.of("  VPN question  ", List.of(), "prose", "VPN question"),
                Arguments.of("  VPN question  ", List.of(), "{", "VPN question"),
                Arguments.of(
                        "  VPN question  ",
                        List.of(),
                        "{\"category\":\"OTHER\",\"query\":\"ignored\"}",
                        "VPN question"),
                Arguments.of(
                        "  VPN question  ", List.of(), "{\"category\":\"QUESTION\",\"query\":\"  \"}", "VPN question"),
                Arguments.of("  new question  ", twoTurns, "prose", "last question\nnew question"),
                Arguments.of(
                        "  new question  ",
                        twoTurns,
                        "{\"category\":\"QUESTION\",\"query\":\"\"}",
                        "last question\nnew question"),
                Arguments.of("question", longTurn, "{\"category\":\"QUESTION\",\"query\":\"\"}", "earlier\nquestion"),
                Arguments.of(
                        "question",
                        twoTurns,
                        "{\"category\":\"QUESTION\",\"query\":\"rewritten query\"}",
                        "rewritten query"));
    }

    @ParameterizedTest
    @MethodSource("retrievalTextCases")
    void embedsFollowUpQueryOrFallback_AC_005_1_AC_007_1_AC_007_4_AC_009_5_AC_009_6_AC_013_2_BUG_331_BUG_373(
            String question, List<ChatbotTurnRequest> history, String classifierReply, String expectedEmbedded) {
        when(llm.chat(any(), notNull())).thenReturn(classifierReply);
        ChatbotAskRequest request =
                history.isEmpty() ? new ChatbotAskRequest(question, null) : inSession(question, history);
        UUID expectedSession = history.isEmpty() ? null : SESSION;

        var response = service.ask(USER, request);

        assertThat(response.outcome()).isEqualTo(Outcome.NO_SOURCE);
        assertThat(response.citations()).isEmpty();
        assertThat(response.chatSessionId()).isEqualTo(SESSION);
        verify(llm).chat(any(), notNull());
        verify(llm, never()).chat(any(), isNull());
        verify(embeddings).embed(List.of(expectedEmbedded));
        verifyNoMoreInteractions(embeddings);
        verify(solutions).nearest(vector, 0.7, 15);
        verify(wiki).nearest(USER, vector, 0.7, 5);
        ArgumentCaptor<ChatbotAnswer> saved = ArgumentCaptor.forClass(ChatbotAnswer.class);
        verify(answers).save(saved.capture());
        assertThat(saved.getValue().getQuestion()).isEqualTo(question.trim());
        assertThat(saved.getValue().getAnswerText()).isEmpty();
        verify(conversations)
                .record(
                        eq(USER.id()),
                        eq(expectedSession),
                        isNull(),
                        eq(ANSWER_ID),
                        eq(question.trim()),
                        eq("NO_SOURCE"),
                        eq(""),
                        any());
    }

    static Stream<Arguments> classifierFailureCases() {
        return Stream.of(
                Arguments.of("question", List.of(), new TimeoutException(), "question"),
                Arguments.of("question", List.of(), new IllegalStateException("unexpected response shape"), "question"),
                Arguments.of(
                        "  new question  ",
                        List.of(new ChatbotTurnRequest("  previous question  ", "earlier answer")),
                        new AiUnavailableException(),
                        "previous question\nnew question"));
    }

    @ParameterizedTest
    @MethodSource("classifierFailureCases")
    void classifierFailuresFailOpen_AC_009_6_AC_009_7_BUG_329_BUG_330(
            String question, List<ChatbotTurnRequest> history, Throwable failure, String expectedEmbedded) {
        withSolution();
        when(llm.chat(any(), notNull())).thenAnswer(invocation -> {
            throw failure;
        });
        when(llm.chat(any(), isNull())).thenReturn("Answer [1]");
        ChatbotAskRequest request =
                history.isEmpty() ? new ChatbotAskRequest(question, null) : inSession(question, history);

        var response = service.ask(USER, request);

        assertThat(response.outcome()).isEqualTo(Outcome.ANSWERED);
        verify(embeddings).embed(List.of(expectedEmbedded));
        verify(llm).chat(any(), notNull());
        verify(llm).chat(any(), isNull());
        verifyNoMoreInteractions(llm);
    }

    @Test
    @SuppressWarnings("unchecked")
    void answersFollowUpWithHistoryWithoutLeakingQueryOrContent_AC_005_10_AC_007_1_AC_007_4_AC_009_5(
            CapturedOutput output) {
        withSolution();
        when(llm.chat(any(), notNull()))
                .thenReturn("{\"category\":\"QUESTION\",\"query\":\"  private-rewritten-query  \"}");
        when(llm.chat(any(), isNull())).thenReturn("private-answer [1]");

        var response = service.ask(
                USER,
                inSession(
                        "  private-question  ",
                        List.of(
                                new ChatbotTurnRequest("first question", "first answer"),
                                new ChatbotTurnRequest("private-history", "private-turn-answer"))));

        verify(embeddings).embed(List.of("private-rewritten-query"));
        ArgumentCaptor<List<ChatMessage>> prompt = ArgumentCaptor.forClass(List.class);
        verify(llm).chat(prompt.capture(), isNull());
        assertThat(prompt.getValue()).hasSize(6);
        assertThat(prompt.getValue().get(1).content()).isEqualTo("<turn-question>first question</turn-question>");
        assertThat(prompt.getValue().get(2).content()).isEqualTo("<turn-answer>first answer</turn-answer>");
        assertThat(prompt.getValue().getLast().content()).contains("<question>private-question</question>");
        assertThat(prompt.getValue()).extracting(ChatMessage::content).allSatisfy(text -> assertThat(text)
                .doesNotContain("private-rewritten-query"));
        assertThat(response.outcome()).isEqualTo(Outcome.ANSWERED);
        assertThat(response.text()).isEqualTo("private-answer [1]");
        assertThat(response.toString()).doesNotContain("private-rewritten-query");
        ArgumentCaptor<ChatbotAnswer> saved = ArgumentCaptor.forClass(ChatbotAnswer.class);
        verify(answers).save(saved.capture());
        assertThat(saved.getValue().getQuestion()).isEqualTo("private-question");
        assertThat(saved.getValue().getAnswerText()).isEqualTo("private-answer [1]");
        assertThat(output.getAll())
                .doesNotContain(
                        "private-rewritten-query",
                        "private-question",
                        "private-history",
                        "private-turn-answer",
                        "private-answer",
                        "private-source");
    }

    static Stream<Arguments> titleCases() {
        String longTitle = "  Lỗi  VPN\\n809 " + "x".repeat(80);
        String expectedLong = ("Lỗi VPN 809 " + "x".repeat(80)).substring(0, 60);
        return Stream.of(
                Arguments.of(false, "  Lỗi  VPN\\n809  ", "Lỗi VPN 809"),
                Arguments.of(false, longTitle, expectedLong),
                Arguments.of(false, "   ", null),
                Arguments.of(true, "  Lỗi VPN 809  ", null));
    }

    @ParameterizedTest
    @MethodSource("titleCases")
    void returnsNormalizedTitleOnFirstQuestionOnly_AC_009_9_AC_013_1_BUG_359(
            boolean hasHistory, String rawTitle, String expectedTitle) {
        withSolution();
        when(llm.chat(any(), notNull()))
                .thenReturn("{\"category\":\"QUESTION\",\"query\":\"VPN\",\"title\":\"" + rawTitle + "\"}");
        when(llm.chat(any(), isNull())).thenReturn("Answer [1]");
        ChatbotAskRequest request = hasHistory
                ? inSession("còn lỗi 812?", List.of(new ChatbotTurnRequest("lỗi VPN 809", "a")))
                : new ChatbotAskRequest("lỗi VPN 809", null);
        UUID expectedSession = hasHistory ? SESSION : null;
        String expectedQuestion = hasHistory ? "còn lỗi 812?" : "lỗi VPN 809";

        var response = service.ask(USER, request);

        assertThat(response.title()).isEqualTo(expectedTitle);
        verify(conversations)
                .record(
                        eq(USER.id()),
                        eq(expectedSession),
                        eq(expectedTitle),
                        any(),
                        eq(expectedQuestion),
                        any(),
                        any(),
                        any());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "ASKED: stuck lift\nSOURCES: none",
                "ASKED: stuck lift\nSOURCES: none\nGọi máy lẻ 113 [1].",
                "ASKED: stuck lift SOURCES: none",
                "SOURCES: [none]. Gọi máy lẻ 113 [1]."
            })
    void refusesSourcesAboutAnotherProblemWithoutRetry_AC_005_13_BUG_641(String reply) {
        UUID document = UUID.randomUUID();
        when(wiki.nearest(USER, vector, 0.7, 5))
                .thenReturn(List.of(new WikiPassage(document, "Hỗ trợ mạng", "Gọi máy lẻ 113 khi mất mạng.", 0.9)));
        when(llm.chat(any(), isNull())).thenReturn(reply);

        var response =
                service.ask(USER, new ChatbotAskRequest("Thang máy tòa nhà bị kẹt giữa hai tầng thì gọi ai?", null));

        assertThat(response.outcome()).isEqualTo(Outcome.NO_SOURCE);
        assertThat(response.text()).isEmpty();
        assertThat(response.citations()).isEmpty();
        ArgumentCaptor<ChatbotAnswer> saved = ArgumentCaptor.forClass(ChatbotAnswer.class);
        verify(answers).save(saved.capture());
        assertThat(saved.getValue().getOutcome()).isEqualTo("NO_SOURCE");
        assertThat(saved.getValue().getAnswerText()).isEmpty();
        assertThat(saved.getValue().getSources()).containsExactly(new AnswerSource(1, "WIKI", document, 0.9, false));
        verify(llm).chat(any(), isNull());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "ASKED: computer cannot get online\nSOURCES: 1\nGọi máy lẻ 113 [1].",
                "ASKED: computer cannot get online\nSOURCES: [1] Gọi máy lẻ 113 [1].",
                "ASKED: NO_ANSWER is mentioned here\nSOURCES: 1\nGọi máy lẻ 113 [1].",
                "SOURCES: 1\nGọi máy lẻ 113 [1].",
                "Gọi máy lẻ 113 [1]."
            })
    void storesAndReturnsOnlyTheAnswerForRelatedSources_AC_005_13_BUG_641(String reply) {
        UUID document = UUID.randomUUID();
        when(wiki.nearest(USER, vector, 0.7, 5))
                .thenReturn(List.of(new WikiPassage(document, "Hỗ trợ mạng", "Gọi máy lẻ 113 khi mất mạng.", 0.9)));
        when(llm.chat(any(), isNull())).thenReturn(reply);

        var response =
                service.ask(USER, new ChatbotAskRequest("Máy tính của tôi không vào được mạng thì gọi ai?", null));

        assertThat(response.outcome()).isEqualTo(Outcome.ANSWERED);
        assertThat(response.text()).isEqualTo("Gọi máy lẻ 113 [1].").doesNotContain("ASKED:", "SOURCES:");
        assertThat(response.citations()).containsExactly(new WikiDocumentCitation(1, document, "Hỗ trợ mạng"));
        ArgumentCaptor<ChatbotAnswer> saved = ArgumentCaptor.forClass(ChatbotAnswer.class);
        verify(answers).save(saved.capture());
        assertThat(saved.getValue().getAnswerText()).isEqualTo(response.text()).doesNotContain("ASKED:", "SOURCES:");
        assertThat(saved.getValue().getSources()).containsExactly(new AnswerSource(1, "WIKI", document, 0.9, true));
        verify(conversations)
                .record(
                        eq(USER.id()),
                        isNull(),
                        isNull(),
                        eq(ANSWER_ID),
                        eq("Máy tính của tôi không vào được mạng thì gọi ai?"),
                        eq("ANSWERED"),
                        eq(response.text()),
                        eq(response.citations()));
        verify(llm).chat(any(), isNull());
    }

    static Stream<Arguments> relevanceRetryCases() {
        String uncited = "ASKED: VPN failure\nSOURCES: [1]\nReconnect the VPN.";
        String answered = "ASKED: VPN failure\nSOURCES: 1\nReconnect the VPN [1].";
        return Stream.of(
                Arguments.of(uncited, "ASKED: VPN failure\nSOURCES: none\nReconnect the VPN [1].", false),
                Arguments.of(uncited, answered, true),
                Arguments.of("ASKED: VPN failure\nSOURCES: [1]", answered, true),
                Arguments.of("SOURCES: [1][1]\nReconnect the VPN.", answered, true),
                Arguments.of("ASKED: VPN failure\nSOURCES:", answered, true),
                Arguments.of(uncited, "ASKED: VPN failure\nSOURCES: 1\nReconnect the VPN.", false));
    }

    @ParameterizedTest
    @MethodSource("relevanceRetryCases")
    @SuppressWarnings("unchecked")
    void readsRelevanceLinesOnRetryAndSendsTheRawFirstReply_AC_005_13_BUG_641(
            String firstReply, String secondReply, boolean answered) {
        UUID document = UUID.randomUUID();
        when(wiki.nearest(USER, vector, 0.7, 5))
                .thenReturn(List.of(new WikiPassage(document, "VPN guide", "Reconnect the VPN.", 0.9)));
        when(llm.chat(any(), isNull())).thenReturn(firstReply, secondReply);

        var response = service.ask(USER, new ChatbotAskRequest("How do I fix the VPN?", null));

        assertThat(response.outcome()).isEqualTo(answered ? Outcome.ANSWERED : Outcome.NO_SOURCE);
        assertThat(response.text()).isEqualTo(answered ? "Reconnect the VPN [1]." : "");
        if (answered) {
            assertThat(response.citations()).containsExactly(new WikiDocumentCitation(1, document, "VPN guide"));
        } else {
            assertThat(response.citations()).isEmpty();
        }
        ArgumentCaptor<ChatbotAnswer> saved = ArgumentCaptor.forClass(ChatbotAnswer.class);
        verify(answers).save(saved.capture());
        assertThat(saved.getValue().getAnswerText()).isEqualTo(response.text()).doesNotContain("ASKED:", "SOURCES:");
        assertThat(saved.getValue().getSources()).containsExactly(new AnswerSource(1, "WIKI", document, 0.9, answered));
        ArgumentCaptor<List<ChatMessage>> prompts = ArgumentCaptor.forClass(List.class);
        verify(llm, times(2)).chat(prompts.capture(), isNull());
        var retry = prompts.getAllValues().get(1);
        assertThat(retry.get(retry.size() - 2)).isEqualTo(new ChatMessage(Role.ASSISTANT, firstReply));
        assertThat(retry.getLast().content()).contains("ASKED:", "SOURCES:");
    }

    static Stream<Arguments> markerNormalizationCases() {
        return Stream.of(
                Arguments.of("Map the drive again [1, 2].", "Map the drive again [1][2].", List.of(1, 2)),
                Arguments.of("Restart [7] the service [1].", "Restart the service [1].", List.of(1)));
    }

    @ParameterizedTest
    @MethodSource("markerNormalizationCases")
    void normalizesGroupAndUnknownMarkers_AC_006_2_AC_006_8_BUG_348(
            String rawReply, String expectedText, List<Integer> expectedNumbers) {
        when(solutions.nearest(any(), anyDouble(), anyInt()))
                .thenReturn(List.of(
                        new RetrievedSolution(
                                ticketId("first"),
                                "first",
                                "cause of first",
                                "Map the drive again. Restart the service.",
                                null,
                                "scope",
                                "PUBLISHED",
                                0.95),
                        solution("second", 0.9)));
        when(llm.chat(any(), isNull())).thenReturn(rawReply);

        var response = service.ask(USER, newAsk());

        assertThat(response.outcome()).isEqualTo(Outcome.ANSWERED);
        assertThat(response.text()).isEqualTo(expectedText);
        assertThat(response.citations()).extracting(ChatbotCitation::number).containsExactlyElementsOf(expectedNumbers);
        ArgumentCaptor<ChatbotAnswer> saved = ArgumentCaptor.forClass(ChatbotAnswer.class);
        verify(answers).save(saved.capture());
        assertThat(saved.getValue().getAnswerText()).isEqualTo(expectedText);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Reconnect the VPN.", "[1]", " [1] ", "[1].", "[1]\n[1]", "[1][1]!"})
    @SuppressWarnings("unchecked")
    void retriesUncitedOrMarkerOnlyReplyAndAnswers_AC_005_5_AC_014_1_BUG_246_BUG_364(String firstReply) {
        when(solutions.nearest(any(), anyDouble(), anyInt()))
                .thenReturn(List.of(new RetrievedSolution(
                        ticketId("private-source"),
                        "private-source",
                        "cause of private-source",
                        "Use the VPN web portal.",
                        null,
                        "scope",
                        "PUBLISHED",
                        0.9)));
        when(llm.chat(any(), isNull())).thenReturn(firstReply, "Use the VPN web portal [1].");

        var response = service.ask(USER, followUp());

        assertThat(response.outcome()).isEqualTo(Outcome.ANSWERED);
        assertThat(response.text()).isEqualTo("Use the VPN web portal [1].");
        assertThat(response.citations()).singleElement().isInstanceOfSatisfying(TicketSolutionCitation.class, cited -> {
            assertThat(cited.number()).isEqualTo(1);
            assertThat(cited.solution().symptoms()).isEqualTo("private-source");
        });
        ArgumentCaptor<List<ChatMessage>> prompt = ArgumentCaptor.forClass(List.class);
        verify(llm, times(2)).chat(prompt.capture(), isNull());
        var firstMessages = prompt.getAllValues().getFirst();
        var retryMessages = prompt.getValue();
        assertThat(retryMessages)
                .hasSize(firstMessages.size() + 2)
                .startsWith(firstMessages.toArray(ChatMessage[]::new));
        assertThat(retryMessages.get(firstMessages.size())).isEqualTo(new ChatMessage(Role.ASSISTANT, firstReply));
        assertThat(retryMessages.getLast().role()).isEqualTo(Role.USER);
        assertThat(retryMessages.getLast().content())
                .contains("in words", "numbered sources", "cite each source you use as [n]", "reply exactly NO_ANSWER");
        ArgumentCaptor<ChatbotAnswer> saved = ArgumentCaptor.forClass(ChatbotAnswer.class);
        verify(answers).save(saved.capture());
        assertThat(saved.getValue().getSources())
                .containsExactly(new AnswerSource(1, "TICKET", ticketId("private-source"), 0.9, true));
    }

    @ParameterizedTest
    @CsvSource({
        "No citation,No citation,2",
        "Unknown [9],Unknown [9],2",
        "[01] [ 1 ] [0] [n=1],[01] [ 1 ] [0] [n=1],2",
        "[100],[100],2",
        "[1],[1].,2",
        "Reconnect the VPN.,The sources do not answer the question.,2",
        "Reconnect the VPN.,NO_ANSWER [1],2",
        "NO_ANSWER,'',1",
        "' NO_ANSWER.','',1",
        "NO_ANSWER [1][2],'',1"
    })
    void answersNoSourceWhenReplyFailsCitationRules_AC_005_5_AC_014_1_BUG_246_BUG_364_BUG_421(
            String firstReply, String secondReply, int expectedChatCalls) {
        withSolution();
        when(llm.chat(any(), isNull())).thenReturn(firstReply, secondReply);

        var response =
                service.ask(USER, inSession("question", List.of(new ChatbotTurnRequest("old question", "Old [9]"))));

        assertThat(response.outcome()).isEqualTo(Outcome.NO_SOURCE);
        assertThat(response.text()).isEmpty();
        assertThat(response.citations()).isEmpty();
        verify(llm, times(expectedChatCalls)).chat(any(), isNull());
        ArgumentCaptor<ChatbotAnswer> saved = ArgumentCaptor.forClass(ChatbotAnswer.class);
        verify(answers).save(saved.capture());
        assertThat(saved.getValue().getSources())
                .containsExactly(new AnswerSource(1, "TICKET", ticketId("private-source"), 0.9, false));
    }

    @Test
    void answersNoSourceWithoutChat_AC_005_4_AC_014_2() {
        when(solutions.nearest(any(), anyDouble(), anyInt())).thenReturn(List.of());
        when(wiki.nearest(any(), any(), anyDouble(), anyInt())).thenReturn(List.of());

        var response = service.ask(USER, newAsk());

        assertThat(response.outcome()).isEqualTo(Outcome.NO_SOURCE);
        assertThat(response.text()).isEmpty();
        assertThat(response.citations()).isEmpty();
        assertThat(response.answerId()).isEqualTo(ANSWER_ID);
        verify(llm, never()).chat(any(), isNull());
        ArgumentCaptor<ChatbotAnswer> saved = ArgumentCaptor.forClass(ChatbotAnswer.class);
        verify(answers).save(saved.capture());
        assertThat(saved.getValue().getOutcome()).isEqualTo("NO_SOURCE");
        assertThat(saved.getValue().getAnswerText()).isEmpty();
        assertThat(saved.getValue().getSources()).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(AiFailurePoint.class)
    void answers503AndStoresNothingWhenAiFails_AC_005_7_AC_013_3_AC_014_5_AC_018_4_BUG_246(AiFailurePoint point) {
        switch (point) {
            case EMBEDDING -> when(embeddings.embed(any())).thenThrow(new AiUnavailableException());
            case FIRST_CHAT -> {
                withSolution();
                when(llm.chat(any(), isNull())).thenThrow(new IllegalStateException("provider down"));
            }
            case RETRY_CHAT -> {
                withSolution();
                when(llm.chat(any(), isNull()))
                        .thenReturn("Reconnect the VPN.")
                        .thenThrow(new IllegalStateException("provider down"));
            }
            case EXECUTOR_REJECTED ->
                service = serviceWithExecutor(command -> {
                    throw new RejectedExecutionException("queue full");
                });
        }

        assertThatThrownBy(() -> service.ask(USER, newAsk()))
                .isInstanceOf(AiUnavailableException.class)
                .hasMessage("MSG06")
                .hasNoCause();
        verify(embeddings, times(point.embedCalls)).embed(any());
        verify(solutions, times(point.searchCalls)).nearest(any(), anyDouble(), anyInt());
        verify(wiki, times(point.searchCalls)).nearest(any(), any(), anyDouble(), anyInt());
        verify(llm, times(point.chatCalls)).chat(any(), isNull());
        verifyNoInteractions(answers, conversations, events);
    }

    @ParameterizedTest
    @EnumSource(AskTimeoutCase.class)
    @Timeout(value = 10, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void timesOutWhenAskDeadlineExpires_AC_005_7(AskTimeoutCase scenario) {
        service = service(scenario.timeout, 5);
        CountDownLatch stalled = new CountDownLatch(1);
        AtomicBoolean entered = new AtomicBoolean();
        switch (scenario) {
            case STALLED_EMBEDDING ->
                when(embeddings.embed(any())).thenAnswer(invocation -> {
                    entered.set(true);
                    stalled.await();
                    return List.of(vector);
                });
            case STALLED_CHAT -> {
                withSolution();
                when(llm.chat(any(), isNull())).thenAnswer(invocation -> {
                    entered.set(true);
                    stalled.await();
                    return "Late [1]";
                });
            }
            case COMBINED_STEPS -> {
                withSolution();
                when(embeddings.embed(any())).thenAnswer(invocation -> {
                    Thread.sleep(1500);
                    return List.of(vector);
                });
                when(llm.chat(any(), isNull())).thenAnswer(invocation -> {
                    entered.set(true);
                    stalled.await();
                    return "Late [1]";
                });
            }
        }

        long started = System.nanoTime();
        try {
            assertThatThrownBy(() -> service.ask(USER, newAsk()))
                    .isInstanceOfSatisfying(
                            AiUnavailableException.class,
                            error -> assertThat(error.getStatus().value()).isEqualTo(503))
                    .hasMessage("MSG06")
                    .hasNoCause();
            // A fresh 2 s per AI call would end the combined case only after 3.5 s.
            assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofMillis(3200));
            assertThat(entered.get()).isTrue();
            verify(embeddings).embed(any());
            verify(llm, times(scenario.chatCalls)).chat(any(), isNull());
            verifyNoInteractions(answers, conversations, events);
        } finally {
            stalled.countDown();
        }
    }

    @ParameterizedTest
    @EnumSource(SlowPersistence.class)
    void timesOutAndRollsBackSlowPersistence_BUG_165(SlowPersistence slowStep) {
        service = service(Duration.ofMillis(500), 5);
        if (slowStep == SlowPersistence.SAVE) {
            doAnswer(invocation -> {
                        Thread.sleep(600);
                        ChatbotAnswer answer = invocation.getArgument(0);
                        ReflectionTestUtils.setField(answer, "id", ANSWER_ID);
                        return answer;
                    })
                    .when(answers)
                    .save(any());
        } else {
            doAnswer(invocation -> {
                        Thread.sleep(600);
                        return null;
                    })
                    .when(answers)
                    .flush();
        }

        assertThatThrownBy(() -> service.ask(USER, new ChatbotAskRequest("hi", null)))
                .isInstanceOf(AiUnavailableException.class)
                .hasMessage("MSG06")
                .hasNoCause();
        verify(answers).save(any());
        verify(answers, times(slowStep.flushCalls)).flush();
        verify(transactions).rollback(any());
        verify(transactions, never()).commit(any());
    }

    static Stream<Arguments> projectAskerCases() {
        return Stream.of(Arguments.of(Optional.empty(), 1, 0), Arguments.of(Optional.of(USER), 0, 1));
    }

    @ParameterizedTest
    @MethodSource("projectAskerCases")
    void answersForProjectWithoutUserOrLogLeak_AC_012_1_AC_012_2_AC_012_6_AC_014_1(
            Optional<TSolveUser> reader, int companyWideCalls, int userWikiCalls, CapturedOutput output) {
        UUID project = UUID.randomUUID();
        UUID ticket = UUID.randomUUID();
        UUID document = UUID.randomUUID();
        var projectService = projectService(project, true);
        when(solutions.nearestInProjectDepartment(project, vector, 0.7, 15))
                .thenReturn(List.of(new RetrievedTicketSolution(
                        ticket, "private-ticket-symptoms", "cause", "steps", " ", "scope", "DEPARTMENT", 0.9)));
        var passage = new WikiPassage(document, "private-wiki-title", "private-wiki-passage", 0.8);
        when(wiki.nearestCompanyWide(vector, 0.7, 5)).thenReturn(List.of(passage));
        when(wiki.nearest(USER, vector, 0.7, 5)).thenReturn(List.of(passage));
        when(llm.chat(any(), isNull())).thenReturn("private-answer [1] [2]");

        var response = projectService.askForProject(
                project,
                null,
                reader,
                new ChatbotQuestionRequest(
                        "private-question", List.of(new ChatbotTurnRequest("private-history", "private-turn-answer"))));

        assertThat(response.outcome()).isEqualTo(Outcome.ANSWERED);
        assertThat(response.text()).isEqualTo("private-answer [1] [2]");
        assertThat(response.chatSessionId()).isNull();
        assertThat(response.citations()).hasSize(2);
        assertThat(response.citations().get(0)).isInstanceOf(TicketSolutionCitation.class);
        assertThat(response.citations().get(1)).isInstanceOf(WikiDocumentCitation.class);
        verify(solutions, never()).nearest(any(), anyDouble(), anyInt());
        verify(wiki, times(companyWideCalls)).nearestCompanyWide(vector, 0.7, 5);
        verify(wiki, times(userWikiCalls)).nearest(USER, vector, 0.7, 5);
        verifyNoInteractions(conversations);
        ArgumentCaptor<ChatbotAnswer> saved = ArgumentCaptor.forClass(ChatbotAnswer.class);
        verify(answers).save(saved.capture());
        assertThat(saved.getValue().getUserId()).isNull();
        assertThat(saved.getValue().getSource()).isEqualTo(ChatbotAnswer.JIRA_APP);
        assertThat(saved.getValue().getProjectId()).isEqualTo(project);
        assertThat(saved.getValue().getQuestion()).isEqualTo("private-question");
        assertThat(saved.getValue().getSources())
                .containsExactly(
                        new AnswerSource(1, "TICKET", ticket, 0.9, true),
                        new AnswerSource(2, "WIKI", document, 0.8, true));
        assertThat(output.getAll())
                .doesNotContain(
                        "private-question",
                        "private-history",
                        "private-turn-answer",
                        "private-answer",
                        "private-ticket-symptoms",
                        "private-wiki-title",
                        "private-wiki-passage");
    }

    @ParameterizedTest
    @EnumSource(InactiveProjectCase.class)
    void refusesInactiveOrUnwiredProjectBeforeAi_AC_012_4(InactiveProjectCase scenario) {
        UUID project = UUID.randomUUID();
        var targetService =
                switch (scenario) {
                    case INACTIVE, NULL_PROJECT_ID -> projectService(project, false);
                    case NO_PROJECT_ACCESS -> service;
                };
        UUID requestedProject = scenario == InactiveProjectCase.NULL_PROJECT_ID ? null : project;

        assertThatThrownBy(() -> targetService.askForProject(requestedProject, null, Optional.empty(), question()))
                .isInstanceOf(ChatbotProjectNotActiveException.class)
                .hasMessage("MSG08");
        verifyNoInteractions(embeddings, llm, solutions, wiki, answers);
    }

    @ParameterizedTest
    @EnumSource(ProjectAiFailure.class)
    void answers503AndStoresNothingForAProject_AC_012_6(ProjectAiFailure failure) {
        UUID project = UUID.randomUUID();
        var projectService = projectService(project, true);
        if (failure == ProjectAiFailure.EMBEDDING) {
            when(embeddings.embed(any())).thenThrow(new AiUnavailableException());
        } else {
            when(wiki.nearestCompanyWide(vector, 0.7, 5))
                    .thenReturn(List.of(new WikiPassage(UUID.randomUUID(), "VPN guide", "Reconnect", 0.8)));
            when(llm.chat(any(), isNull())).thenThrow(new AiUnavailableException());
        }

        assertThatThrownBy(() -> projectService.askForProject(project, null, Optional.empty(), question()))
                .hasMessage("MSG06")
                .isInstanceOfSatisfying(
                        AiUnavailableException.class,
                        error -> assertThat(error.getStatus().value()).isEqualTo(503));
        verifyNoInteractions(answers);
        verify(embeddings).embed(any());
        verify(solutions, times(failure.wikiCalls)).nearestInProjectDepartment(project, vector, 0.7, 15);
        verify(wiki, times(failure.wikiCalls)).nearestCompanyWide(vector, 0.7, 5);
        verify(llm, times(failure.chatCalls)).chat(any(), isNull());
    }

    @Test
    void failsWhenProjectCitationsCannotBeSerialized() throws Exception {
        UUID project = UUID.randomUUID();
        ProjectAccess projects = mock(ProjectAccess.class);
        when(projects.isActive(project)).thenReturn(true);
        ObjectMapper brokenJson = mock(ObjectMapper.class);
        ObjectWriter brokenWriter = mock(ObjectWriter.class);
        when(brokenWriter.writeValueAsString(any())).thenThrow(new JsonProcessingException("broken") {});
        when(brokenJson.writerFor(ArgumentMatchers.<TypeReference<?>>any())).thenReturn(brokenWriter);
        var projectService = new ChatbotAnswerServiceImpl(
                embeddings,
                llm,
                solutions,
                wiki,
                new ChatbotRetrieval(),
                answers,
                conversations,
                transactions,
                brokenJson,
                executor,
                0.7,
                5,
                Duration.ofSeconds(2),
                projects,
                Clock.fixed(NOW, ZoneOffset.UTC),
                events);

        assertThatThrownBy(() -> projectService.askForProject(
                        project, null, Optional.empty(), new ChatbotQuestionRequest("hi", List.of())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Citations could not be stored")
                .hasCauseInstanceOf(JsonProcessingException.class);
        verify(transactions).rollback(any());
        verify(transactions, never()).commit(any());
    }

    @Test
    void ratesProjectAnswerWithoutPublishing_AC_012_7_AC_018_4() {
        UUID project = UUID.randomUUID();
        UUID answer = UUID.randomUUID();
        var projectService = projectService(project, true);
        when(answers.updateProjectRating(answer, project, ChatbotRating.HELPFUL, NOW))
                .thenReturn(1);

        projectService.rateForProject(project, answer, ChatbotRating.HELPFUL);

        verify(answers).updateProjectRating(answer, project, ChatbotRating.HELPFUL, NOW);
        verifyNoInteractions(events);
    }

    static Stream<Arguments> invalidProjectRatings() {
        UUID project = UUID.randomUUID();
        UUID answer = UUID.randomUUID();
        return Stream.of(
                Arguments.of(null, answer, ChatbotRating.HELPFUL),
                Arguments.of(project, null, ChatbotRating.HELPFUL),
                Arguments.of(project, answer, null),
                Arguments.of(project, answer, ChatbotRating.NOT_HELPFUL));
    }

    @ParameterizedTest
    @MethodSource("invalidProjectRatings")
    void rejectsMissingOrUnknownProjectRating_AC_012_7(UUID projectId, UUID answerId, ChatbotRating rating) {
        when(answers.updateProjectRating(any(), any(), any(), any())).thenReturn(0);

        assertThatThrownBy(() -> service.rateForProject(projectId, answerId, rating))
                .isInstanceOf(ChatbotAnswerNotFoundException.class)
                .hasMessage("MSG04");
        if (projectId == null || answerId == null || rating == null) {
            verifyNoInteractions(answers);
        } else {
            verify(answers).updateProjectRating(answerId, projectId, rating, NOW);
        }
        verifyNoInteractions(events);
    }

    @Test
    void refusesAnUnknownConversationBeforeAnyAiCall_AC_013_4() {
        when(conversations.history(USER.id(), "not-mine")).thenThrow(new ChatbotConversationNotFoundException());

        assertThatThrownBy(() -> service.ask(USER, new ChatbotAskRequest("question", "not-mine")))
                .isInstanceOf(ChatbotConversationNotFoundException.class)
                .hasMessage("MSG04");
        verifyNoInteractions(llm, embeddings, solutions, wiki, answers, transactions);
        verify(conversations, never()).record(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void responseHasNoSources_AC_014_3() {
        assertThat(Arrays.stream(ChatbotAnswerResponse.class.getRecordComponents())
                        .map(RecordComponent::getName))
                .doesNotContain("sources");
        assertThat(Arrays.stream(AnswerSource.class.getRecordComponents()).map(RecordComponent::getName))
                .containsExactly("n", "kind", "id", "similarity", "cited");
        assertThat(Arrays.stream(TicketSolutionCitation.class.getRecordComponents())
                        .map(RecordComponent::getName))
                .doesNotContain("id", "ticketId");
    }

    @ParameterizedTest
    @CsvSource({"WEB,false", "WEB,true", "JIRA_APP,false", "JIRA_APP,true"})
    void publishesKnowledgeGapEventWithoutADepartmentForNoSource_AC_018_1_AC_018_2_AC_018_3_AC_018_6(
            Source source, boolean modelDeclines, CapturedOutput output) {
        boolean web = source == Source.WEB;
        UUID project = UUID.randomUUID();
        vector[0] = 0.82531984f;
        if (modelDeclines) {
            withSolution();
            when(solutions.nearestInProjectDepartment(project, vector, 0.7, 15))
                    .thenReturn(List.of(new RetrievedTicketSolution(
                            UUID.randomUUID(), null, "cause", "steps", null, null, "DEPARTMENT", 0.9)));
            when(llm.chat(any(), isNull())).thenReturn("NO_ANSWER");
        }
        var saved = new AtomicReference<ChatbotAnswer>();
        doAnswer(call -> {
                    ChatbotAnswer answer = call.getArgument(0);
                    ReflectionTestUtils.setField(answer, "id", ANSWER_ID);
                    saved.set(answer);
                    return answer;
                })
                .when(answers)
                .save(any());
        doAnswer(call -> {
                    ReflectionTestUtils.setField(saved.get(), "createdAt", CREATED_AT);
                    return null;
                })
                .when(answers)
                .flush();
        String padded = "  VPN drops with error 52  ";

        var response = web
                ? service.ask(USER, new ChatbotAskRequest(padded, null))
                : projectService(project, true)
                        .askForProject(project, null, Optional.of(USER), new ChatbotQuestionRequest(padded, List.of()));

        assertThat(response.outcome()).isEqualTo(Outcome.NO_SOURCE);
        var eventCaptor = ArgumentCaptor.forClass(ChatbotKnowledgeGapEvent.class);
        var order = inOrder(answers, events, transactions);
        order.verify(answers).save(any());
        order.verify(answers).flush();
        order.verify(events).publishEvent(eventCaptor.capture());
        order.verify(transactions).commit(any());
        verify(conversations, times(web ? 1 : 0)).record(any(), any(), any(), any(), any(), any(), any(), any());

        var event = eventCaptor.getValue();
        verifyNoMoreInteractions(events);
        assertThat(event.answerId()).isEqualTo(response.answerId()).isEqualTo(ANSWER_ID);
        assertThat(event.question())
                .isEqualTo("VPN drops with error 52")
                .isEqualTo(saved.get().getQuestion());
        assertThat(event.queryVector()).containsExactly(vector);
        assertThat(event.departmentIds()).isEmpty();
        assertThat(event.projectId()).isEqualTo(web ? null : project);
        assertThat(event.source()).isEqualTo(source);
        assertThat(event.occurredAt()).isEqualTo(CREATED_AT);
        assertThat(ChatbotKnowledgeGapEvent.class.getRecordComponents())
                .extracting(RecordComponent::getName)
                .containsExactly(
                        "answerId", "question", "queryVector", "departmentIds", "projectId", "source", "occurredAt");
        assertThat(output.getAll()).doesNotContain("VPN drops with error 52", Float.toString(vector[0]));
        assertThat(event.toString())
                .doesNotContain("VPN drops with error 52", Float.toString(vector[0]), vector.toString());
    }

    @Test
    void publishesNoEventWhenConversationWriteFails_AC_018_4() {
        when(conversations.record(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenThrow(new ChatbotConversationNotFoundException());

        assertThatThrownBy(() -> service.ask(USER, newAsk())).isInstanceOf(ChatbotConversationNotFoundException.class);

        verify(answers).flush();
        verify(transactions).rollback(any());
        verifyNoInteractions(events);
    }

    private ChatbotAnswerServiceImpl projectService(UUID activeProject, boolean active) {
        ProjectAccess projects = mock(ProjectAccess.class);
        when(projects.isActive(activeProject)).thenReturn(active);
        return new ChatbotAnswerServiceImpl(
                embeddings,
                llm,
                solutions,
                wiki,
                new ChatbotRetrieval(),
                answers,
                conversations,
                transactions,
                new ObjectMapper(),
                executor,
                0.7,
                5,
                Duration.ofSeconds(2),
                projects,
                Clock.fixed(NOW, ZoneOffset.UTC),
                events);
    }

    private ChatbotAnswerServiceImpl service(Duration timeout, int limit) {
        return new ChatbotAnswerServiceImpl(
                embeddings,
                llm,
                solutions,
                wiki,
                new ChatbotRetrieval(),
                answers,
                conversations,
                transactions,
                new ObjectMapper(),
                executor,
                0.7,
                limit,
                timeout,
                null,
                Clock.fixed(NOW, ZoneOffset.UTC),
                events);
    }

    private ChatbotAnswerServiceImpl serviceWithExecutor(Executor customExecutor) {
        return new ChatbotAnswerServiceImpl(
                embeddings,
                llm,
                solutions,
                wiki,
                new ChatbotRetrieval(),
                answers,
                conversations,
                transactions,
                new ObjectMapper(),
                customExecutor,
                0.7,
                5,
                Duration.ofSeconds(2),
                null,
                Clock.fixed(NOW, ZoneOffset.UTC),
                events);
    }

    private void withSolution() {
        when(embeddings.embed(any())).thenReturn(List.of(vector));
        when(solutions.nearest(any(), anyDouble(), anyInt())).thenReturn(List.of(solution("private-source", 0.9)));
    }

    private void withPrinterSolutions() {
        var blank = new RetrievedSolution(
                ticketId("blank"),
                "In ra trang trắng",
                "Hết mực",
                "Kiểm tra giấy. Thay mực.",
                "In sang máy tầng 4",
                null,
                "PUBLISHED",
                0.9);
        var general = new RetrievedSolution(
                ticketId("general"), "Máy in tầng 5", "Kẹt giấy", "Kiểm tra giấy.", null, null, "PUBLISHED", 0.88);
        when(solutions.nearest(vector, 0.7, 15)).thenReturn(List.of(blank, general));
    }

    private static RetrievedSolution solution(String symptoms, double similarity) {
        return new RetrievedSolution(
                ticketId(symptoms), symptoms, "cause of " + symptoms, "steps", null, "scope", "PUBLISHED", similarity);
    }

    private static UUID ticketId(String symptoms) {
        return UUID.nameUUIDFromBytes(symptoms.getBytes(StandardCharsets.UTF_8));
    }

    private static ChatbotQuestionRequest question() {
        return new ChatbotQuestionRequest("question", List.of());
    }

    private ChatbotAskRequest followUp() {
        return inSession("question", List.of(new ChatbotTurnRequest("earlier", "earlier answer")));
    }

    private static ChatbotAskRequest newAsk() {
        return new ChatbotAskRequest("question", null);
    }

    /** A question in the user's conversation SESSION, whose stored turns are these. */
    private ChatbotAskRequest inSession(String question, List<ChatbotTurnRequest> turns) {
        when(conversations.history(USER.id(), SESSION.toString())).thenReturn(turns);
        return new ChatbotAskRequest(question, SESSION.toString());
    }
}

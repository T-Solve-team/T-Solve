package vn.tsolve.chatbot.eval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentMatchers;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;
import vn.tsolve.ai.client.EmbeddingClient;
import vn.tsolve.ai.client.LlmClient;
import vn.tsolve.chatbot.answer.service.ChatbotRetrieval;
import vn.tsolve.chatbot.source.service.WikiSources;
import vn.tsolve.chatbot.source.service.WikiSources.WikiPassage;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.identity.account.service.AccountLookupService;
import vn.tsolve.search.retrieval.dto.RetrievedSolution;
import vn.tsolve.search.retrieval.service.SolutionRetrieval;

class RagEvalRunnerTest {
    private static final UUID WORKSPACE_ID = new UUID(0, 1);
    private static final UUID USER_ID = new UUID(0, 2);
    private static final UUID TICKET_ID = new UUID(0, 3);
    private static final UUID DOCUMENT_ID = new UUID(0, 4);
    private static final TSolveUser USER = new TSolveUser(USER_ID, "fake@example.invalid", "Test", Set.of());
    private static final String QUESTION = "  How do I fix error XYZ?  ";
    private static final float[] VECTOR = {1f, 0f};

    /** A failure that happens while the runner is working; the log names the operator-facing reason only. */
    enum Failure {
        UNKNOWN_USER("user is unknown or inactive", false, true, 0),
        UNKNOWN_WORKSPACE("Workspace is unknown", true, true, 0),
        UNEXPECTED_ERROR("unexpected evaluation error", true, true, 0),
        EMBEDDING("line 1: embedding failed", false, false, 1),
        SECOND_LINE_EMBEDDING("line 3: embedding failed", false, false, 2),
        TICKET_SEARCH("line 1: source retrieval failed", false, false, 1),
        WIKI_SEARCH("line 1: source retrieval failed", false, false, 1),
        UNWRITABLE_REPORT("could not write the report", false, false, 1);

        final String message;
        final boolean beforeAccounts;
        final boolean beforeAi;
        final int embedCalls;

        Failure(String message, boolean beforeAccounts, boolean beforeAi, int embedCalls) {
            this.message = message;
            this.beforeAccounts = beforeAccounts;
            this.beforeAi = beforeAi;
            this.embedCalls = embedCalls;
        }
    }

    @TempDir
    Path directory;

    private final EmbeddingClient embeddings = mock(EmbeddingClient.class);
    private final SolutionRetrieval solutions = mock(SolutionRetrieval.class);
    private final WikiSources wiki = mock(WikiSources.class);
    private final AccountLookupService accounts = mock(AccountLookupService.class);
    private final TenantContext tenants = mock(TenantContext.class);
    private final LlmClient llm = mock(LlmClient.class);
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void retrievesAsFirstWebQuestion_AC_015_1() throws Exception {
        writeGold(DOCUMENT_ID, "WIKI");
        bindWorkspace(Optional.of(USER));
        when(embeddings.embed(List.of(QUESTION.trim()))).thenReturn(List.of(VECTOR));
        when(solutions.nearest(VECTOR, 0, 10))
                .thenReturn(List.of(new RetrievedSolution(
                        TICKET_ID, "Symptoms", "Root cause", "Steps", null, "Scope", "PUBLISHED", 0.65)));
        when(wiki.nearest(USER, VECTOR, 0, 10))
                .thenReturn(List.of(new WikiPassage(DOCUMENT_ID, "Title", "Passage", 0.6)));

        assertThat(run(settings())).isZero();

        var order = inOrder(tenants, accounts, embeddings, solutions, wiki);
        order.verify(tenants).runIn(eq(WORKSPACE_ID), ArgumentMatchers.<Supplier<?>>any());
        order.verify(accounts).findActive(USER_ID);
        order.verify(embeddings).embed(List.of(QUESTION.trim()));
        order.verify(solutions).nearest(VECTOR, 0, 10);
        order.verify(wiki).nearest(USER, VECTOR, 0, 10);
        String output = Files.readString(reportPath());
        var report = json.readTree(output);
        assertThat(report.path("minSimilarity").doubleValue()).isEqualTo(0.65);
        assertThat(report.path("sourceLimit").intValue()).isEqualTo(5);
        assertThat(report.path("k").intValue()).isEqualTo(10);
        assertThat(report.at("/lines/0/rank").intValue()).isEqualTo(2);
        assertThat(report.at("/lines/0/similarity").doubleValue()).isEqualTo(0.6);
        assertThat(report.at("/overall/recall").doubleValue()).isZero();
        assertThat(output.lines().count()).isGreaterThan(1);
    }

    @Test
    void reportsExpectedSourceOutsideTheSimilarityMargin_AC_015_1_BUG_614() throws Exception {
        writeGold(DOCUMENT_ID, "WIKI");
        bindEmbedding();
        when(solutions.nearest(VECTOR, 0, 10))
                .thenReturn(List.of(new RetrievedSolution(
                        TICKET_ID, "Symptoms", "Root cause", "Steps", null, "Scope", "PUBLISHED", 0.9)));
        when(wiki.nearest(USER, VECTOR, 0, 10))
                .thenReturn(List.of(new WikiPassage(DOCUMENT_ID, "Title", "Passage", 0.5)));

        assertThat(run(settings().withProperty("CHATBOT_MIN_SIMILARITY", "0.5")))
                .isZero();

        var report = json.readTree(Files.readString(reportPath()));
        assertThat(report.at("/lines/0/rank").intValue()).isEqualTo(2);
        assertThat(report.at("/lines/0/similarity").doubleValue()).isEqualTo(0.5);
        assertThat(report.at("/lines/0/topSimilarity").doubleValue()).isEqualTo(0.9);
        assertThat(report.at("/overall/recall").doubleValue()).isEqualTo(1);
    }

    @ParameterizedTest
    @EnumSource(Failure.class)
    void failsWithTheOperatorReasonOnlyAndWritesNoReport_AC_015_5_AC_015_6(Failure failure) throws Exception {
        writeGold(TICKET_ID, "TICKET");
        var settings = settings();
        arrange(failure, settings);

        var outcome = runLogged(settings);

        assertThat(outcome.exit()).isEqualTo(1);
        assertThat(reportPath()).doesNotExist();
        assertThat(outcome.logs()).singleElement().satisfies(event -> {
            assertThat(event.getFormattedMessage()).isEqualTo("rag-eval failed: " + failure.message);
            assertThat(event.getThrowableProxy()).isNull();
        });
        verifyNoInteractions(llm);
        if (failure.beforeAccounts) {
            verifyNoInteractions(accounts);
        }
        if (failure.beforeAi) {
            verifyNoInteractions(embeddings, solutions, wiki);
        } else {
            verify(embeddings, times(failure.embedCalls)).embed(any());
        }
    }

    static Stream<Arguments> invalidInputs() {
        return Stream.of(
                Arguments.of("missing gold file", Map.of(), "MISSING", "gold file is missing or unreadable"),
                Arguments.of("malformed gold line", Map.of(), "MALFORMED", "line 3: invalid JSON"),
                Arguments.of(
                        "K below the source limit",
                        Map.of("RAG_EVAL_K", "4"),
                        "VALID",
                        "RAG_EVAL_K must be at least CHATBOT_SOURCE_LIMIT"),
                Arguments.of(
                        "source limit zero",
                        Map.of("CHATBOT_SOURCE_LIMIT", "0"),
                        "VALID",
                        "CHATBOT_SOURCE_LIMIT must be positive"),
                Arguments.of(
                        "similarity not finite",
                        Map.of("CHATBOT_MIN_SIMILARITY", "NaN"),
                        "VALID",
                        "CHATBOT_MIN_SIMILARITY must be between 0 and 1"),
                Arguments.of(
                        "similarity below zero",
                        Map.of("CHATBOT_MIN_SIMILARITY", "-0.1"),
                        "VALID",
                        "CHATBOT_MIN_SIMILARITY must be between 0 and 1"),
                Arguments.of(
                        "similarity above one",
                        Map.of("CHATBOT_MIN_SIMILARITY", "1.1"),
                        "VALID",
                        "CHATBOT_MIN_SIMILARITY must be between 0 and 1"),
                Arguments.of(
                        "similarity not a number",
                        Map.of("CHATBOT_MIN_SIMILARITY", "abc"),
                        "VALID",
                        "CHATBOT_MIN_SIMILARITY is missing or invalid"),
                Arguments.of(
                        "workspace not a UUID",
                        Map.of("RAG_EVAL_WORKSPACE_ID", "abc"),
                        "VALID",
                        "RAG_EVAL_WORKSPACE_ID is missing or invalid"),
                Arguments.of(
                        "gold path blank", Map.of("RAG_EVAL_FILE", " "), "VALID", "RAG_EVAL_FILE must be a valid path"),
                Arguments.of(
                        "gold path illegal",
                        Map.of("RAG_EVAL_FILE", "bad\0path"),
                        "VALID",
                        "RAG_EVAL_FILE must be a valid path"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidInputs")
    void validatesTheFileAndTheSettingsBeforeRetrieval_AC_015_5(
            String name, Map<String, String> overrides, String gold, String message) throws Exception {
        if (!gold.equals("MISSING")) {
            writeGold(TICKET_ID, "TICKET");
        }
        if (gold.equals("MALFORMED")) {
            Files.writeString(goldPath(), Files.readString(goldPath()) + "\nprivate malformed content");
        }
        var settings = settings();
        overrides.forEach(settings::withProperty);

        var outcome = runLogged(settings);

        assertThat(outcome.exit()).isEqualTo(1);
        assertThat(outcome.logs())
                .singleElement()
                .extracting(ILoggingEvent::getFormattedMessage)
                .isEqualTo("rag-eval failed: " + message);
        verifyNoInteractions(tenants, accounts, embeddings, solutions, wiki, llm);
        assertThat(reportPath()).doesNotExist();
    }

    @Test
    void callsNoChatModelAndStoresNothing_AC_015_7() throws Exception {
        writeGold(TICKET_ID, "TICKET");
        bindWorkspace(Optional.of(USER));
        when(embeddings.embed(List.of(QUESTION.trim()))).thenReturn(List.of(VECTOR));
        when(wiki.nearest(USER, VECTOR, 0, 2))
                .thenReturn(List.of(new WikiPassage(DOCUMENT_ID, "Private title", "Private passage", 0.9)));

        assertThat(run(settings()
                        .withProperty("RAG_EVAL_K", "2")
                        .withProperty("CHATBOT_MIN_SIMILARITY", "0.95")
                        .withProperty("CHATBOT_SOURCE_LIMIT", "1")))
                .isZero();

        var order = inOrder(tenants, accounts, embeddings, solutions, wiki);
        order.verify(tenants).runIn(eq(WORKSPACE_ID), ArgumentMatchers.<Supplier<?>>any());
        order.verify(accounts).findActive(USER_ID);
        order.verify(embeddings).embed(List.of(QUESTION.trim()));
        order.verify(solutions).nearest(VECTOR, 0, 2);
        order.verify(wiki).nearest(USER, VECTOR, 0, 2);
        order.verifyNoMoreInteractions();
        verifyNoInteractions(llm);
        String output = Files.readString(reportPath());
        assertThat(output).doesNotContain(QUESTION.trim(), "Private title", "Private passage");
        var report = json.readTree(output);
        assertThat(report.at("/overall/noSourceRate").doubleValue()).isEqualTo(1);
        assertThat(report.at("/lines/0/rank").isNull()).isTrue();
        assertThat(report.at("/lines/0/similarity").isNull()).isTrue();

        assertThat(RagEvalRunner.class.getAnnotation(Profile.class).value()).containsExactly("rag-eval");
        // The Spring constructor wires the JVM exit to the application context; running it would stop the JVM.
        assertThat(new RagEvalRunner(
                        embeddings,
                        solutions,
                        wiki,
                        accounts,
                        tenants,
                        new ChatbotRetrieval(),
                        json,
                        settings(),
                        mock(ConfigurableApplicationContext.class)))
                .isNotNull();
        var yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application-rag-eval.yml"));
        assertThat(yaml.getObject())
                .containsEntry("spring.main.web-application-type", "none")
                .containsEntry("spring.main.lazy-initialization", true)
                .containsEntry("spring.liquibase.enabled", false)
                .containsEntry("tsolve.registry.liquibase.enabled", false)
                .containsEntry("tsolve.worker.enabled", false)
                .containsEntry("tsolve.worker.web-jobs-enabled", false)
                .containsEntry("tsolve.worker.outbox-enabled", false)
                .containsEntry("TSOLVE_SESSION_SWEEP_CRON", "-")
                .containsEntry("CHATBOT_CONVERSATION_CLEANUP_CRON", "-")
                .containsEntry("tsolve.search.embedding.catch-up-enabled", false)
                .containsEntry("tsolve.ticket.preview-cleanup.enabled", false);
    }

    private void arrange(Failure failure, MockEnvironment settings) throws Exception {
        switch (failure) {
            case UNKNOWN_USER -> bindWorkspace(Optional.empty());
            case UNKNOWN_WORKSPACE ->
                when(tenants.runIn(eq(WORKSPACE_ID), ArgumentMatchers.<Supplier<?>>any()))
                        .thenThrow(new IllegalArgumentException("the Workspace is not known"));
            case UNEXPECTED_ERROR ->
                when(tenants.runIn(eq(WORKSPACE_ID), ArgumentMatchers.<Supplier<?>>any()))
                        .thenThrow(new IllegalStateException("private provider text"));
            case EMBEDDING -> {
                bindWorkspace(Optional.of(USER));
                when(embeddings.embed(List.of(QUESTION.trim()))).thenThrow(new IllegalStateException("private text"));
            }
            case SECOND_LINE_EMBEDDING -> {
                String twoLines = Files.readString(goldPath()) + "\n" + goldLine("Second?", TICKET_ID, "TICKET");
                Files.writeString(goldPath(), twoLines);
                bindEmbedding();
                when(embeddings.embed(List.of("Second?"))).thenThrow(new IllegalStateException("private text"));
            }
            case TICKET_SEARCH -> {
                bindEmbedding();
                when(solutions.nearest(VECTOR, 0, 10)).thenThrow(new IllegalStateException("private text"));
            }
            case WIKI_SEARCH -> {
                bindEmbedding();
                when(wiki.nearest(USER, VECTOR, 0, 10)).thenThrow(new IllegalStateException("private text"));
            }
            case UNWRITABLE_REPORT -> {
                bindEmbedding();
                settings.withProperty(
                        "RAG_EVAL_REPORT",
                        directory.resolve("missing").resolve("report.json").toString());
            }
        }
    }

    private void bindEmbedding() {
        bindWorkspace(Optional.of(USER));
        when(embeddings.embed(List.of(QUESTION.trim()))).thenReturn(List.of(VECTOR));
    }

    private void bindWorkspace(Optional<TSolveUser> user) {
        when(tenants.runIn(eq(WORKSPACE_ID), ArgumentMatchers.<Supplier<Object>>any()))
                .thenAnswer(invocation -> invocation.<Supplier<?>>getArgument(1).get());
        when(accounts.findActive(USER_ID)).thenReturn(user);
    }

    private void writeGold(UUID id, String kind) throws Exception {
        Files.writeString(goldPath(), goldLine(QUESTION, id, kind));
    }

    private static String goldLine(String question, UUID id, String kind) {
        return "{\"question\":\"%s\",\"expected\":[{\"kind\":\"%s\",\"id\":\"%s\"}]}\n".formatted(question, kind, id);
    }

    private Path goldPath() {
        return directory.resolve("gold.jsonl");
    }

    private Path reportPath() {
        return directory.resolve("report.json");
    }

    private MockEnvironment settings() {
        return new MockEnvironment()
                .withProperty("RAG_EVAL_FILE", goldPath().toString())
                .withProperty("RAG_EVAL_REPORT", reportPath().toString())
                .withProperty("RAG_EVAL_WORKSPACE_ID", WORKSPACE_ID.toString())
                .withProperty("RAG_EVAL_USER_ID", USER_ID.toString());
    }

    private record Outcome(int exit, List<ILoggingEvent> logs) {}

    private Outcome runLogged(MockEnvironment settings) {
        Logger logger = (Logger) LoggerFactory.getLogger(RagEvalRunner.class);
        var captured = new ListAppender<ILoggingEvent>();
        captured.start();
        logger.addAppender(captured);
        try {
            return new Outcome(run(settings), List.copyOf(captured.list));
        } finally {
            logger.detachAppender(captured);
            captured.stop();
        }
    }

    private int run(MockEnvironment settings) {
        var exit = new AtomicInteger(-1);
        new RagEvalRunner(
                        embeddings,
                        solutions,
                        wiki,
                        accounts,
                        tenants,
                        new ChatbotRetrieval(),
                        json,
                        settings,
                        exit::set)
                .run(new DefaultApplicationArguments());
        return exit.get();
    }
}

package vn.tsolve.ai.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import vn.tsolve.ai.service.SolutionAiService;
import vn.tsolve.ai.service.impl.SensitiveDataScannerImpl;
import vn.tsolve.ai.service.impl.SolutionAiServiceImpl;

class AiStartupTest {

    private static final String BASE_URL = "OLLAMA_BASE_URL=http://127.0.0.1:9";
    private static final String CHAT_MODEL = "OLLAMA_CHAT_MODEL=qwen";

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(ObjectMapper.class)
            .withBean(SimpleMeterRegistry.class)
            .withUserConfiguration(
                    OllamaHttp.class,
                    OllamaLlmClient.class,
                    OllamaEmbeddingClient.class,
                    SolutionAiServiceImpl.class,
                    SensitiveDataScannerImpl.class);

    @ParameterizedTest
    @CsvSource({"OLLAMA_CHAT_MODEL=qwen, OLLAMA_BASE_URL", "OLLAMA_BASE_URL=http://127.0.0.1:9, OLLAMA_CHAT_MODEL"})
    @DisplayName("AC-003.1 / edge 8 without a required Ollama property the context refuses to start and names it")
    void missingRequiredPropertyFails(String presentProperty, String missingVariable) {
        runner.withPropertyValues(presentProperty)
                .run(context ->
                        assertThat(context).hasFailed().getFailure().rootCause().hasMessageContaining(missingVariable));
    }

    @ParameterizedTest
    @MethodSource("validStartupProperties")
    @DisplayName("AC-003.7 / edge 7 / AC-007.5 starts while Ollama is down with default or valid merge similarity")
    void AC_003_7_AC_007_5_startsWithOllamaDownAndValidMergeSimilarity(List<String> properties) {
        runner.withPropertyValues(properties.toArray(String[]::new)).run(context -> assertThat(context)
                .hasNotFailed()
                .hasSingleBean(LlmClient.class)
                .hasSingleBean(EmbeddingClient.class)
                .hasSingleBean(SolutionAiService.class));
    }

    private static Stream<List<String>> validStartupProperties() {
        return Stream.of(
                List.of(BASE_URL, CHAT_MODEL),
                List.of(BASE_URL, CHAT_MODEL, "AI_MERGE_SIMILARITY=0"),
                List.of(BASE_URL, CHAT_MODEL, "AI_MERGE_SIMILARITY=0.85"),
                List.of(BASE_URL, CHAT_MODEL, "AI_MERGE_SIMILARITY=1"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "1.5", "-0.1", "NaN", "Infinity", ""})
    void AC_007_5_invalidMergeSimilarityPreventsStartup(String value) {
        runner.withPropertyValues(BASE_URL, CHAT_MODEL, "AI_MERGE_SIMILARITY=" + value)
                .run(context -> assertThat(context)
                        .hasFailed()
                        .getFailure()
                        .rootCause()
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessage("AI_MERGE_SIMILARITY must be a number from 0 to 1"));
    }
}

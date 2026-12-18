package vn.tsolve.ai.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import vn.tsolve.ai.service.SolutionAiService;
import vn.tsolve.ai.service.impl.SensitiveDataScannerImpl;
import vn.tsolve.ai.service.impl.SolutionAiServiceImpl;

class AiStartupTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(ObjectMapper.class)
            .withBean(SimpleMeterRegistry.class)
            .withUserConfiguration(
                    OllamaHttp.class,
                    OllamaLlmClient.class,
                    OllamaEmbeddingClient.class,
                    SolutionAiServiceImpl.class,
                    SensitiveDataScannerImpl.class);

    @Test
    @DisplayName("AC-003.1 / edge 8 without OLLAMA_BASE_URL the context refuses to start and names the variable")
    void missingBaseUrlFails() {
        runner.withPropertyValues("OLLAMA_CHAT_MODEL=qwen").run(context -> assertThat(context)
                .hasFailed()
                .getFailure()
                .rootCause()
                .hasMessageContaining("OLLAMA_BASE_URL"));
    }

    @Test
    @DisplayName("AC-003.1 without OLLAMA_CHAT_MODEL the context refuses to start and names the variable")
    void missingChatModelFails() {
        runner.withPropertyValues("OLLAMA_BASE_URL=http://127.0.0.1:9").run(context -> assertThat(context)
                .hasFailed()
                .getFailure()
                .rootCause()
                .hasMessageContaining("OLLAMA_CHAT_MODEL"));
    }

    @Test
    @DisplayName("AC-003.7 / edge 7 the context starts while Ollama cannot be reached")
    void startsWithOllamaDown() {
        runner.withPropertyValues("OLLAMA_BASE_URL=http://127.0.0.1:9", "OLLAMA_CHAT_MODEL=qwen")
                .run(context -> assertThat(context)
                        .hasNotFailed()
                        .hasSingleBean(LlmClient.class)
                        .hasSingleBean(EmbeddingClient.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "1.5", "-0.1", "NaN", "Infinity", ""})
    void AC_007_5_invalidMergeSimilarityPreventsStartup(String value) {
        withMergeSimilarity(value).run(context -> assertThat(context)
                .hasFailed()
                .getFailure()
                .rootCause()
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("AI_MERGE_SIMILARITY must be a number from 0 to 1"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "0.85", "1"})
    void AC_007_5_validMergeSimilarityAllowsStartup(String value) {
        withMergeSimilarity(value)
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(SolutionAiService.class));
    }

    private ApplicationContextRunner withMergeSimilarity(String value) {
        return runner.withPropertyValues(
                "OLLAMA_BASE_URL=http://127.0.0.1:9", "OLLAMA_CHAT_MODEL=qwen", "AI_MERGE_SIMILARITY=" + value);
    }
}

package vn.tsolve.ai.client;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.serverError;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static com.github.tomakehurst.wiremock.stubbing.Scenario.STARTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.http.Fault;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import vn.tsolve.ai.client.OllamaHttp.Operation;
import vn.tsolve.ai.exception.AiUnavailableException;
import vn.tsolve.common.tenant.TenantMetrics;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;

@ExtendWith(OutputCaptureExtension.class)
class OllamaHttpTest {

    private static final Map<String, Object> BODY = Map.of("model", "m", "prompt", "SECRET-PROMPT-TEXT");
    private static final Duration BATCH_WAIT = Duration.ofSeconds(5);
    private static final String AI_CALLS = "tsolve_ai_calls";

    private final WireMockServer ollama = new WireMockServer(options().dynamicPort());
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();

    @BeforeEach
    void start() {
        ollama.start();
    }

    @AfterEach
    void stop() {
        TenantMetrics.reset();
        meters.close();
        ollama.stop();
    }

    private OllamaHttp http(Duration chatTimeout, Duration embedTimeout, int maxConcurrent, Duration permitWait) {
        return new OllamaHttp(
                ollama.baseUrl(),
                Duration.ofSeconds(2),
                chatTimeout,
                embedTimeout,
                maxConcurrent,
                permitWait,
                BATCH_WAIT,
                meters);
    }

    private OllamaHttp http() {
        return http(Duration.ofSeconds(5), Duration.ofSeconds(5), 2, Duration.ofSeconds(1));
    }

    private int chatRequests() {
        return ollama.countRequestsMatching(
                        postRequestedFor(urlEqualTo("/api/chat")).build())
                .getCount();
    }

    private void assertOneCall(String workspace, String status) {
        assertThat(meters.find(AI_CALLS).counters()).singleElement().satisfies(counter -> {
            assertThat(counter.getId().getTag("workspace")).isEqualTo(workspace);
            assertThat(counter.getId().getTag("status")).isEqualTo(status);
            assertThat(counter.count()).isEqualTo(1);
        });
    }

    @Test
    void AC_003_9_countsSuccessWithoutBoundWorkspace() {
        TenantMetrics.install(new ThreadLocalTenantContext(id -> true), id -> Optional.of("bluefin"));
        ollama.stubFor(post("/api/chat").willReturn(okJson("{}")));

        http().post(Operation.CHAT, "m", BODY);

        assertOneCall("_none", "success");
    }

    @Test
    void AC_003_9_countsRefusedSlotAsOneFailure() {
        ollama.stubFor(post("/api/chat").willReturn(okJson("{}")));
        OllamaHttp http = http(Duration.ofSeconds(5), Duration.ofSeconds(5), 1, Duration.ZERO);

        // The outer call still holds the only slot while parsing its answer.
        http.post(Operation.CHAT, "m", BODY, answer -> {
            assertThatThrownBy(() -> http.post(Operation.CHAT, "m", BODY)).isInstanceOf(AiUnavailableException.class);
            return answer;
        });

        assertThat(chatRequests()).isEqualTo(1);
        assertThat(meters.find(AI_CALLS).counters()).hasSize(2);
        assertThat(meters.get(AI_CALLS)
                        .tags("workspace", "_none", "status", "failure")
                        .counter()
                        .count())
                .isEqualTo(1);
        assertThat(meters.get(AI_CALLS)
                        .tags("workspace", "_none", "status", "success")
                        .counter()
                        .count())
                .isEqualTo(1);
    }

    @Test
    void AC_003_10_usesOnlyWorkspaceAndStatusTags() {
        UUID workspaceId = UUID.randomUUID();
        ThreadLocalTenantContext context = new ThreadLocalTenantContext(workspaceId::equals);
        TenantMetrics.install(context, id -> Optional.of("bluefin"));
        ollama.stubFor(post("/api/embed").willReturn(okJson("{}")));

        context.runIn(workspaceId, () -> http().post(Operation.EMBED, "m", BODY));

        assertThat(meters.find(AI_CALLS).counters()).singleElement().satisfies(counter -> {
            assertThat(counter.getId().getTags())
                    .containsExactlyInAnyOrder(Tag.of("workspace", "bluefin"), Tag.of("status", "success"));
            assertThat(counter.count()).isEqualTo(1);
        });
    }

    @Test
    @DisplayName("AC-003.1 posts to OLLAMA_BASE_URL: chat to /api/chat, embed to /api/embed")
    void postsToTheConfiguredServer() {
        ollama.stubFor(post("/api/chat").willReturn(okJson("{\"a\":1}")));
        ollama.stubFor(post("/api/embed").willReturn(okJson("{\"b\":2}")));

        assertThat(http().post(Operation.CHAT, "m", BODY).path("a").asInt()).isEqualTo(1);
        assertThat(http().post(Operation.EMBED, "m", BODY).path("b").asInt()).isEqualTo(2);
    }

    @ParameterizedTest
    @MethodSource("readTimeoutCases")
    @DisplayName("AC-003.2 / AC-003.4 / edge 4 a chat or embed answer slower than its timeout fails without retry")
    void readTimeoutFailsWithoutRetry(Operation operation, String path, Duration chatTimeout, Duration embedTimeout) {
        ollama.stubFor(post(path).willReturn(okJson("{}").withFixedDelay(1500)));
        OllamaHttp http = http(chatTimeout, embedTimeout, 2, Duration.ofSeconds(1));

        long started = System.nanoTime();
        assertThatThrownBy(() -> http.post(operation, "m", BODY)).isInstanceOf(AiUnavailableException.class);

        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofMillis(1400));
        ollama.verify(1, postRequestedFor(urlEqualTo(path)));
    }

    private static Stream<Arguments> readTimeoutCases() {
        return Stream.of(
                Arguments.of(Operation.CHAT, "/api/chat", Duration.ofMillis(300), Duration.ofSeconds(5)),
                Arguments.of(Operation.EMBED, "/api/embed", Duration.ofSeconds(5), Duration.ofMillis(300)));
    }

    @Test
    @DisplayName("AC-003.2 a connect timeout stops within AI_CONNECT_TIMEOUT")
    void connectTimeoutFails() {
        OllamaHttp http = new OllamaHttp(
                "http://192.0.2.1:81",
                Duration.ofMillis(250),
                Duration.ofSeconds(5),
                Duration.ofSeconds(5),
                2,
                Duration.ofSeconds(1),
                BATCH_WAIT,
                meters);

        long started = System.nanoTime();
        assertThatThrownBy(() -> http.post(Operation.CHAT, "m", BODY)).isInstanceOf(AiUnavailableException.class);
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(2));
    }

    @ParameterizedTest
    @MethodSource("transientFailures")
    @DisplayName("AC-003.9 / AC-003.3 a 5xx or dropped connection retries once and counts as one success")
    void AC_003_9_transientFailureRetriesOnceAndCountsOneSuccess(ResponseDefinitionBuilder firstFailure) {
        ollama.stubFor(post("/api/chat")
                .inScenario("retry")
                .whenScenarioStateIs(STARTED)
                .willReturn(firstFailure)
                .willSetStateTo("second"));
        ollama.stubFor(post("/api/chat")
                .inScenario("retry")
                .whenScenarioStateIs("second")
                .willReturn(okJson("{\"ok\":true}")));

        assertThat(http().post(Operation.CHAT, "m", BODY).path("ok").asBoolean())
                .isTrue();
        assertThat(chatRequests()).isEqualTo(2);
        assertOneCall("_none", "success");
    }

    private static Stream<ResponseDefinitionBuilder> transientFailures() {
        return Stream.of(serverError(), aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER));
    }

    @ParameterizedTest
    @MethodSource("failingResponses")
    @DisplayName("AC-003.9 / AC-003.3 / AC-003.4 / edge 6 failing responses retry only on 5xx, count one failure")
    void AC_003_9_failingResponsesCountAsOneFailure(ResponseDefinitionBuilder response, int expectedRequests) {
        ollama.stubFor(post("/api/chat").willReturn(response));

        assertThatThrownBy(() -> http().post(Operation.CHAT, "m", BODY)).isInstanceOf(AiUnavailableException.class);
        assertThat(chatRequests()).isEqualTo(expectedRequests);
        assertOneCall("_none", "failure");
    }

    private static Stream<Arguments> failingResponses() {
        return Stream.of(
                Arguments.of(serverError(), 2),
                Arguments.of(aResponse().withStatus(404), 1),
                Arguments.of(aResponse().withStatus(204), 1),
                Arguments.of(okJson("{broken"), 1));
    }

    @Test
    @DisplayName("AC-003.5 / edge 3 a third call while two are in flight fails after AI_PERMIT_WAIT without a request")
    void thirdCallWaitsThenFails() {
        ollama.stubFor(post("/api/chat").willReturn(okJson("{}")));
        OllamaHttp http = http(Duration.ofSeconds(5), Duration.ofSeconds(5), 2, Duration.ofMillis(200));

        // Nested parse callbacks keep both slots held deterministically without sleeping or polling.
        http.post(
                Operation.CHAT,
                "m",
                BODY,
                first -> http.post(Operation.CHAT, "m", BODY, second -> {
                    assertThat(chatRequests()).isEqualTo(2);
                    long started = System.nanoTime();
                    assertThatThrownBy(() -> http.post(Operation.CHAT, "m", BODY))
                            .isInstanceOf(AiUnavailableException.class);
                    assertThat(Duration.ofNanos(System.nanoTime() - started))
                            .isBetween(Duration.ofMillis(150), Duration.ofMillis(1000));
                    assertThat(chatRequests()).isEqualTo(2);
                    return second;
                }));
    }

    @Test
    @DisplayName("AC-009.8 / edge 46 a batch call waits past AI_PERMIT_WAIT for a slot and then succeeds")
    void batchCallWaitsForASlot() throws Exception {
        ollama.stubFor(post("/api/chat").willReturn(okJson("{\"ok\":true}")));
        OllamaHttp http = http(Duration.ofSeconds(5), Duration.ofSeconds(5), 1, Duration.ofMillis(100));
        CompletableFuture<JsonNode> batch = new CompletableFuture<>();

        http.post(Operation.CHAT, "m", BODY, answer -> {
            batch.completeAsync(() -> http.postInBatch(Operation.CHAT, "m", BODY, result -> result));
            assertThatThrownBy(() -> http.post(Operation.CHAT, "m", BODY)).isInstanceOf(AiUnavailableException.class);
            return answer;
        });

        assertThat(batch.get(5, TimeUnit.SECONDS).path("ok").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("AC-009.8 batches hold at most AI_MAX_CONCURRENT - 1 slots, so another call still gets one")
    void AC_009_8_BUG_526_batchesLeaveOneSlotForOtherCalls() throws Exception {
        ollama.stubFor(post("/api/chat").willReturn(okJson("{\"ok\":true}")));
        OllamaHttp http = http(Duration.ofSeconds(5), Duration.ofSeconds(5), 2, Duration.ofMillis(200));
        CompletableFuture<JsonNode> secondBatch = new CompletableFuture<>();

        // First batch holds the only batch permit while parsing, so another call still takes the free slot.
        http.postInBatch(Operation.CHAT, "m", BODY, answer -> {
            secondBatch.completeAsync(() -> http.postInBatch(Operation.CHAT, "m", BODY, result -> result));
            assertThat(http.post(Operation.CHAT, "m", BODY).path("ok").asBoolean())
                    .isTrue();
            assertThat(secondBatch).isNotDone();
            return answer;
        });

        assertThat(secondBatch.get(5, TimeUnit.SECONDS).path("ok").asBoolean()).isTrue();
        assertThat(chatRequests()).isEqualTo(3);
    }

    @ParameterizedTest
    @MethodSource("batchWaitExhaustedCases")
    @DisplayName("AC-009.8 / edge 47 a batch call fails when no batch or shared slot frees within its wait")
    void batchCallFailsAfterItsWait(int maxConcurrent, Duration batchWait, BiConsumer<OllamaHttp, Runnable> outer) {
        ollama.stubFor(post("/api/chat").willReturn(okJson("{}")));
        OllamaHttp http = new OllamaHttp(
                ollama.baseUrl(),
                Duration.ofSeconds(2),
                Duration.ofSeconds(5),
                Duration.ofSeconds(5),
                maxConcurrent,
                Duration.ZERO,
                batchWait,
                meters);

        outer.accept(http, () -> assertThatThrownBy(() -> http.postInBatch(Operation.CHAT, "m", BODY, batch -> batch))
                .isInstanceOf(AiUnavailableException.class));

        assertThat(chatRequests()).isEqualTo(1);
    }

    private static Stream<Arguments> batchWaitExhaustedCases() {
        return Stream.of(
                batchWaitCase(
                        1,
                        Duration.ofMillis(200),
                        (http, inner) -> http.post(Operation.CHAT, "m", BODY, answer -> {
                            inner.run();
                            return answer;
                        })),
                batchWaitCase(
                        2,
                        Duration.ZERO,
                        (http, inner) -> http.postInBatch(Operation.CHAT, "m", BODY, answer -> {
                            inner.run();
                            return answer;
                        })));
    }

    private static Arguments batchWaitCase(
            int maxConcurrent, Duration batchWait, BiConsumer<OllamaHttp, Runnable> outerCall) {
        return Arguments.of(maxConcurrent, batchWait, outerCall);
    }

    @Test
    @DisplayName("AC-003.5 / edge 1 a failed call gives its slot back")
    void failedCallReleasesItsSlot() {
        ollama.stubFor(post("/api/chat")
                .inScenario("slot")
                .whenScenarioStateIs(STARTED)
                .willReturn(aResponse().withStatus(400))
                .willSetStateTo("ok"));
        ollama.stubFor(
                post("/api/chat").inScenario("slot").whenScenarioStateIs("ok").willReturn(okJson("{\"ok\":true}")));
        OllamaHttp http = http(Duration.ofSeconds(5), Duration.ofSeconds(5), 1, Duration.ofMillis(100));

        assertThatThrownBy(() -> http.post(Operation.CHAT, "m", BODY)).isInstanceOf(AiUnavailableException.class);
        assertThat(http.post(Operation.CHAT, "m", BODY).path("ok").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("AC-003.5 / edge 9 an interrupted wait for a slot fails and keeps the interrupt flag")
    void interruptKeepsFlag() {
        Thread.currentThread().interrupt();
        try {
            assertThatThrownBy(() -> http().post(Operation.CHAT, "m", BODY)).isInstanceOf(AiUnavailableException.class);
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
        assertThat(chatRequests()).isZero();
    }

    @Test
    @DisplayName("AC-003.6 a successful call logs the operation, model, duration and outcome but no content")
    void successLogHasNoContent(CapturedOutput output) {
        ollama.stubFor(post("/api/chat").willReturn(okJson("{\"message\":{\"content\":\"SECRET-ANSWER-TEXT\"}}")));

        http().post(Operation.CHAT, "m", BODY);

        assertThat(output).contains("op=chat", "model=m", "durationMs=", "outcome=ok");
        assertThat(output).doesNotContain("SECRET-PROMPT-TEXT", "SECRET-ANSWER-TEXT");
    }

    @Test
    @DisplayName("AC-003.6 / edge 2 a failure echoing the prompt logs and throws only the error class")
    void failureLogHasNoContent(CapturedOutput output) {
        ollama.stubFor(post("/api/chat").willReturn(aResponse().withStatus(400).withBody("bad: SECRET-PROMPT-TEXT")));

        assertThatThrownBy(() -> http().post(Operation.CHAT, "m", BODY))
                .isInstanceOf(AiUnavailableException.class)
                .satisfies(e -> {
                    assertThat(e.getMessage()).doesNotContain("SECRET");
                    assertThat(e.getCause()).isNull();
                });

        assertThat(output).contains("op=chat", "outcome=failed", "error=HttpClientErrorException");
        assertThat(output).doesNotContain("SECRET-PROMPT-TEXT");
    }

    @ParameterizedTest
    @MethodSource("invalidConfiguration")
    @DisplayName("AC-003.1 / AC-003.5 invalid base URL or non-positive AI_MAX_CONCURRENT fails at startup")
    void invalidConfigurationFailsAtStartup(String baseUrl, int maxConcurrent, String expectedMessage) {
        assertThatThrownBy(() -> new OllamaHttp(
                        baseUrl,
                        Duration.ofSeconds(2),
                        Duration.ofSeconds(5),
                        Duration.ofSeconds(5),
                        maxConcurrent,
                        Duration.ofSeconds(1),
                        BATCH_WAIT,
                        meters))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(expectedMessage);
    }

    private static Stream<Arguments> invalidConfiguration() {
        return Stream.of(
                Arguments.of(null, 2, "OLLAMA_BASE_URL"),
                Arguments.of("   ", 2, "OLLAMA_BASE_URL"),
                Arguments.of("${OLLAMA_BASE_URL}", 2, "OLLAMA_BASE_URL"),
                Arguments.of("http://127.0.0.1:11434", 0, "AI_MAX_CONCURRENT"),
                Arguments.of("http://127.0.0.1:11434", -1, "AI_MAX_CONCURRENT"));
    }
}

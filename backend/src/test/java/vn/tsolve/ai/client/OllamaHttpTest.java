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

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.http.Fault;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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

    @Test
    @DisplayName("AC-003.2 / AC-003.4 / edge 4 a chat answer slower than AI_CHAT_TIMEOUT fails and is not sent again")
    void chatTimeoutFailsWithoutRetry() {
        ollama.stubFor(post("/api/chat").willReturn(okJson("{}").withFixedDelay(1500)));
        OllamaHttp http = http(Duration.ofMillis(300), Duration.ofSeconds(5), 2, Duration.ofSeconds(1));

        long started = System.nanoTime();
        assertThatThrownBy(() -> http.post(Operation.CHAT, "m", BODY)).isInstanceOf(AiUnavailableException.class);

        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofMillis(1400));
        assertThat(chatRequests()).isEqualTo(1);
    }

    @Test
    @DisplayName("AC-003.2 an embedding slower than AI_EMBED_TIMEOUT fails")
    void embedTimeoutFails() {
        ollama.stubFor(post("/api/embed").willReturn(okJson("{}").withFixedDelay(1500)));
        OllamaHttp http = http(Duration.ofSeconds(5), Duration.ofMillis(300), 2, Duration.ofSeconds(1));

        assertThatThrownBy(() -> http.post(Operation.EMBED, "m", BODY)).isInstanceOf(AiUnavailableException.class);
        ollama.verify(1, postRequestedFor(urlEqualTo("/api/embed")));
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

    @Test
    @DisplayName("AC-003.9 / AC-003.3 a 5xx followed by a successful retry counts as one success")
    void AC_003_9_countsRetrySuccessOnce() {
        ollama.stubFor(post("/api/chat")
                .inScenario("retry")
                .whenScenarioStateIs(STARTED)
                .willReturn(serverError())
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

    @Test
    @DisplayName("AC-003.3 a dropped connection is sent once more")
    void connectionFailureIsRetried() {
        ollama.stubFor(post("/api/chat")
                .inScenario("reset")
                .whenScenarioStateIs(STARTED)
                .willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER))
                .willSetStateTo("second"));
        ollama.stubFor(post("/api/chat")
                .inScenario("reset")
                .whenScenarioStateIs("second")
                .willReturn(okJson("{\"ok\":true}")));

        assertThat(http().post(Operation.CHAT, "m", BODY).path("ok").asBoolean())
                .isTrue();
        assertThat(chatRequests()).isEqualTo(2);
    }

    @Test
    @DisplayName("AC-003.9 / AC-003.3 two 5xx in a row count as one failure after exactly two requests")
    void AC_003_9_countsExhaustedRetryAsOneFailure() {
        ollama.stubFor(post("/api/chat").willReturn(serverError()));

        assertThatThrownBy(() -> http().post(Operation.CHAT, "m", BODY)).isInstanceOf(AiUnavailableException.class);
        assertThat(chatRequests()).isEqualTo(2);
        assertOneCall("_none", "failure");
    }

    @Test
    @DisplayName("AC-003.4 / edge 6 a 4xx (model not pulled) fails without a second request")
    void clientErrorIsNotRetried() {
        ollama.stubFor(post("/api/chat").willReturn(aResponse().withStatus(404)));

        assertThatThrownBy(() -> http().post(Operation.CHAT, "m", BODY)).isInstanceOf(AiUnavailableException.class);
        assertThat(chatRequests()).isEqualTo(1);
    }

    @Test
    @DisplayName("AC-003.5 / edge 3 a third call while two are in flight fails after AI_PERMIT_WAIT without a request")
    void thirdCallWaitsThenFails() throws Exception {
        ollama.stubFor(post("/api/chat").willReturn(okJson("{}").withFixedDelay(1500)));
        OllamaHttp http = http(Duration.ofSeconds(5), Duration.ofSeconds(5), 2, Duration.ofMillis(200));
        CompletableFuture<?> first = CompletableFuture.runAsync(() -> http.post(Operation.CHAT, "m", BODY));
        CompletableFuture<?> second = CompletableFuture.runAsync(() -> http.post(Operation.CHAT, "m", BODY));
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (chatRequests() < 2 && System.nanoTime() < deadline) Thread.sleep(20);
        assertThat(chatRequests()).isEqualTo(2);

        long started = System.nanoTime();
        assertThatThrownBy(() -> http.post(Operation.CHAT, "m", BODY)).isInstanceOf(AiUnavailableException.class);

        assertThat(Duration.ofNanos(System.nanoTime() - started))
                .isBetween(Duration.ofMillis(150), Duration.ofMillis(1000));
        assertThat(chatRequests()).isEqualTo(2);
        CompletableFuture.allOf(first, second).get(5, TimeUnit.SECONDS);
    }

    @Test
    @DisplayName("AC-009.8 / edge 46 a batch call waits past AI_PERMIT_WAIT for a slot and then succeeds")
    void batchCallWaitsForASlot() throws Exception {
        ollama.stubFor(post("/api/chat").willReturn(okJson("{\"ok\":true}").withFixedDelay(1000)));
        OllamaHttp http = http(Duration.ofSeconds(5), Duration.ofSeconds(5), 1, Duration.ofMillis(100));
        CompletableFuture<?> first = CompletableFuture.runAsync(() -> http.post(Operation.CHAT, "m", BODY));
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (chatRequests() < 1 && System.nanoTime() < deadline) Thread.sleep(20);

        assertThatThrownBy(() -> http.post(Operation.CHAT, "m", BODY)).isInstanceOf(AiUnavailableException.class);
        assertThat(http.postInBatch(Operation.CHAT, "m", BODY, answer -> answer)
                        .path("ok")
                        .asBoolean())
                .isTrue();
        first.get(5, TimeUnit.SECONDS);
    }

    @Test
    @DisplayName("AC-009.8 batches hold at most AI_MAX_CONCURRENT - 1 slots, so another call still gets one")
    void AC_009_8_BUG_526_batchesLeaveOneSlotForOtherCalls() throws Exception {
        ollama.stubFor(post("/api/chat").willReturn(okJson("{\"ok\":true}").withFixedDelay(1500)));
        OllamaHttp http = http(Duration.ofSeconds(5), Duration.ofSeconds(5), 2, Duration.ofMillis(200));
        CompletableFuture<?> firstBatch =
                CompletableFuture.runAsync(() -> http.postInBatch(Operation.CHAT, "m", BODY, answer -> answer));
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (chatRequests() < 1 && System.nanoTime() < deadline) Thread.sleep(20);
        CompletableFuture<?> secondBatch =
                CompletableFuture.runAsync(() -> http.postInBatch(Operation.CHAT, "m", BODY, answer -> answer));
        Thread.sleep(100);

        // the second batch call waits for the batch limit, so the other call takes the free slot at once
        assertThat(http.post(Operation.CHAT, "m", BODY).path("ok").asBoolean()).isTrue();
        assertThat(secondBatch).isNotDone();
        CompletableFuture.allOf(firstBatch, secondBatch).get(10, TimeUnit.SECONDS);
        assertThat(chatRequests()).isEqualTo(3);
    }

    @Test
    @DisplayName("AC-009.8 / edge 47 a batch call fails when no slot frees within AI_BATCH_PERMIT_WAIT")
    void batchCallFailsAfterItsWait() {
        ollama.stubFor(post("/api/chat").willReturn(okJson("{}")));
        OllamaHttp http = new OllamaHttp(
                ollama.baseUrl(),
                Duration.ofSeconds(2),
                Duration.ofSeconds(5),
                Duration.ofSeconds(5),
                1,
                Duration.ZERO,
                Duration.ofMillis(200),
                meters);

        // The outer call still holds the only slot while parsing its answer.
        http.post(Operation.CHAT, "m", BODY, answer -> {
            assertThatThrownBy(() -> http.postInBatch(Operation.CHAT, "m", BODY, batch -> batch))
                    .isInstanceOf(AiUnavailableException.class);
            return answer;
        });

        assertThat(chatRequests()).isEqualTo(1);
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

    @Test
    @DisplayName("AC-003.5 AI_MAX_CONCURRENT must be positive at startup")
    void nonPositiveMaxConcurrentFails() {
        for (int value : new int[] {0, -1}) {
            assertThatThrownBy(() -> http(Duration.ofSeconds(5), Duration.ofSeconds(5), value, Duration.ofSeconds(1)))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("AI_MAX_CONCURRENT");
        }
    }
}

package vn.tsolve.console.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import vn.tsolve.console.config.ConsoleProperties;
import vn.tsolve.console.exception.SignupProblem;

class SignupRateLimiterTest {
    private static final long NOW_MILLIS = 1_700_000_000_000L;
    private static final ConsoleProperties SETTINGS = new ConsoleProperties(
            List.of(), 10, 5, 60, 5, 10, 30, 30, 30, 10, 0.05, 24, 300, 100, 30, null, null, null, null, null);

    private final FakeRedis redis = new FakeRedis();
    private final SignupRateLimiter limiter =
            new SignupRateLimiter(redis, SETTINGS, Clock.fixed(Instant.ofEpochMilli(NOW_MILLIS), ZoneOffset.UTC));

    static Stream<Arguments> windowCases() {
        String emailHash = SignupTokens.hash("alice@company.test");
        return Stream.of(
                windowCase(
                        l -> l.code("alice@company.test", "192.0.2.1"),
                        List.of(
                                "signup:rl:resend:" + emailHash,
                                "signup:rl:email:" + emailHash,
                                "signup:rl:ip:192.0.2.1"),
                        List.of("60000", "1", "3600000", "5", "3600000", "10")),
                windowCase(
                        l -> l.emailCheck("192.0.2.1"), List.of("signup:rl:check:192.0.2.1"), List.of("60000", "30")),
                windowCase(l -> l.siteCheck("tok-hash"), List.of("signup:rl:site:tok-hash"), List.of("60000", "30")));
    }

    private static Arguments windowCase(
            Consumer<SignupRateLimiter> call, List<String> expectedKeys, List<String> expectedWindowArgs) {
        return Arguments.of(call, expectedKeys, expectedWindowArgs);
    }

    @ParameterizedTest
    @MethodSource("windowCases")
    void reservesConfiguredWindowsForEachOperation_AC_001_5_AC_001_19(
            Consumer<SignupRateLimiter> call, List<String> expectedKeys, List<String> expectedWindowArgs) {
        redis.result = 0L;

        call.accept(limiter);

        assertThat(redis.lastKeys).isEqualTo(expectedKeys);
        assertThat(redis.lastKeys).allSatisfy(key -> assertThat(key).doesNotContain("alice@company.test"));
        assertThat(redis.lastArgs.getFirst()).isEqualTo(Long.toString(NOW_MILLIS));
        assertThat(UUID.fromString(redis.lastArgs.get(1).toString())).isNotNull();
        assertThat(redis.lastArgs.subList(2, redis.lastArgs.size())).isEqualTo(expectedWindowArgs);
    }

    @Test
    void throwsLimitedWhenRedisReturnsWaitSeconds_AC_001_5_AC_001_19() {
        redis.result = 42L;

        assertThatThrownBy(() -> limiter.emailCheck("192.0.2.1")).isInstanceOfSatisfying(SignupProblem.class, p -> {
            assertThat(p.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
            assertThat(p.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("42");
            assertThat(p.getBody().getProperties().get("params")).isEqualTo(Map.of("retryAfterSeconds", 42L));
        });
    }

    @Test
    void throwsWhenRedisReturnsNull() {
        redis.result = null;

        assertThatThrownBy(() -> limiter.emailCheck("192.0.2.1"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("No rate limit result");
    }

    private static final class FakeRedis extends StringRedisTemplate {
        private Long result = 0L;
        private List<String> lastKeys;
        private List<Object> lastArgs;

        @Override
        @SuppressWarnings("unchecked")
        public <T> T execute(RedisScript<T> script, List<String> keys, Object... args) {
            this.lastKeys = List.copyOf(keys);
            this.lastArgs = Arrays.asList(args);
            return (T) result;
        }
    }
}

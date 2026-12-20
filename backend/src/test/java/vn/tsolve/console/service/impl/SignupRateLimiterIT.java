package vn.tsolve.console.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import vn.tsolve.console.config.ConsoleProperties;
import vn.tsolve.console.exception.SignupProblem;
import vn.tsolve.identity.session.SessionTestFixtures;

class SignupRateLimiterIT {
    private static LettuceConnectionFactory factory;
    private static StringRedisTemplate redis;
    private final Instant start = Instant.now();
    private final String address = UUID.randomUUID() + "@company.test";
    private final String ip = UUID.randomUUID().toString();
    private final ConsoleProperties props = new Binder(
                    new MapConfigurationPropertySource(Map.of("console.signup-token-secret", "test")))
            .bind("console", ConsoleProperties.class)
            .get();

    @BeforeAll
    static void connect() {
        Map<String, Object> config = new HashMap<>();
        SessionTestFixtures.registerRedis((name, supplier) -> config.put(name, supplier.get()));
        var server = new RedisStandaloneConfiguration(
                (String) config.get("spring.data.redis.host"), (Integer) config.get("spring.data.redis.port"));
        server.setPassword(SessionTestFixtures.REDIS_PASSWORD);
        factory = new LettuceConnectionFactory(server);
        factory.afterPropertiesSet();
        redis = new StringRedisTemplate(factory);
    }

    @AfterAll
    static void close() {
        if (factory != null) factory.destroy();
    }

    private SignupRateLimiter at(long seconds) {
        return new SignupRateLimiter(redis, props, Clock.fixed(start.plusSeconds(seconds), ZoneOffset.UTC));
    }

    private void limited(Runnable call, long seconds) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(SignupProblem.class, problem -> {
            assertThat(problem.getStatusCode().value()).isEqualTo(429);
            assertThat(problem.getHeaders().getFirst("Retry-After")).isEqualTo(Long.toString(seconds));
        });
    }

    @Test
    void enforcesResendAndEmailWindowWithoutPlainEmail_AC_001_5() {
        at(0).code(address, ip);
        limited(() -> at(1).code(address, ip), 59);
        for (int i = 1; i < 5; i++) at(i * 60).code(address, ip);
        limited(() -> at(300).code(address, ip), 3300);
        at(3600).code(address, ip);
        assertThat(redis.keys("signup:rl:*")).isNotEmpty().noneMatch(key -> key.contains("@"));
        assertThat(redis.getExpire("signup:rl:email:" + SessionTestFixtures.sha256Hex(address)))
                .isBetween(3590L, 3600L);
    }

    @Test
    void enforcesIpWithoutChargingRefusedRequests_AC_001_5() {
        for (int i = 0; i < 10; i++) at(0).code(i + address, ip);
        limited(() -> at(3).code(address, ip), 3597);
        at(3).code(address, ip + "2");
    }

    @Test
    void siteCheckAllowsThirtyPerTokenPerMinute_AC_002_4() {
        String token = SessionTestFixtures.sha256Hex(UUID.randomUUID().toString());
        for (int i = 0; i < 30; i++) at(0).siteCheck(token);
        limited(() -> at(1).siteCheck(token), 59);
        at(1).siteCheck(token + "2");
        at(60).siteCheck(token);
        assertThat(redis.keys("signup:rl:site:" + token)).hasSize(1);
    }

    @Test
    void checksThirtyPerMinuteIndependentlyOfCode_AC_001_19() {
        for (int i = 0; i < 30; i++) at(0).emailCheck(ip);
        limited(() -> at(1).emailCheck(ip), 59);
        at(1).code(address, ip);
        at(60).emailCheck(ip);
    }
}

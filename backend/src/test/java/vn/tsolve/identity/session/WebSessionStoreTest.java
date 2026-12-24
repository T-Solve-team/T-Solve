package vn.tsolve.identity.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.data.redis.core.script.RedisScript;
import vn.tsolve.identity.signin.IdentityClock;

class WebSessionStoreTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final UUID WORKSPACE = UUID.fromString("00000000-0000-4000-8000-000000000011");
    private static final UUID ACCOUNT = UUID.fromString("00000000-0000-4000-8000-000000000012");

    private StringRedisTemplate redis;
    private HashOperations<String, Object, Object> hashes;
    private ZSetOperations<String, String> zsets;
    private SessionCookie cookies;
    private WebSessionStore store;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redis = mock(StringRedisTemplate.class);
        hashes = mock(HashOperations.class);
        zsets = mock(ZSetOperations.class);
        cookies = mock(SessionCookie.class);
        when(redis.opsForHash()).thenReturn(hashes);
        when(redis.opsForZSet()).thenReturn(zsets);
        when(cookies.newValue()).thenReturn("cookie-val");
        store = new WebSessionStore(redis, cookies, new IdentityClock(Clock.fixed(NOW, ZoneOffset.UTC)));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private RedisOperations mockTransaction() {
        RedisOperations ops = mock(RedisOperations.class);
        when(ops.opsForHash()).thenReturn(hashes);
        when(ops.opsForZSet()).thenReturn(zsets);
        when(redis.execute(any(SessionCallback.class))).thenAnswer(invocation -> {
            SessionCallback callback = invocation.getArgument(0);
            return callback.execute(ops);
        });
        return ops;
    }

    @Test
    @SuppressWarnings("unchecked")
    void createsWorkspaceSessionWithExpiryIndexAndClampedTtl() {
        RedisOperations<String, String> ops = mockTransaction();
        Instant createdEarly = NOW.minus(Duration.ofHours(7)).minus(Duration.ofMinutes(45));
        WebSession workspaceSession = new WebSession(
                WebSession.Kind.WORKSPACE, WORKSPACE, ACCOUNT, null, "acme.test", "hint", createdEarly, NOW);

        String value = store.create(workspaceSession);

        String key = store.keyOf(value);
        String expectedMember = store.sessionIdOf(value) + "|" + WORKSPACE + "|" + ACCOUNT;
        assertThat(value).isEqualTo("cookie-val");
        // the SHA-256 in hex, never the cookie value in any readable form
        assertThat(key).matches("tsolve:session:[0-9a-f]{64}").doesNotContain(value);
        verify(ops).multi();
        verify(hashes).putAll(eq(key), any(Map.class));
        verify(ops).expire(key, Duration.ofMinutes(15));
        verify(zsets)
                .add(
                        WebSessionStore.EXPIRY_INDEX,
                        expectedMember,
                        createdEarly.plus(WebSessionStore.ABSOLUTE_LIMIT).toEpochMilli());
        verify(ops).exec();
    }

    @Test
    @SuppressWarnings("unchecked")
    void createsOperatorAndAccountlessSessionsWithoutIndexAndFloorsExpiredTtlAtOneSecond() {
        RedisOperations<String, String> ops = mockTransaction();
        Instant expired = NOW.minus(Duration.ofHours(9));
        WebSession operator = new WebSession(
                WebSession.Kind.OPERATOR, null, null, "ops@example.test", "admin.test", null, expired, expired);
        store.create(operator);

        verify(ops).expire(store.keyOf("cookie-val"), Duration.ofSeconds(1));
        verify(zsets, never()).add(anyString(), anyString(), anyDouble());

        WebSession accountless =
                new WebSession(WebSession.Kind.WORKSPACE, WORKSPACE, null, null, "acme.test", null, NOW, NOW);
        store.create(accountless);
        verify(ops).expire(store.keyOf("cookie-val"), WebSessionStore.IDLE_LIMIT);
        verify(zsets, never()).add(anyString(), anyString(), anyDouble());
    }

    @Test
    void readsSessionsHandlingMissingRequiredFieldsAndEmptyOptionalFields() {
        String key = store.keyOf("c1");
        when(hashes.entries(key)).thenReturn(Map.of());
        assertThat(store.find("c1")).isEmpty();

        when(hashes.entries(key)).thenReturn(Map.of("kind", "WORKSPACE"));
        assertThat(store.find("c1")).isEmpty();

        when(hashes.entries(key))
                .thenReturn(Map.of(
                        "kind", "WORKSPACE",
                        "workspace_id", WORKSPACE.toString(),
                        "account_id", ACCOUNT.toString(),
                        "site_host", "acme.test",
                        "id_token_hint", "tok",
                        "created_at", NOW.toString(),
                        "last_activity_at", NOW.plusSeconds(5).toString()));
        assertThat(store.find("c1"))
                .contains(new WebSession(
                        WebSession.Kind.WORKSPACE,
                        WORKSPACE,
                        ACCOUNT,
                        null,
                        "acme.test",
                        "tok",
                        NOW,
                        NOW.plusSeconds(5)));

        String sid = store.sessionIdOf("c2");
        when(hashes.entries(WebSessionStore.KEY_PREFIX + sid))
                .thenReturn(Map.of(
                        "kind", "OPERATOR",
                        "workspace_id", "",
                        "operator_email", "",
                        "created_at", NOW.toString()));
        assertThat(store.findBySessionId(sid))
                .contains(new WebSession(WebSession.Kind.OPERATOR, null, null, null, null, null, NOW, NOW));
    }

    @Test
    @SuppressWarnings("unchecked")
    void touchSkipsMissingKeyAndUpdatesExistingSession() {
        String key = store.keyOf("c1");
        when(hashes.multiGet(eq(key), anyList())).thenReturn(Arrays.asList(null, null, null));
        store.touch("c1", NOW);
        verifyNoInteractions(zsets);
        verify(redis, never()).execute(any(RedisScript.class), anyList(), any(), any(), any(), any());

        when(hashes.multiGet(eq(key), anyList()))
                .thenReturn(List.of(NOW.toString(), WORKSPACE.toString(), ACCOUNT.toString()));
        store.touch("c1", NOW.plusSeconds(30));
        verify(redis)
                .execute(
                        any(RedisScript.class),
                        eq(List.of(key, WebSessionStore.EXPIRY_INDEX)),
                        eq(NOW.plusSeconds(30).toString()),
                        eq(Long.toString(WebSessionStore.IDLE_LIMIT.toSeconds())),
                        eq(store.sessionIdOf("c1") + "|" + WORKSPACE + "|" + ACCOUNT),
                        eq(Long.toString(NOW.plusSeconds(30)
                                .plus(WebSessionStore.IDLE_LIMIT)
                                .toEpochMilli())));
    }

    @Test
    @SuppressWarnings("unchecked")
    void endClaimDropDeleteKeyOnlyAndDueInteractWithRedis() {
        String key = store.keyOf("c1");
        when(hashes.entries(key))
                .thenReturn(Map.of(
                        "kind", "WORKSPACE",
                        "workspace_id", WORKSPACE.toString(),
                        "account_id", ACCOUNT.toString(),
                        "created_at", NOW.toString()));
        when(redis.execute(any(RedisScript.class), anyList(), any(), any())).thenReturn(1L, 0L, 1L);

        assertThat(store.end("c1")).isTrue();
        when(hashes.entries(key)).thenReturn(Map.of());
        assertThat(store.end("c1")).isFalse();

        String member = store.sessionIdOf("c1") + "|" + WORKSPACE + "|" + ACCOUNT;
        assertThat(store.claim(member, NOW.toEpochMilli())).isTrue();
        store.drop(member);
        verify(zsets).remove(WebSessionStore.EXPIRY_INDEX, member);

        store.deleteKeyOnly("c1");
        verify(redis).delete(key);

        when(zsets.rangeByScore(WebSessionStore.EXPIRY_INDEX, Double.NEGATIVE_INFINITY, NOW.toEpochMilli() - 1))
                .thenReturn(null, Set.of(member));
        assertThat(store.due(NOW.toEpochMilli())).isEmpty();
        assertThat(store.due(NOW.toEpochMilli())).containsExactly(member);
    }

    @ParameterizedTest
    @CsvSource({"0, 0, true", "60, 60, true", "480, 60, true", "61, 61, false", "481, 10, false"})
    void enforcesIdleAndAbsoluteLimits(long ageMinutes, long idleMinutes, boolean expected) {
        WebSession session = new WebSession(
                WebSession.Kind.WORKSPACE,
                WORKSPACE,
                ACCOUNT,
                null,
                "acme.test",
                null,
                NOW.minus(Duration.ofMinutes(ageMinutes)),
                NOW.minus(Duration.ofMinutes(idleMinutes)));

        assertThat(store.isWithinLimits(session, NOW)).isEqualTo(expected);
    }
}

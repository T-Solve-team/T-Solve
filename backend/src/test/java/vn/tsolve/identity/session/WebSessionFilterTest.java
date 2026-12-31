package vn.tsolve.identity.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static vn.tsolve.identity.session.SessionTestFixtures.sha256Hex;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.test.util.ReflectionTestUtils;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.SecurityProblemWriter;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.identity.account.Account;
import vn.tsolve.identity.account.AccountRepository;
import vn.tsolve.identity.account.AccountRole;
import vn.tsolve.identity.account.AccountRoleRepository;
import vn.tsolve.identity.account.AccountStatus;
import vn.tsolve.identity.signin.AuthHosts;
import vn.tsolve.identity.signin.IdentityClock;
import vn.tsolve.identity.signin.SignInTestFixtures;
import vn.tsolve.identity.signin.port.InMemoryWorkspaceLookup;
import vn.tsolve.identity.signin.port.TenantScope;

class WebSessionFilterTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final UUID ACME = InMemoryWorkspaceLookup.ACME.id();
    private static final UUID BETA = InMemoryWorkspaceLookup.BETA.id();
    private static final UUID ACCOUNT_ID = UUID.fromString("00000000-0000-4000-8000-000000000033");
    private static final String COOKIE = "private-session-cookie";

    private WebSessionStore store;
    private AccountRepository accounts;
    private AccountRoleRepository roleRows;
    private ApplicationEventPublisher events;
    private WebSessionFilter filter;
    private UUID bound;
    private final ObjectMapper mapper = Jackson2ObjectMapperBuilder.json().build();

    @BeforeEach
    void setUp() {
        store = mock(WebSessionStore.class);
        accounts = mock(AccountRepository.class);
        roleRows = mock(AccountRoleRepository.class);
        events = mock(ApplicationEventPublisher.class);
        when(store.sessionIdOf(anyString())).thenReturn("session-hash");
        TenantScope scope = new TenantScope() {
            @Override
            public UUID currentWorkspaceId() {
                return ACME;
            }

            @Override
            public <T> T runIn(UUID workspaceId, Supplier<T> work) {
                UUID previous = bound;
                bound = workspaceId;
                try {
                    return work.get();
                } finally {
                    bound = previous;
                }
            }
        };
        filter = new WebSessionFilter(
                store,
                new SessionCookie(),
                new AuthHosts(SignInTestFixtures.properties()),
                new InMemoryWorkspaceLookup(),
                scope,
                accounts,
                roleRows,
                new IdentityClock(Clock.fixed(NOW, ZoneOffset.UTC)),
                events,
                new SecurityProblemWriter(mapper),
                new OperatorAllowList("ops@example.test"),
                ConsolePaths.of("GET /api/v1/console/overview"));
    }

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    private static MockHttpServletRequest request(String host, String path, String cookie) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        request.setServerName(host);
        if (cookie != null) {
            request.setCookies(new Cookie(SessionCookie.NAME, cookie));
        }
        return request;
    }

    private static WebSession workspaceSession(
            UUID workspaceId, UUID accountId, Instant createdAt, Instant lastActive) {
        return new WebSession(
                WebSession.Kind.WORKSPACE, workspaceId, accountId, null, "acme.localhost", null, createdAt, lastActive);
    }

    private static WebSession operatorSession(String email, Instant createdAt, Instant lastActive) {
        return new WebSession(
                WebSession.Kind.OPERATOR, null, null, email, "admin.localhost", null, createdAt, lastActive);
    }

    private static Account account(String fullName, AccountStatus status) {
        Account account = new Account("alice@acme.test", fullName, status, NOW.minusSeconds(60));
        ReflectionTestUtils.setField(account, "id", ACCOUNT_ID);
        return account;
    }

    static Stream<Arguments> sessionChecks() {
        String host = "acme.localhost";
        String queue = "/api/v1/review-queue";
        MockHttpServletRequest status = request(host, "/api/v1/users/" + ACCOUNT_ID + "/status", COOKIE);
        status.setMethod("PUT");
        MockHttpServletRequest invitation =
                request("admin.localhost", "/api/v1/console/workspaces/" + ACME + "/invitation", COOKIE);
        invitation.setMethod("POST");
        WebSession current = workspaceSession(ACME, ACCOUNT_ID, NOW, NOW);
        WebSession other = workspaceSession(BETA, ACCOUNT_ID, NOW, NOW);
        WebSession removed = operatorSession("removed@example.test", NOW, NOW);
        WebSession operator = operatorSession("ops@example.test", NOW, NOW);
        Instant idle = NOW.minus(Duration.ofMinutes(61));
        Instant old = NOW.minus(Duration.ofMinutes(481));
        WebSession inactive = workspaceSession(ACME, ACCOUNT_ID, idle, idle);
        WebSession expired = workspaceSession(ACME, ACCOUNT_ID, old, NOW);
        WebSession pastBothLimits = workspaceSession(ACME, ACCOUNT_ID, old, idle);
        return Stream.of(
                Arguments.of("not_found GET " + queue, request(host, queue, COOKIE), null, null),
                Arguments.of("wrong_host GET " + queue, request(host, queue, COOKIE), other, null),
                Arguments.of("wrong_host POST /api/v1/console/workspaces/{id}/invitation", invitation, current, null),
                Arguments.of("idle GET " + queue, request(host, queue, COOKIE), inactive, null),
                Arguments.of("absolute GET " + queue, request(host, queue, COOKIE), expired, null),
                Arguments.of("idle GET " + queue, request(host, queue, COOKIE), pastBothLimits, null),
                Arguments.of("account_gone GET " + queue, request(host, queue, COOKIE), current, null),
                Arguments.of(
                        "deactivated PUT /api/v1/users/{id}/status",
                        status,
                        current,
                        account("Alice", AccountStatus.DEACTIVATED)),
                Arguments.of("operator_denied GET " + queue, request("admin.localhost", queue, COOKIE), removed, null),
                Arguments.of(null, request(host, queue, null), null, null),
                Arguments.of(null, request("api.localhost", queue, COOKIE), null, null),
                Arguments.of(null, request("admin.localhost", queue, COOKIE), operator, null));
    }

    @ParameterizedTest
    @MethodSource("sessionChecks")
    @ExtendWith(OutputCaptureExtension.class)
    void logsOnlySessionRefusals_AC_001_20_AC_001_21_AC_001_22_AC_001_23_AC_001_27_BUG_363(
            String expected, MockHttpServletRequest request, WebSession session, Account account, CapturedOutput output)
            throws Exception {
        request.setQueryString("token=private-query");
        when(store.find(COOKIE)).thenReturn(Optional.ofNullable(session));
        when(accounts.findById(ACCOUNT_ID)).thenReturn(Optional.ofNullable(account));

        filter.doFilterInternal(request, new MockHttpServletResponse(), (req, res) -> {});

        List<String> lines = output.getAll()
                .lines()
                .filter(line -> line.contains("WebSessionFilter"))
                .toList();
        if (expected == null) {
            assertThat(lines).isEmpty();
            return;
        }
        assertThat(lines).hasSize(1);
        assertThat(lines.get(0))
                .contains("INFO")
                .endsWith("Session refused reason=" + expected)
                .doesNotContain(COOKIE, sha256Hex(COOKIE), "session-hash", "private-query")
                .doesNotContain("alice@acme.test", "removed@example.test")
                .doesNotContain(ACCOUNT_ID.toString(), ACME.toString(), BETA.toString());
    }

    @ParameterizedTest
    @NullAndEmptySource
    void passesThroughWithoutTouchingStoreWhenCookieMissingOrEmpty(String cookie) throws Exception {
        AtomicBoolean called = new AtomicBoolean();
        filter.doFilterInternal(
                request("acme.localhost", "/api/v1/me", cookie),
                new MockHttpServletResponse(),
                (req, res) -> called.set(true));

        assertThat(called).isTrue();
        verifyNoInteractions(store, accounts, events);
    }

    @Test
    void answersMsg06WhenStoreThrowsDataAccessException() throws Exception {
        when(store.find("c")).thenThrow(new QueryTimeoutException("down"));
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean called = new AtomicBoolean();

        filter.doFilterInternal(request("acme.localhost", "/api/v1/me", "c"), response, (req, res) -> called.set(true));

        assertThat(called).isFalse();
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(mapper.readTree(response.getContentAsString()).path("code").asText())
                .isEqualTo("MSG06");
    }

    @Test
    void continuesAnonymousWithoutTouchingStoreOnUnknownHost() throws Exception {
        AtomicBoolean called = new AtomicBoolean();
        filter.doFilterInternal(
                request("unknown.localhost", "/api/v1/me", "c"),
                new MockHttpServletResponse(),
                (req, res) -> called.set(true));

        assertThat(called).isTrue();
        verifyNoInteractions(store);
    }

    @Test
    void clearsCookieAndContinuesAnonymousWhenSessionIsMissing() throws Exception {
        when(store.find("c")).thenReturn(Optional.empty());
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean called = new AtomicBoolean();

        filter.doFilterInternal(request("acme.localhost", "/api/v1/me", "c"), response, (req, res) -> called.set(true));

        assertThat(called).isTrue();
        assertThat(response.getHeader(HttpHeaders.SET_COOKIE)).contains("Max-Age=0");
    }

    @ParameterizedTest
    @CsvSource({"admin.localhost, WORKSPACE, acme", "acme.localhost, OPERATOR, ", "acme.localhost, WORKSPACE, beta"})
    void refusesHostOrKindMismatchWithMsg123(String host, WebSession.Kind kind, String sessionSite) throws Exception {
        WebSession session = kind == WebSession.Kind.OPERATOR
                ? operatorSession("ops@example.test", NOW, NOW)
                : workspaceSession("beta".equals(sessionSite) ? BETA : ACME, ACCOUNT_ID, NOW, NOW);
        when(store.find("c")).thenReturn(Optional.of(session));
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean called = new AtomicBoolean();

        filter.doFilterInternal(request(host, "/api/v1/me", "c"), response, (req, res) -> called.set(true));

        assertThat(called).isFalse();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(mapper.readTree(response.getContentAsString()).path("code").asText())
                .isEqualTo("MSG123");
        verify(store, never()).end(any());
    }

    @ParameterizedTest
    @CsvSource({
        "WORKSPACE, acme.localhost, 61, 61, true, 1",
        "WORKSPACE, acme.localhost, 481, 5, false, 0",
        "OPERATOR, admin.localhost, 61, 61, true, 0"
    })
    void endsExpiredSessionAndPublishesExpiredOnlyForAClaimedWorkspaceSession(
            WebSession.Kind kind, String host, long ageMin, long idleMin, boolean claimed, int published)
            throws Exception {
        Instant created = NOW.minus(Duration.ofMinutes(ageMin));
        Instant lastActive = NOW.minus(Duration.ofMinutes(idleMin));
        WebSession session = kind == WebSession.Kind.OPERATOR
                ? operatorSession("ops@example.test", created, lastActive)
                : workspaceSession(ACME, ACCOUNT_ID, created, lastActive);
        when(store.find("c")).thenReturn(Optional.of(session));
        when(store.end("c")).thenReturn(claimed);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean called = new AtomicBoolean();

        filter.doFilterInternal(
                request(host, "/api/v1/console/overview", "c"), response, (req, res) -> called.set(true));

        assertThat(called).isTrue();
        assertThat(response.getHeader(HttpHeaders.SET_COOKIE)).contains("Max-Age=0");
        verify(store).end("c");
        verify(events, times(published))
                .publishEvent(new SessionEnded(ACCOUNT_ID, ACME, "session-hash", SessionEnded.Reason.EXPIRED));
        verifyNoMoreInteractions(events);
    }

    @ParameterizedTest
    @CsvSource({
        "removed@example.test, /api/v1/console/overview, 401, MSG135, 1",
        "ops@example.test, /api/v1/users, 403, MSG08, 0"
    })
    void refusesDisallowedOperatorOrNonConsolePath(
            String email, String path, int expectedStatus, String expectedCode, int ends) throws Exception {
        when(store.find("c")).thenReturn(Optional.of(operatorSession(email, NOW, NOW)));
        when(store.end("c")).thenReturn(true);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean called = new AtomicBoolean();

        filter.doFilterInternal(request("admin.localhost", path, "c"), response, (req, res) -> called.set(true));

        assertThat(called).isFalse();
        assertThat(response.getStatus()).isEqualTo(expectedStatus);
        assertThat(mapper.readTree(response.getContentAsString()).path("code").asText())
                .isEqualTo(expectedCode);
        verify(store, times(ends)).end("c");
        verifyNoInteractions(events);
    }

    @ParameterizedTest
    @CsvSource({"'', 1", "1, 0"})
    void authenticatesAllowedOperatorAndTouchesOnlyForegroundRequests(String backgroundHeader, int expectedTouches)
            throws Exception {
        when(store.find("c")).thenReturn(Optional.of(operatorSession("ops@example.test", NOW, NOW)));
        MockHttpServletRequest request = request("admin.localhost", "/api/v1/console/overview", "c");
        if (!backgroundHeader.isEmpty()) {
            request.addHeader(WebSessionFilter.BACKGROUND_HEADER, backgroundHeader);
        }
        AtomicReference<Authentication> auth = new AtomicReference<>();
        AtomicReference<Object> stored = new AtomicReference<>();
        AtomicReference<Object> held = new AtomicReference<>();

        filter.doFilterInternal(request, new MockHttpServletResponse(), (req, res) -> {
            auth.set(SecurityContextHolder.getContext().getAuthentication());
            held.set(SecurityContextHolder.getContext());
            stored.set(req.getAttribute(RequestAttributeSecurityContextRepository.DEFAULT_REQUEST_ATTR_NAME));
        });

        assertThat(auth.get().getPrincipal()).isEqualTo(new OperatorPrincipal("ops@example.test"));
        assertThat(stored.get()).isSameAs(held.get());
        verify(store, times(expectedTouches)).touch("c", NOW);
    }

    @ParameterizedTest
    @CsvSource(
            value = {"NULL, 0", "00000000-0000-4000-8000-000000000033, 1"},
            nullValues = "NULL")
    void endsSessionWithoutAnAccountAndClearsItsCookie(UUID accountId, int accountReads) throws Exception {
        when(store.find("c")).thenReturn(Optional.of(workspaceSession(ACME, accountId, NOW, NOW)));
        when(accounts.findById(ACCOUNT_ID)).thenReturn(Optional.empty());
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean called = new AtomicBoolean();

        filter.doFilterInternal(request("acme.localhost", "/api/v1/me", "c"), response, (req, res) -> called.set(true));

        assertThat(called).isTrue();
        assertThat(response.getHeader(HttpHeaders.SET_COOKIE)).contains("Max-Age=0");
        verify(store).end("c");
        verify(accounts, times(accountReads)).findById(any());
        verifyNoMoreInteractions(accounts);
        verifyNoInteractions(roleRows);
    }

    @Test
    void refusesDeactivatedAccountWithMsg10AndPublishesDeactivatedEvent() throws Exception {
        when(store.find("c")).thenReturn(Optional.of(workspaceSession(ACME, ACCOUNT_ID, NOW, NOW)));
        when(accounts.findById(ACCOUNT_ID)).thenReturn(Optional.of(account("Alice", AccountStatus.DEACTIVATED)));
        when(roleRows.findByUserId(ACCOUNT_ID)).thenReturn(List.of());
        when(store.end("c")).thenReturn(true);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilterInternal(request("acme.localhost", "/api/v1/me", "c"), response, (req, res) -> {});

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(mapper.readTree(response.getContentAsString()).path("code").asText())
                .isEqualTo("MSG10");
        verify(events)
                .publishEvent(new SessionEnded(ACCOUNT_ID, ACME, "session-hash", SessionEnded.Reason.DEACTIVATED));
        verify(store, never()).touch(anyString(), any());
    }

    @ParameterizedTest
    @CsvSource(
            value = {"Alice, '', Alice, 1", "NULL, 1, '', 0"},
            nullValues = "NULL")
    void authenticatesActiveWorkspaceUserWithFallbackNameAndForegroundTouch(
            String dbFullName, String backgroundHeader, String expectedName, int expectedTouches) throws Exception {
        when(store.find("c")).thenReturn(Optional.of(workspaceSession(ACME, ACCOUNT_ID, NOW, NOW)));
        when(accounts.findById(ACCOUNT_ID)).thenReturn(Optional.of(account(dbFullName, AccountStatus.ACTIVE)));
        when(roleRows.findByUserId(ACCOUNT_ID))
                .thenReturn(List.of(new AccountRole(UUID.randomUUID(), ACCOUNT_ID, Role.ADMIN, NOW)));
        MockHttpServletRequest request = request("acme.localhost", "/api/v1/me", "c");
        if (!backgroundHeader.isEmpty()) {
            request.addHeader(WebSessionFilter.BACKGROUND_HEADER, backgroundHeader);
        }
        AtomicReference<TSolveUser> principal = new AtomicReference<>();
        AtomicReference<Object> stored = new AtomicReference<>();
        AtomicReference<Object> held = new AtomicReference<>();

        filter.doFilterInternal(request, new MockHttpServletResponse(), (req, res) -> {
            principal.set((TSolveUser)
                    SecurityContextHolder.getContext().getAuthentication().getPrincipal());
            held.set(SecurityContextHolder.getContext());
            stored.set(req.getAttribute(RequestAttributeSecurityContextRepository.DEFAULT_REQUEST_ATTR_NAME));
        });

        assertThat(principal.get().fullName()).isEqualTo(expectedName);
        assertThat(principal.get().roles()).contains(Role.ADMIN);
        assertThat(stored.get()).isSameAs(held.get());
        verify(store, times(expectedTouches)).touch("c", NOW);
    }

    static Stream<Exception> chainFailures() {
        return Stream.of(new IOException("io"), new ServletException("servlet"));
    }

    @ParameterizedTest
    @MethodSource("chainFailures")
    void rethrowsIoAndServletExceptionsFromChainInsideTenantScope(Exception failure) {
        when(store.find("c")).thenReturn(Optional.of(workspaceSession(ACME, ACCOUNT_ID, NOW, NOW)));
        AtomicReference<UUID> boundAtRead = new AtomicReference<>();
        AtomicReference<UUID> boundAtRoleRead = new AtomicReference<>();
        AtomicReference<UUID> boundInChain = new AtomicReference<>();
        when(accounts.findById(ACCOUNT_ID)).thenAnswer(invocation -> {
            boundAtRead.set(bound);
            return Optional.of(account("Alice", AccountStatus.ACTIVE));
        });
        when(roleRows.findByUserId(ACCOUNT_ID)).thenAnswer(invocation -> {
            boundAtRoleRead.set(bound);
            return List.of();
        });
        FilterChain failing = (req, res) -> {
            boundInChain.set(bound);
            if (failure instanceof IOException io) {
                throw io;
            }
            throw (ServletException) failure;
        };

        assertThatThrownBy(() -> filter.doFilterInternal(
                        request("acme.localhost", "/api/v1/me", "c"), new MockHttpServletResponse(), failing))
                .isSameAs(failure);
        assertThat(boundAtRead).hasValue(ACME);
        assertThat(boundAtRoleRead).hasValue(ACME);
        assertThat(boundInChain).hasValue(ACME);
    }
}

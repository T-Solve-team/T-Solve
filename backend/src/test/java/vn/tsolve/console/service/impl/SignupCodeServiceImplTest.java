package vn.tsolve.console.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.ErrorResponseException;
import vn.tsolve.console.config.ConsoleProperties;
import vn.tsolve.console.dto.SignupAttemptState;
import vn.tsolve.console.dto.SignupCodeCheck;
import vn.tsolve.console.entity.SignupEmailCode;
import vn.tsolve.console.exception.SignupProblem;
import vn.tsolve.console.repository.SignupEmailCodeRepository;
import vn.tsolve.identity.session.SessionTestFixtures;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.worker.dto.OutboundEmail;
import vn.tsolve.worker.service.EmailOutboxService;

class SignupCodeServiceImplTest {
    private static final Instant NOW = Instant.parse("2026-12-18T20:00:01.123456789Z");
    // PostgreSQL keeps microseconds; the service must write and compare at that precision (BUG-522).
    private static final Instant STORED = NOW.truncatedTo(ChronoUnit.MICROS);
    private static final String ADDRESS = "alice@company.test";
    private static final String IP = "192.0.2.1";
    private final SignupEmailCodeRepository codes = mock(SignupEmailCodeRepository.class);
    private final WorkspaceCatalog catalog = mock(WorkspaceCatalog.class);
    private final EmailOutboxService outbox = mock(EmailOutboxService.class);
    private final MxLookup mx = mock(MxLookup.class);
    private final SignupRateLimiter limiter = mock(SignupRateLimiter.class);
    private final SignupCodeServiceImpl service = new SignupCodeServiceImpl(
            new Binder(new MapConfigurationPropertySource(Map.of("console.signup-token-secret", "test-secret")))
                    .bind("console", ConsoleProperties.class)
                    .get(),
            codes,
            catalog,
            new TransactionTemplate(mock(PlatformTransactionManager.class)),
            Clock.fixed(NOW, ZoneOffset.UTC),
            mx,
            limiter,
            outbox,
            "https://{slug}.example.test");

    @Test
    void sendsOnlyHashesToCatalog_AC_001_1_AC_001_14() {
        when(mx.notGoogle("company.test")).thenReturn(true);
        var sent = service.request(" Alice@Company.Test ", IP);
        assertThat(sent.maskedEmail()).isEqualTo("a***@company.test");
        var saved = ArgumentCaptor.forClass(SignupEmailCode.class);
        verify(codes).replaceAndInsert(saved.capture());
        var queued = ArgumentCaptor.forClass(OutboundEmail.class);
        verify(outbox).queuePlatform(queued.capture());
        var mail = queued.getValue();
        assertThat(mail.recipient()).isEqualTo(ADDRESS);
        assertThat(mail.subject()).matches("[0-9]{6} .+");
        String code = mail.subject().substring(0, 6);
        String prefix = "https://example.test/api/v1/signups/links/";
        assertThat(mail.bodyText()).contains(code, "Verify", prefix);
        String token = mail.bodyText().split(prefix)[1].strip();
        assertThat(token).matches("[A-Za-z0-9_-]{43}");
        assertThat(saved.getValue().linkTokenHash()).isEqualTo(SessionTestFixtures.sha256Hex(token));
        assertThat(saved.getValue().codeHash()).isEqualTo(SessionTestFixtures.sha256Hex(code));
        assertThat(saved.getValue().mxNotGoogle()).isTrue();
        assertThat(saved.getValue().attemptId()).isEqualTo(sent.attemptId());
        verifyNoInteractions(catalog);
    }

    @Test
    void refusesFreeMailBeforeSending_AC_001_4() {
        assertThatThrownBy(() -> service.request("alice@GMAIL.COM", IP)).isInstanceOf(ErrorResponseException.class);
        verifyNoInteractions(codes, limiter, outbox, mx, catalog);
    }

    @Test
    void asksTheCodeLimitBeforeAnyCodeIsStoredOrSent_AC_001_5() {
        var limited = SignupProblem.limited(30);
        doThrow(limited).when(limiter).code(ADDRESS, IP);

        assertThatThrownBy(() -> service.request(ADDRESS, IP)).isSameAs(limited);

        verifyNoInteractions(codes, mx, outbox, catalog);
    }

    @Test
    void returnsBothEmailFlags_AC_001_14() {
        when(mx.notGoogle("company.test")).thenReturn(true);
        assertThat(service.check(ADDRESS, IP).mxNotGoogle()).isTrue();
        assertThat(service.check("alice@gmail.com", IP).freeMail()).isTrue();
        verifyNoInteractions(catalog, codes, outbox);
    }

    static Stream<Arguments> existingSitePaths() {
        Consumer<SignupCodeServiceImplTest> byCode = test -> {
            when(test.codes.lockAttempt(ID)).thenReturn(Optional.of(row("SENT", 0)));
            var result = test.service.verify(new SignupCodeCheck(ID.toString(), "012345"));
            assertThat(result.existingWorkspaceSite()).isEqualTo("https://team.example.test");
            assertThat(result.verificationToken()).isNull();
        };
        Consumer<SignupCodeServiceImplTest> byLink = test -> {
            when(test.codes.lockLink(SessionTestFixtures.sha256Hex("link"))).thenReturn(Optional.of(row("SENT", 0)));
            assertThat(test.service.link("link").toString())
                    .isEqualTo("/signup/link?reason=used&email=a***@company.test");
        };
        return Stream.concat(
                Stream.of(WorkspaceStatus.values()).map(status -> Arguments.of(status, byCode)),
                Stream.of(Arguments.of(WorkspaceStatus.ACTIVE, byLink)));
    }

    @ParameterizedTest
    @MethodSource("existingSitePaths")
    void consumesCodeOrLinkForExistingSite_AC_001_12(WorkspaceStatus status, Consumer<SignupCodeServiceImplTest> path) {
        when(catalog.findAll()).thenReturn(List.of(existingWorkspace(status)));

        path.accept(this);

        verify(codes).consume(ID, STORED);
    }

    static Stream<Arguments> pollCases() {
        var pending = new SignupAttemptState(false, null, null);
        return Stream.of(
                Arguments.of("unknown", null, false, 0, pending),
                Arguments.of("1-2-3-4-5", null, false, 0, pending),
                Arguments.of(UUID.randomUUID().toString(), null, false, 1, pending),
                Arguments.of(ID.toString(), row("SENT", 0, NOW.plusSeconds(580), UNTIL, null), false, 1, pending),
                Arguments.of(
                        ID.toString(),
                        row("CONSUMED", 0, NOW.plusSeconds(580), UNTIL, SessionTestFixtures.sha256Hex(TOKEN)),
                        false,
                        1,
                        pending),
                Arguments.of(ID.toString(), row("CONSUMED", 0, NOW.plusSeconds(580), null, null), false, 1, pending),
                Arguments.of(
                        ID.toString(),
                        row("CONSUMED", 0, NOW.plusSeconds(580), null, null),
                        true,
                        1,
                        new SignupAttemptState(true, null, "https://team.example.test")),
                // Expired now, with the hash its own token would have: only the expiry check refuses it.
                Arguments.of(
                        ID.toString(),
                        row(
                                "VERIFIED",
                                0,
                                NOW.plusSeconds(580),
                                STORED,
                                SessionTestFixtures.sha256Hex(SignupTokens.verification("test-secret", ID, STORED))),
                        false,
                        1,
                        pending),
                Arguments.of(
                        ID.toString(),
                        row("VERIFIED", 0, NOW.plusSeconds(580), UNTIL, "00".repeat(32)),
                        false,
                        1,
                        pending));
    }

    @ParameterizedTest
    @MethodSource("pollCases")
    void pollsAttemptStateAcrossLifecycle_AC_001_11_AC_001_12(
            String attemptId, SignupEmailCode stored, boolean hasSite, int lookups, SignupAttemptState expected) {
        if (stored != null) {
            when(codes.find(ID)).thenReturn(Optional.of(stored));
        }
        if (hasSite) {
            when(catalog.findAll()).thenReturn(List.of(existingWorkspace(WorkspaceStatus.ACTIVE)));
        }

        assertThat(service.poll(attemptId)).isEqualTo(expected);
        verify(codes, times(lookups)).find(any());
    }

    private static final UUID ID = UUID.fromString("a38a7fcf-8699-4ef6-b337-14cfbaaa6820");
    // HMAC of ID with the test secret, not a credential.
    private static final String TOKEN = "CdJJI7nm4GqTNLfyH3jZ7npv6KSF7QYw4zlowyeCQqk"; // gitleaks:allow
    private static final Instant UNTIL = Instant.parse("2026-12-18T20:30:01.123456Z");

    private static SignupEmailCode row(String state, int tries) {
        return row(
                state,
                tries,
                NOW.plusSeconds(580),
                UNTIL,
                "VERIFIED".equals(state) ? SessionTestFixtures.sha256Hex(TOKEN) : null);
    }

    private static SignupEmailCode row(
            String state, int tries, Instant expiresAt, Instant verifiedUntil, String verificationHash) {
        return new SignupEmailCode(
                ID,
                ADDRESS,
                SessionTestFixtures.sha256Hex("012345"),
                SessionTestFixtures.sha256Hex("link"),
                verificationHash,
                tries,
                NOW.minusSeconds(20),
                expiresAt,
                state,
                verifiedUntil,
                false);
    }

    private static WorkspaceSummary existingWorkspace(WorkspaceStatus status) {
        return new WorkspaceSummary(
                UUID.randomUUID(),
                "team",
                "Company",
                status,
                "COMPANY.TEST",
                Optional.empty(),
                Optional.empty(),
                Optional.empty());
    }

    @Test
    void linkAndPollReturnSameHmac_AC_001_6_AC_001_9_AC_001_11_AC_001_15() {
        when(codes.lockLink(SessionTestFixtures.sha256Hex("link"))).thenReturn(Optional.of(row("SENT", 0)));
        assertThat(service.link("link").toString()).isEqualTo("/signup/company#token=" + TOKEN);
        verify(codes).verified(ID, STORED, UNTIL, SessionTestFixtures.sha256Hex(TOKEN));
        when(codes.find(ID)).thenReturn(Optional.of(row("VERIFIED", 0)));
        assertThat(service.poll(ID.toString()).verificationToken()).isEqualTo(TOKEN);
    }

    @Test
    void correctCodeReturnsSameHmac_AC_001_6() {
        when(codes.lockAttempt(ID)).thenReturn(Optional.of(row("SENT", 0)));
        assertThat(service.verify(new SignupCodeCheck(ID.toString(), "012345")).verificationToken())
                .isEqualTo(TOKEN);
        verify(codes).verified(ID, STORED, UNTIL, SessionTestFixtures.sha256Hex(TOKEN));
    }

    @Test
    void missingCodeCannotUseTheLinkPath_AC_001_6_BUG_520() {
        when(codes.lockAttempt(ID)).thenReturn(Optional.of(row("SENT", 0)));
        assertThatThrownBy(() -> service.verify(new SignupCodeCheck(ID.toString(), null)))
                .isInstanceOf(SignupProblem.class);
        verifyNoInteractions(catalog);
    }

    @Test
    void wrongCodeFifthTimeLocks_AC_001_7() {
        for (int i = 0; i < 5; i++) {
            when(codes.lockAttempt(ID)).thenReturn(Optional.of(row("SENT", i)));
            int left = 4 - i;
            assertThatThrownBy(() -> service.verify(new SignupCodeCheck(ID.toString(), "012344")))
                    .isInstanceOfSatisfying(SignupProblem.class, p -> {
                        assertThat(p.getBody().getProperties().get("params"))
                                .isEqualTo(
                                        left == 0
                                                ? Map.of("reason", "LOCKED")
                                                : Map.of("reason", "WRONG_CODE", "triesLeft", left));
                    });
        }
        verify(codes).wrong(ID, true, STORED);
        verifyNoInteractions(catalog);
    }

    @ParameterizedTest
    @CsvSource({
        "VERIFIED, USED, false",
        "LOCKED, LOCKED, false",
        "CONSUMED, USED, false",
        "REPLACED, REPLACED, false",
        "EXPIRED, EXPIRED, false",
        "SENT, EXPIRED, true"
    })
    void rejectsInactiveCodesAndMasksLink_AC_001_8_AC_001_10(String state, String reason, boolean pastExpiry) {
        var stored = row(state, 0, pastExpiry ? STORED : NOW.plusSeconds(580), UNTIL, null);
        when(codes.lockAttempt(ID)).thenReturn(Optional.of(stored));
        when(codes.lockLink(SessionTestFixtures.sha256Hex("link"))).thenReturn(Optional.of(stored));
        assertThatThrownBy(() -> service.verify(new SignupCodeCheck(ID.toString(), "012345")))
                .isInstanceOfSatisfying(SignupProblem.class, p -> {
                    assertThat(p.getBody().getProperties().get("params")).isEqualTo(Map.of("reason", reason));
                });
        assertThat(service.link("link").toString())
                .isEqualTo("/signup/link?reason=" + reason.toLowerCase(Locale.ROOT) + "&email=a***@company.test");
        assertThat(service.link("unknown").toString()).isEqualTo("/signup/link?reason=unknown");
        verifyNoInteractions(catalog);
    }
}

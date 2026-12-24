package vn.tsolve.identity.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.persistence.Column;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionOperations;
import vn.tsolve.identity.signin.IdentityClock;

/** AC-001.12/.13/.16/.56: the Account of a sign-in is matched by the token's sub, or bound on its first sign-in. */
class AccountSubBindingTest {

    private static final Instant T0 = Instant.parse("2026-11-04T08:00:00Z");
    private static final Instant T1 = Instant.parse("2026-11-05T09:30:00Z");
    private static final String SUB_1 = "kc-sub-1";
    private static final String SUB_2 = "kc-sub-2";
    private static final String LAN = "lan@acme.example";

    /** A clock the test moves from T0 to T1. */
    private static final class MutableClock extends Clock {
        private Instant now = T0;

        void set(Instant instant) {
            now = instant;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private final AccountRepository accounts = mock(AccountRepository.class);
    private final MutableClock clock = new MutableClock();
    private final AccountSignInService service =
            new AccountSignInService(accounts, new IdentityClock(clock), TransactionOperations.withoutTransaction());

    private final Logger serviceLogger = (Logger) LoggerFactory.getLogger(AccountSignInService.class);
    private ListAppender<ILoggingEvent> logs;

    @BeforeEach
    void captureLogs() {
        logs = new ListAppender<>();
        logs.start();
        serviceLogger.addAppender(logs);
        when(accounts.findByKeycloakSub(anyString())).thenReturn(Optional.empty());
        when(accounts.findByEmail(anyString())).thenReturn(Optional.empty());
        when(accounts.bindKeycloakSub(any(UUID.class), anyString())).thenReturn(1);
    }

    @AfterEach
    void releaseLogs() {
        serviceLogger.detachAppender(logs);
    }

    private static Account account(String email, AccountStatus status, String sub) {
        Account account = new Account(email, "Old Name", status, T0.minusSeconds(3600));
        ReflectionTestUtils.setField(account, "id", UUID.randomUUID());
        if (sub != null) {
            account.bindKeycloakSub(sub);
        }
        return account;
    }

    private List<ILoggingEvent> warnings() {
        return logs.list.stream().filter(e -> e.getLevel() == Level.WARN).toList();
    }

    static Stream<Arguments> firstSignInCases() {
        return Stream.of(
                Arguments.of("normal sub ignoring email case", SUB_1, "LAN@Acme.Example"),
                Arguments.of("64-character sub at column limit", "s".repeat(64), LAN));
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("firstSignInCases")
    @DisplayName(
            "AC-001.12 / AC-001.56 / edge 134 a first sign-in binds the sub up to 64 chars without saving the whole row")
    void aFirstSignInBindsTheSubWithoutSavingWholeRow_AC_001_12_AC_001_56_edge134(
            String label, String sub, String email) {
        Account lan = account(LAN, AccountStatus.ACTIVE, null);
        when(accounts.findByEmail(LAN)).thenReturn(Optional.of(lan));

        AccountSignInService.Result result = service.signIn(sub, email, "Lan Tran");

        assertThat(result.status()).isEqualTo(AccountSignInService.Status.SIGNED_IN);
        assertThat(result.accountId()).isEqualTo(lan.getId());
        verify(accounts).findByEmail(LAN);
        verify(accounts).bindKeycloakSub(lan.getId(), sub);
        verify(accounts, never()).save(any());
    }

    @Test
    @DisplayName("AC-001.12 no Account with the sub and none with the email answers NO_ACCOUNT and changes nothing")
    void noAccountAnswersNoAccountAndChangesNothing_AC_001_12() {
        AccountSignInService.Result result = service.signIn(SUB_1, LAN, "Lan Tran");

        assertThat(result.status()).isEqualTo(AccountSignInService.Status.NO_ACCOUNT);
        assertThat(result.accountId()).isNull();
        verify(accounts, never()).save(any());
        verify(accounts, never()).bindKeycloakSub(any(UUID.class), anyString());
        assertThat(warnings()).isEmpty();
    }

    @Test
    @DisplayName("edge 119 a later sign-in matches by sub when the token email differs and keeps app_user.email")
    void aLaterSignInMatchesBySubAndKeepsTheEmail_edge119() {
        Account lan = account(LAN, AccountStatus.ACTIVE, SUB_1);
        when(accounts.findByKeycloakSub(SUB_1)).thenReturn(Optional.of(lan));

        AccountSignInService.Result result = service.signIn(SUB_1, "lan.new@acme.example", "Lan Tran");

        assertThat(result.status()).isEqualTo(AccountSignInService.Status.SIGNED_IN);
        assertThat(result.accountId()).isEqualTo(lan.getId());
        assertThat(lan.getEmail()).isEqualTo(LAN);
        assertThat(lan.getKeycloakSub()).isEqualTo(SUB_1);
        assertThat(lan.getLastSignInAt()).isEqualTo(T0);
    }

    @Test
    @DisplayName(
            "AC-001.56 an email-matched Active Account that already holds the same sub signs in without re-binding")
    void skipsBindWhenEmailMatchAlreadyHoldsSameSub_AC_001_56() {
        Account lan = account(LAN, AccountStatus.ACTIVE, SUB_1);
        when(accounts.findByEmail(LAN)).thenReturn(Optional.of(lan));

        AccountSignInService.Result result = service.signIn(SUB_1, LAN, "Lan Tran");

        assertThat(result.status()).isEqualTo(AccountSignInService.Status.SIGNED_IN);
        assertThat(result.accountId()).isEqualTo(lan.getId());
        verify(accounts, never()).bindKeycloakSub(any(UUID.class), anyString());
    }

    @Test
    @DisplayName("AC-001.16 keeps the existing full name in memory when the Account source is JIRA")
    void keepsExistingFullNameForJiraSourceAccount_AC_001_16() {
        Account lan = account(LAN, AccountStatus.ACTIVE, SUB_1);
        ReflectionTestUtils.setField(lan, "source", AccountSource.JIRA);
        when(accounts.findByKeycloakSub(SUB_1)).thenReturn(Optional.of(lan));

        AccountSignInService.Result result = service.signIn(SUB_1, LAN, "New Name");

        assertThat(result.status()).isEqualTo(AccountSignInService.Status.SIGNED_IN);
        assertThat(lan.getFullName()).isEqualTo("Old Name");
    }

    @ParameterizedTest
    @EnumSource(AccountStatus.class)
    @DisplayName(
            "AC-001.56 / edge 113 an Active or Deactivated Account matched by email that holds a different sub is refused with one WARN naming only its id")
    void anAccountHoldingAnotherSubIsRefused_AC_001_56_edge113(AccountStatus status) {
        Account lan = account(LAN, status, SUB_1);
        when(accounts.findByEmail(LAN)).thenReturn(Optional.of(lan));

        AccountSignInService.Result result = service.signIn(SUB_2, LAN, "Someone Else");

        assertThat(result.status()).isEqualTo(AccountSignInService.Status.SUB_CONFLICT);
        assertThat(result.accountId()).isEqualTo(lan.getId());
        assertThat(lan.getKeycloakSub()).isEqualTo(SUB_1);
        assertThat(lan.getFullName()).isEqualTo("Old Name");
        assertThat(lan.getFirstSignInAt()).isNull();
        assertThat(lan.getLastSignInAt()).isNull();
        verify(accounts, never()).save(any());
        verify(accounts, never()).bindKeycloakSub(any(UUID.class), anyString());
        assertThat(warnings()).hasSize(1);
        String message = warnings().get(0).getFormattedMessage();
        assertThat(message).contains(lan.getId().toString()).doesNotContain(LAN, SUB_1, SUB_2);
    }

    @Test
    @DisplayName(
            "AC-001.56 a sub bound to Account X signs in as X even when the email matches a sub-less Account Y; Y is untouched")
    void theBoundSubWinsOverAnEmailMatch_AC_001_56() {
        Account x = account("old@acme.example", AccountStatus.ACTIVE, SUB_1);
        Account y = account("new@acme.example", AccountStatus.ACTIVE, null);
        when(accounts.findByKeycloakSub(SUB_1)).thenReturn(Optional.of(x));
        when(accounts.findByEmail("new@acme.example")).thenReturn(Optional.of(y));

        AccountSignInService.Result result = service.signIn(SUB_1, "new@acme.example", "Lan Tran");

        assertThat(result.status()).isEqualTo(AccountSignInService.Status.SIGNED_IN);
        assertThat(result.accountId()).isEqualTo(x.getId());
        assertThat(y.getKeycloakSub()).isNull();
        assertThat(y.getFirstSignInAt()).isNull();
        assertThat(y.getLastSignInAt()).isNull();
        assertThat(y.getFullName()).isEqualTo("Old Name");
        verify(accounts, never()).bindKeycloakSub(eq(y.getId()), anyString());
        assertThat(warnings()).isEmpty();
    }

    @ParameterizedTest(name = "[{index}] matched by {0}")
    @ValueSource(strings = {"sub", "email on the first sign-in"})
    @DisplayName(
            "AC-001.13 a Deactivated Account is refused and not changed: matched by sub, or on its first sign-in by email (sub not bound)")
    void aDeactivatedAccountIsRefusedAndNotChanged_AC_001_13(String matchedBy) {
        Account lan;
        AccountSignInService.Result result;
        if (matchedBy.equals("sub")) {
            lan = account(LAN, AccountStatus.DEACTIVATED, SUB_1);
            when(accounts.findByKeycloakSub(SUB_1)).thenReturn(Optional.of(lan));
            result = service.signIn(SUB_1, "lan.new@acme.example", "Lan Tran");
        } else {
            lan = account(LAN, AccountStatus.DEACTIVATED, null);
            when(accounts.findByEmail(LAN)).thenReturn(Optional.of(lan));
            result = service.signIn(SUB_1, LAN, "Lan Tran");
        }

        assertThat(result.status()).isEqualTo(AccountSignInService.Status.DEACTIVATED);
        assertThat(result.accountId()).isEqualTo(lan.getId());
        assertThat(lan.getFullName()).isEqualTo("Old Name");
        assertThat(lan.getFirstSignInAt()).isNull();
        assertThat(lan.getLastSignInAt()).isNull();
        verify(accounts, never()).save(any());
        verify(accounts, never()).bindKeycloakSub(any(UUID.class), anyString());
        assertThat(lan.getKeycloakSub()).isEqualTo(matchedBy.equals("sub") ? SUB_1 : null);
    }

    @Test
    @DisplayName(
            "AC-001.16 the first sign-in sets the full name and both times; a later sign-in by sub moves only the last time")
    void theFirstSignInSetsBothTimesAndALaterOneMovesOnlyTheLast_AC_001_16() {
        Account lan = account(LAN, AccountStatus.ACTIVE, null);
        when(accounts.findByEmail(LAN)).thenReturn(Optional.of(lan));

        service.signIn(SUB_1, LAN, "Lan Tran");

        assertThat(lan.getFullName()).isEqualTo("Lan Tran");
        assertThat(lan.getFirstSignInAt()).isEqualTo(T0);
        assertThat(lan.getLastSignInAt()).isEqualTo(T0);

        clock.set(T1);
        when(accounts.findByKeycloakSub(SUB_1)).thenReturn(Optional.of(lan));
        AccountSignInService.Result later = service.signIn(SUB_1, "lan.new@acme.example", "Lan T.");

        assertThat(later.status()).isEqualTo(AccountSignInService.Status.SIGNED_IN);
        assertThat(lan.getFullName()).isEqualTo("Lan T.");
        assertThat(lan.getFirstSignInAt()).isEqualTo(T0);
        assertThat(lan.getLastSignInAt()).isEqualTo(T1);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {"zeroRowsNoReload", "zeroRowsStillActive", "uniqueIndexViolation", "nullTransactionResult"})
    @DisplayName(
            "AC-001.56 / edge 131 when the conditional bind fails or loses a race the result is SUB_CONFLICT with one WARN naming only the id")
    void aFailedBindIsASubConflict_AC_001_56_edge131(String reason) {
        Account lan = account(LAN, AccountStatus.ACTIVE, null);
        when(accounts.findByEmail(LAN)).thenReturn(Optional.of(lan));
        AccountSignInService target = service;
        switch (reason) {
            case "zeroRowsNoReload" ->
                when(accounts.bindKeycloakSub(lan.getId(), SUB_2)).thenReturn(0);
            case "zeroRowsStillActive" -> {
                when(accounts.bindKeycloakSub(lan.getId(), SUB_2)).thenReturn(0);
                when(accounts.findById(lan.getId())).thenReturn(Optional.of(lan));
            }
            case "uniqueIndexViolation" ->
                when(accounts.bindKeycloakSub(lan.getId(), SUB_2))
                        .thenThrow(new DataIntegrityViolationException(
                                "duplicate key value violates unique constraint \"uq_app_user_keycloak_sub\""));
            case "nullTransactionResult" -> {
                TransactionOperations nullTx = mock(TransactionOperations.class);
                when(nullTx.execute(any(TransactionCallback.class))).thenReturn(null);
                target = new AccountSignInService(accounts, new IdentityClock(clock), nullTx);
            }
            default -> throw new AssertionError(reason);
        }

        AccountSignInService.Result result = target.signIn(SUB_2, LAN, "Lan Tran");

        assertThat(result.status()).isEqualTo(AccountSignInService.Status.SUB_CONFLICT);
        assertThat(result.accountId()).isEqualTo(lan.getId());
        assertThat(lan.getKeycloakSub()).isNull();
        assertThat(lan.getLastSignInAt()).isNull();
        verify(accounts, never()).save(any());
        assertThat(warnings()).hasSize(1);
        String message = warnings().get(0).getFormattedMessage();
        assertThat(message).contains(lan.getId().toString()).doesNotContain(LAN, SUB_1, SUB_2);
    }

    static Stream<String> unusableSubs() {
        return Stream.of(null, "", " ", "   ", "\t", "\u00A0", "s".repeat(65));
    }

    @ParameterizedTest(name = "[{index}] sub = \"{0}\"")
    @MethodSource("unusableSubs")
    @DisplayName(
            "AC-001.56 / edge 133 / I1 a null, blank or over-long sub is refused before any lookup: NO_ACCOUNT, nothing read, saved or logged")
    void unusableSubIsRefusedBeforeAnyLookup_AC_001_56_edge133(String sub) {
        AccountSignInService.Result result = service.signIn(sub, LAN, "Lan Tran");

        assertThat(result.status()).isEqualTo(AccountSignInService.Status.NO_ACCOUNT);
        assertThat(result.accountId()).isNull();
        verifyNoInteractions(accounts);
        assertThat(warnings()).isEmpty();
        assertThat(logs.list).isEmpty();
    }

    @Test
    @DisplayName(
            "AC-001.13 / I2 when the bind changes no row because the Account was deactivated meanwhile the result is DEACTIVATED, not SUB_CONFLICT, and nothing is saved")
    void aBindLostToADeactivationIsDeactivated_AC_001_13() {
        Account stale = account(LAN, AccountStatus.ACTIVE, null);
        Account reloaded = account(LAN, AccountStatus.DEACTIVATED, null);
        ReflectionTestUtils.setField(reloaded, "id", stale.getId());
        when(accounts.findByEmail(LAN)).thenReturn(Optional.of(stale), Optional.of(reloaded));
        when(accounts.findById(stale.getId())).thenReturn(Optional.of(reloaded));
        when(accounts.bindKeycloakSub(stale.getId(), SUB_1)).thenReturn(0);

        AccountSignInService.Result result = service.signIn(SUB_1, LAN, "Lan Tran");

        assertThat(result.status()).isEqualTo(AccountSignInService.Status.DEACTIVATED);
        assertThat(result.accountId()).isEqualTo(stale.getId());
        assertThat(reloaded.getKeycloakSub()).isNull();
        assertThat(stale.getKeycloakSub()).isNull();
        assertThat(stale.getLastSignInAt()).isNull();
        verify(accounts, never()).save(any());
        assertThat(warnings()).isEmpty();
    }

    @Test
    @DisplayName("M1 the TransactionOperations is a required constructor argument, not an optional setter")
    void theTransactionOperationsIsAConstructorArgument_M1() {
        assertThat(AccountSignInService.class.getConstructors())
                .singleElement()
                .satisfies(c -> assertThat(c.getParameterTypes()).contains(TransactionOperations.class));
        assertThat(AccountSignInService.class.getDeclaredMethods())
                .extracting(Method::getName)
                .doesNotContain("setTransactions");
    }

    @Test
    @DisplayName("M2 the keycloak_sub column is not updatable and bindKeycloakSub is not public")
    void entitySubColumnAndBindAreRestricted_M2() throws Exception {
        Column column = Account.class.getDeclaredField("keycloakSub").getAnnotation(Column.class);
        int modifiers =
                Account.class.getDeclaredMethod("bindKeycloakSub", String.class).getModifiers();

        assertThat(column.updatable()).isFalse();
        assertThat(Modifier.isPublic(modifiers)).isFalse();
    }
}

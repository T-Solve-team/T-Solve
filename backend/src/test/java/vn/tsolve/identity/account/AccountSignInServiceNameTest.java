package vn.tsolve.identity.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.transaction.support.TransactionOperations;
import vn.tsolve.identity.signin.IdentityClock;

class AccountSignInServiceNameTest {

    private static final Instant NOW = Instant.parse("2026-11-04T08:00:00Z");

    /** The Database Tables PDF column is full_name VARCHAR(100); the limit counts code points, not UTF-16 units. */
    private static final int COLUMN = 100;

    private final AccountRepository accounts = mock(AccountRepository.class);
    private final AccountSignInService service = new AccountSignInService(
            accounts, new IdentityClock(Clock.fixed(NOW, ZoneOffset.UTC)), TransactionOperations.withoutTransaction());

    private Account signInWithName(String name) {
        Account lan = new Account("lan@acme.example", "Old Name", AccountStatus.ACTIVE, NOW.minusSeconds(60));
        when(accounts.findByEmail(any())).thenReturn(Optional.of(lan));
        when(accounts.bindKeycloakSub(any(), any())).thenReturn(1);
        AccountSignInService.Result result = service.signIn("kc-sub-1", "lan@acme.example", name);
        assertThat(result.status()).isEqualTo(AccountSignInService.Status.SIGNED_IN);
        return lan;
    }

    private static String grinning(int count) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < count; i++) {
            text.appendCodePoint(0x1F600);
        }
        return text.toString();
    }

    static Stream<Arguments> unusableNames() {
        return Stream.of(
                Arguments.of("null", null),
                Arguments.of("101 ASCII chars", "x".repeat(COLUMN + 1)),
                Arguments.of("101 non-BMP code points", grinning(COLUMN + 1)),
                Arguments.of("NBSP only", "\u00A0"),
                Arguments.of("U+3000 only", "\u3000"),
                Arguments.of("mixed Unicode spaces", "\u3000\u00A0 "));
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("unusableNames")
    @DisplayName(
            "AC-001.16 / Q2 keeps the old full name when the claim is null, blank Unicode spaces or over 100 code points")
    void keepsTheOldNameWhenClaimIsUnusable_AC_001_16(String label, String claim) {
        Account lan = signInWithName(claim);

        assertThat(lan.getFullName()).isEqualTo("Old Name");
        assertThat(lan.getLastSignInAt()).isEqualTo(NOW);
    }

    static Stream<Arguments> usableNames() {
        String hundredAscii = "y".repeat(COLUMN);
        String hundredNonBmp = grinning(COLUMN);
        return Stream.of(
                Arguments.of("100 ASCII chars", hundredAscii, hundredAscii),
                Arguments.of("100 non-BMP code points (200 UTF-16 units)", hundredNonBmp, hundredNonBmp),
                Arguments.of("leading and trailing Unicode spaces", " \u00A0Lan Tran\u3000 ", "Lan Tran"));
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("usableNames")
    @DisplayName("AC-001.16 stores a trimmed usable name up to 100 code points")
    void storesUsableNameUpToColumnLimit_AC_001_16(String label, String claim, String expected) {
        Account lan = signInWithName(claim);

        assertThat(lan.getFullName()).isEqualTo(expected);
        assertThat(lan.getLastSignInAt()).isEqualTo(NOW);
    }
}

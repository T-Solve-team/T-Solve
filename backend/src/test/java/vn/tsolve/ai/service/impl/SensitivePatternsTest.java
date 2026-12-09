package vn.tsolve.ai.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import vn.tsolve.ai.dto.SensitiveKind;

class SensitivePatternsTest {

    @ParameterizedTest
    @MethodSource("patternExamples")
    void AC_008_1_detectsWholeS1MatchesAndRejectsNearMisses(SensitiveKind kind, String match, String nearMiss) {
        String text = "Chi tiết:\n" + match + "\nfurther details";

        assertThat(SensitivePatterns.find(text))
                .filteredOn(found -> found.kind() == kind)
                .singleElement()
                .satisfies(found ->
                        assertThat(text.substring(found.start(), found.end())).isEqualTo(match));
        assertThat(SensitivePatterns.find(nearMiss)).noneMatch(found -> found.kind() == kind);
    }

    @ParameterizedTest
    @ValueSource(strings = {"access_token=", "client_secret=", "SECRET_KEY=", "aws_secret_access_key=", "x-api-key: "})
    void AC_008_1_detectsPrefixedSecretNames_BUG_435(String assignment) {
        String text = assignment + "abcdefghijklmnopqrst";

        assertThat(SensitivePatterns.find(text))
                .containsExactly(new SensitivePatterns.Match(SensitiveKind.API_KEY_OR_TOKEN, 0, text.length()));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "monkey business",
                "tokenization is fine",
                "access_token abcdefghijklmnopqrst",
                "x-api-key: abcdefghijklmno"
            })
    void AC_008_1_requiresSeparatorAndLongValueForPrefixedSecretNames_BUG_435(String text) {
        assertThat(SensitivePatterns.find(text)).isEmpty();
    }

    @Test
    void AC_008_1_keepsTwoKindsForTheSameDigitRun() {
        assertThat(SensitivePatterns.find("841234567890"))
                .extracting(SensitivePatterns.Match::kind)
                .containsExactlyInAnyOrder(SensitiveKind.PHONE_NUMBER, SensitiveKind.NATIONAL_ID);
    }

    private static Stream<Arguments> patternExamples() {
        return Stream.of(
                Arguments.of(SensitiveKind.PASSWORD, "PassWD = sample-pass", "password:   "),
                Arguments.of(SensitiveKind.PASSWORD, "PWD:sample-pass", "notpassword: sample-pass"),
                Arguments.of(SensitiveKind.PASSWORD, "MẬT KHẨU: sample-pass", "mật khẩu dụng: sample-pass"),
                Arguments.of(SensitiveKind.PASSWORD, "mat khau=sample-pass", "mat khau sample-pass"),
                Arguments.of(SensitiveKind.API_KEY_OR_TOKEN, "Bearer example-token", "Bearer   "),
                Arguments.of(SensitiveKind.API_KEY_OR_TOKEN, "eyJabc.def-ghi.jkl_mno", "eyJabc.def-ghi."),
                Arguments.of(SensitiveKind.API_KEY_OR_TOKEN, "AKIA" + "Z1".repeat(8), "AKIA" + "Z1".repeat(7)),
                Arguments.of(SensitiveKind.API_KEY_OR_TOKEN, "ghp_" + "x".repeat(36), "ghp_" + "x".repeat(35)),
                Arguments.of(SensitiveKind.API_KEY_OR_TOKEN, "ATATT" + "x".repeat(20), "ATATT" + "x".repeat(19)),
                Arguments.of(SensitiveKind.API_KEY_OR_TOKEN, "API_KEY : " + "x".repeat(16), "secret=" + "x".repeat(15)),
                Arguments.of(
                        SensitiveKind.PRIVATE_KEY, "-----BEGIN OPENSSH PRIVATE KEY-----", "-----BEGIN PUBLIC KEY-----"),
                Arguments.of(
                        SensitiveKind.CONNECTION_STRING,
                        "postgresql://example:pass@db.local:5432/demo?ssl=true",
                        "postgresql://example@db.local"),
                Arguments.of(SensitiveKind.EMAIL, "demo+alerts@example.com", "demo@localhost"),
                Arguments.of(SensitiveKind.PHONE_NUMBER, "+84 912.345-678", "10912345678"),
                Arguments.of(SensitiveKind.NATIONAL_ID, "123456789012", "12345678901"),
                Arguments.of(SensitiveKind.NATIONAL_ID, "123456789", "1234567890123"),
                Arguments.of(SensitiveKind.CARD_NUMBER, "4111-1111 1111-1111", "4111-1111 1111-1112"),
                Arguments.of(SensitiveKind.CARD_NUMBER, "0000000000000", "00000000000000000000"),
                Arguments.of(SensitiveKind.CARD_NUMBER, "0000-0000-0000-0000-000", "0000-0000-0000-0000-0000"),
                Arguments.of(SensitiveKind.INTERNAL_IP, "10.255.0.1", "10.256.0.1"),
                Arguments.of(SensitiveKind.INTERNAL_IP, "172.16.0.1", "172.15.0.1"),
                Arguments.of(SensitiveKind.INTERNAL_IP, "172.31.255.255", "172.32.0.1"),
                Arguments.of(SensitiveKind.INTERNAL_IP, "192.168.0.1", "192.169.0.1"),
                Arguments.of(SensitiveKind.HOST_NAME, "db-1.prod.local", "db-1.prod.local.net"),
                Arguments.of(SensitiveKind.HOST_NAME, "api.internal", "api.internals"),
                Arguments.of(SensitiveKind.HOST_NAME, "backup.corp", "backup.example.com"),
                Arguments.of(SensitiveKind.HOST_NAME, "edge.lan", "edge.lan-2"));
    }
}

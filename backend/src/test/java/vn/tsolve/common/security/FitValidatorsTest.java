package vn.tsolve.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;

class FitValidatorsTest {

    private final OAuth2TokenValidator<Jwt> validator = FitValidators.forApp(FitTokens.APP_ID);

    static Stream<UnaryOperator<Jwt.Builder>> validFits() {
        return Stream.of(b -> b, b -> b.notBefore(Instant.now().plusSeconds(30)));
    }

    @ParameterizedTest
    @MethodSource("validFits")
    void acceptsValidFit_AC_001_1_AC_001_5(UnaryOperator<Jwt.Builder> change) {
        assertThat(validator.validate(fit(change)).hasErrors()).isFalse();
    }

    static Stream<UnaryOperator<Jwt.Builder>> invalidFits() {
        Instant past = Instant.now().minusSeconds(600);
        return Stream.of(
                b -> b.issuer("someone-else"),
                b -> b.audience(List.of("ari:cloud:ecosystem::app/other")),
                b -> b.claims(claims -> claims.remove("aud")),
                b -> b.issuedAt(past.minusSeconds(60)).expiresAt(past),
                b -> b.notBefore(Instant.now().plusSeconds(120)),
                b -> b.claims(claims -> claims.remove("context")),
                b -> b.claim("context", Map.of()),
                b -> b.claim("context", Map.of("cloudId", "   ")));
    }

    @ParameterizedTest
    @MethodSource("invalidFits")
    void rejectsInvalidFit_AC_001_4_AC_001_5(UnaryOperator<Jwt.Builder> change) {
        assertThat(validator.validate(fit(change)).hasErrors()).isTrue();
    }

    private static Jwt fit(UnaryOperator<Jwt.Builder> change) {
        Instant now = Instant.now();
        Jwt.Builder builder = Jwt.withTokenValue("fit")
                .header("alg", "RS256")
                .issuer(FitValidators.ISSUER)
                .audience(List.of(FitTokens.APP_ID))
                .issuedAt(now.minusSeconds(5))
                .notBefore(now.minusSeconds(5))
                .expiresAt(now.plusSeconds(300))
                .claim("context", Map.of("cloudId", FitTokens.CLOUD_ID));
        return change.apply(builder).build();
    }
}

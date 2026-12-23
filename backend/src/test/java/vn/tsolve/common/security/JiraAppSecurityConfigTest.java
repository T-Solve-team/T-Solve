package vn.tsolve.common.security;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nimbusds.jose.JOSEException;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** The FIT chain end to end, with a JWKS of local test keys standing in for Atlassian's. */
@WebMvcTest(controllers = JiraAppSecurityConfigTest.ProbeController.class)
@Import({
    JiraAppSecurityConfig.class,
    SecurityConfig.class,
    JiraAppSecurityConfigTest.TestDecoder.class,
    JiraAppSecurityConfigTest.ProbeController.class
})
class JiraAppSecurityConfigTest {

    private static final String URL = "/api/v1/jira-app/probe";

    @Autowired
    private MockMvc mvc;

    @Test
    void passesValidFitWithCloudIdToHandler_AC_001_1() throws Exception {
        mvc.perform(post(URL).header("Authorization", "Bearer " + FitTokens.sign(b -> b)))
                .andExpect(status().isOk())
                .andExpect(content().string(FitTokens.CLOUD_ID));
    }

    static Stream<MockHttpServletRequestBuilder> rejectedFitRequests() {
        Instant past = Instant.now().minusSeconds(600);
        String expired = FitTokens.sign(b -> b.issueTime(Date.from(past.minusSeconds(60)))
                .notBeforeTime(Date.from(past.minusSeconds(60)))
                .expirationTime(Date.from(past)));
        return Stream.of(
                post(URL),
                post(URL).header("Authorization", "Basic dXNlcjpwYXNz"),
                post(URL).header("Authorization", "Bearer " + FitTokens.sign(FitTokens.OTHER_KEY, b -> b)),
                post(URL).header("Authorization", "Bearer " + FitTokens.signHs256WithPublicKey()),
                post(URL)
                        .header(
                                "Authorization",
                                "Bearer " + FitTokens.sign(b -> b.audience(List.of("ari:cloud:ecosystem::app/other")))),
                post(URL).header("Authorization", "Bearer " + FitTokens.sign(b -> b.claim("context", Map.of()))),
                post(URL).header("Authorization", "Bearer " + expired));
    }

    @ParameterizedTest
    @MethodSource("rejectedFitRequests")
    void rejectsInvalidOrMissingFit_AC_001_2_AC_001_3_AC_001_4_AC_001_5(MockHttpServletRequestBuilder request)
            throws Exception {
        mvc.perform(request)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG08"));
    }

    @Test
    void keepsTokenOutOfErrorResponse_AC_001_7_BUG_110() throws Exception {
        String fit = FitTokens.sign(b -> b.audience(List.of("ari:cloud:ecosystem::app/other")));
        mvc.perform(post(URL).header("Authorization", "Bearer " + fit))
                .andExpect(content().string(not(containsString(fit))))
                .andExpect(jsonPath("$.detail").value("You do not have permission to access this page."))
                .andExpect(jsonPath("$.params").isMap())
                .andExpect(jsonPath("$.instance").value(URL));
    }

    @Test
    void answers503WhenJwksUnavailable_AC_001_8() throws Exception {
        mvc.perform(post(URL).header("Authorization", "Bearer " + TestDecoder.JWKS_DOWN))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("MSG06"));
    }

    @RestController
    static class ProbeController {

        @PreAuthorize("hasRole('" + Roles.JIRA_APP + "')")
        @PostMapping(URL)
        String probe(@AuthenticationPrincipal JiraAppPrincipal principal) {
            return principal.cloudId();
        }
    }

    /** The production decoder's settings, with the local test key in place of Atlassian's JWKS. */
    @TestConfiguration
    static class TestDecoder {

        static final String JWKS_DOWN = "jwks-down";

        @Bean
        JwtDecoder fitJwtDecoder() throws JOSEException {
            NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(FitTokens.KEY.toRSAPublicKey())
                    .signatureAlgorithm(SignatureAlgorithm.RS256)
                    .build();
            decoder.setJwtValidator(FitValidators.forApp(FitTokens.APP_ID));
            return token -> {
                if (JWKS_DOWN.equals(token)) {
                    throw new JwtException("Couldn't retrieve remote JWK set");
                }
                return decoder.decode(token);
            };
        }
    }
}

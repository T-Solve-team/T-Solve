package vn.tsolve.console.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.security.SecurityConfig;

@WebMvcTest(
        controllers = SignupSecurityConfigTest.SignupProbe.class,
        properties = "TSOLVE_SITE_ORIGIN_TEMPLATE=https://{slug}.tsolve.test")
@Import({
    SignupSecurityConfig.class,
    SecurityConfig.class,
    GlobalExceptionHandler.class,
    SignupSecurityConfigTest.SignupProbe.class
})
class SignupSecurityConfigTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void servesTheBaseDomainWithoutSessionOrCsrf_AC_011_2() throws Exception {
        mvc.perform(post("/api/v1/signups/probe").header("Host", "tsolve.test"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Set-Cookie"));
    }

    @Test
    void answers404OnAWorkspaceSite_AC_011_2() throws Exception {
        mvc.perform(post("/api/v1/signups/probe").header("Host", "bluefin.tsolve.test"))
                .andExpect(status().isNotFound());
    }

    @Test
    void namesNoBaseDomainWithoutTheSiteTemplate_AC_011_2() {
        assertThat(SignupSecurityConfig.hostsOrNull("")).isNull();
        assertThat(SignupSecurityConfig.hostsOrNull("https://{slug}.tsolve.test"))
                .isNotNull();
    }

    /** Stands in for the sign-up endpoints of Tasks 9 to 13. */
    @RestController
    static class SignupProbe {
        @PostMapping("/api/v1/signups/probe")
        String probe() {
            return "ok";
        }
    }
}

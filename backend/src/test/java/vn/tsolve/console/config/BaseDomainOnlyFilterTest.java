package vn.tsolve.console.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import vn.tsolve.common.security.SecurityProblemWriter;
import vn.tsolve.platform.web.HostClassifier;

class BaseDomainOnlyFilterTest {

    private static final HostClassifier HOSTS = HostClassifier.fromTemplate("https://{slug}.tsolve.test");
    private static final SecurityProblemWriter PROBLEMS = new SecurityProblemWriter(new ObjectMapper());

    @Test
    void servesTheSignupApiOnTheBaseDomain_AC_011_2() throws Exception {
        var chain = new MockFilterChain();
        var response = new MockHttpServletResponse();

        new BaseDomainOnlyFilter(HOSTS, PROBLEMS).doFilter(request("TSolve.test:443"), response, chain);

        assertThat(chain.getRequest()).isNotNull();
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"bluefin.tsolve.test", "admin.tsolve.test", "login.tsolve.test", "api.tsolve.test", "x.test"})
    void answers404OnAnyOtherHost_AC_011_2(String host) throws Exception {
        var chain = new MockFilterChain();
        var response = new MockHttpServletResponse();

        new BaseDomainOnlyFilter(HOSTS, PROBLEMS).doFilter(request(host), response, chain);

        assertThat(chain.getRequest()).isNull();
        assertThat(response.getStatus()).isEqualTo(404);
    }

    @Test
    void refusesEveryHostWithoutABaseDomain_AC_011_2() throws Exception {
        var chain = new MockFilterChain();
        var response = new MockHttpServletResponse();

        new BaseDomainOnlyFilter(null, PROBLEMS).doFilter(request("tsolve.test"), response, chain);

        assertThat(chain.getRequest()).isNull();
        assertThat(response.getStatus()).isEqualTo(404);
    }

    private static MockHttpServletRequest request(String host) {
        var request = new MockHttpServletRequest("POST", "/api/v1/signups/codes");
        request.addHeader("Host", host);
        return request;
    }
}

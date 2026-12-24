package vn.tsolve.console.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import vn.tsolve.common.security.SecurityProblemWriter;
import vn.tsolve.platform.web.HostClassifier;

class BaseDomainOnlyFilterTest {

    private static final HostClassifier HOSTS = HostClassifier.fromTemplate("https://{slug}.tsolve.test");
    private static final SecurityProblemWriter PROBLEMS = new SecurityProblemWriter(new ObjectMapper());

    static Stream<Arguments> refusedHosts() {
        return Stream.of(Arguments.of(HOSTS, "bluefin.tsolve.test"), Arguments.of(null, "tsolve.test"));
    }

    @ParameterizedTest
    @MethodSource("refusedHosts")
    void answers404WhenHostIsNotBaseDomainOrUnconfigured_AC_011_2(HostClassifier hosts, String host) throws Exception {
        var chain = new MockFilterChain();
        var response = new MockHttpServletResponse();

        new BaseDomainOnlyFilter(hosts, PROBLEMS).doFilter(request(host), response, chain);

        assertThat(chain.getRequest()).isNull();
        assertThat(response.getStatus()).isEqualTo(404);
    }

    private static MockHttpServletRequest request(String host) {
        var request = new MockHttpServletRequest("POST", "/api/v1/signups/codes");
        request.addHeader("Host", host);
        return request;
    }

    @Test
    void omitsLinkFromWrongHostProblem_AC_001_10_BUG_519() throws Exception {
        var request = request("bluefin.tsolve.test");
        request.setRequestURI("/api/v1/signups/links/private-token");
        var response = new MockHttpServletResponse();
        new BaseDomainOnlyFilter(HOSTS, PROBLEMS).doFilter(request, response, new MockFilterChain());
        assertThat(response.getContentAsString()).doesNotContain("private-token");
    }
}

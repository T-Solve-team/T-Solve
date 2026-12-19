package vn.tsolve.console.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import vn.tsolve.common.security.SecurityProblemWriter;
import vn.tsolve.platform.web.HostClassifier;

class BaseDomainOnlyFilterTest {

    private static final HostClassifier HOSTS = HostClassifier.fromTemplate("https://{slug}.tsolve.test");
    private static final SecurityProblemWriter PROBLEMS = new SecurityProblemWriter(new ObjectMapper());

    @Test
    void answers404OnAnyOtherHost_AC_011_2() throws Exception {
        var chain = new MockFilterChain();
        var response = new MockHttpServletResponse();

        new BaseDomainOnlyFilter(HOSTS, PROBLEMS).doFilter(request("bluefin.tsolve.test"), response, chain);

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

    @Test
    void omitsLinkFromWrongHostProblem_AC_001_10_BUG_518() throws Exception {
        var request = request("bluefin.tsolve.test");
        request.setRequestURI("/api/v1/signups/links/private-token");
        var response = new MockHttpServletResponse();
        new BaseDomainOnlyFilter(HOSTS, PROBLEMS).doFilter(request, response, new MockFilterChain());
        assertThat(response.getContentAsString()).doesNotContain("private-token");
    }
}

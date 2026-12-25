package vn.tsolve.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.json.ProblemDetailJacksonMixin;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class SecurityProblemWriterTest {

    @ParameterizedTest
    @CsvSource({
        "FORBIDDEN, MSG08, You do not have permission to access this page.",
        "FORBIDDEN, MSG10, Your T-Solve account has been deactivated. Please contact your Admin."
    })
    void includesCanonicalCodeAndParams_BUG_110(HttpStatus status, String code, String expectedDetail)
            throws Exception {
        var mapper = new ObjectMapper().addMixIn(ProblemDetail.class, ProblemDetailJacksonMixin.class);
        var response = new MockHttpServletResponse();
        var request = new MockHttpServletRequest("GET", "/api/probe");
        request.setQueryString("token=private-test-token");

        new SecurityProblemWriter(mapper).write(request, response, status, code);

        var body = mapper.readTree(response.getContentAsByteArray());
        assertThat(response.getStatus()).isEqualTo(status.value());
        assertThat(body.path("code").asText()).isEqualTo(code);
        assertThat(body.path("detail").asText()).isEqualTo(expectedDetail);
        assertThat(body.has("params")).isTrue();
        assertThat(body.path("params").size()).isZero();
        assertThat(body.path("instance").asText()).isEqualTo("/api/probe");
        assertThat(response.getContentAsString()).doesNotContain("private-test-token");
    }
}

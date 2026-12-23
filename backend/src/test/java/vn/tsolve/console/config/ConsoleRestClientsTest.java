package vn.tsolve.console.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClient;

class ConsoleRestClientsTest {

    @Test
    void boundsEachPrometheusQueryTo5Seconds_E10() {
        var properties = new ConsoleProperties(
                List.of(),
                10,
                5,
                60,
                5,
                10,
                30,
                30,
                30,
                10,
                0.05,
                24,
                300,
                100,
                30,
                null,
                "http://prometheus.test",
                null,
                null,
                null);

        RestClient.Builder builder = new ConsoleRestClients().prometheusRestClientBuilder(properties);

        Object factory = ReflectionTestUtils.getField(builder, "requestFactory");
        assertThat(factory).isInstanceOf(SimpleClientHttpRequestFactory.class);
        assertThat(ReflectionTestUtils.getField(factory, "connectTimeout")).isEqualTo(5000);
        assertThat(ReflectionTestUtils.getField(factory, "readTimeout")).isEqualTo(5000);
        assertThat(ReflectionTestUtils.getField(builder, "baseUrl")).isEqualTo("http://prometheus.test");
    }
}

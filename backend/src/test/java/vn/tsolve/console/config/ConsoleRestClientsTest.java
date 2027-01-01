package vn.tsolve.console.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClient;

class ConsoleRestClientsTest {

    @ParameterizedTest
    @CsvSource(
            value = {"' http://prometheus.test ', http://prometheus.test", "NULL, ''"},
            nullValues = "NULL")
    void boundsEachPrometheusQueryTo5Seconds_E10(String url, String expectedBaseUrl) {
        var properties = new ConsoleProperties(
                List.of(), 10, 5, 60, 5, 10, 30, 30, 30, 10, 0.05, 20, 24, 300, 100, 30, null, url, null, null, null, 3,
                15);
        var clients = new ConsoleRestClients();

        RestClient.Builder builder = clients.prometheusRestClientBuilder(properties);

        Object factory = ReflectionTestUtils.getField(builder, "requestFactory");
        assertThat(factory).isInstanceOf(SimpleClientHttpRequestFactory.class);
        assertThat(ReflectionTestUtils.getField(factory, "connectTimeout")).isEqualTo(5000);
        assertThat(ReflectionTestUtils.getField(factory, "readTimeout")).isEqualTo(5000);
        assertThat(ReflectionTestUtils.getField(builder, "baseUrl")).isEqualTo(expectedBaseUrl);
        clients.prometheusLoadReader(properties);
    }
}

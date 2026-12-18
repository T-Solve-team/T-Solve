package vn.tsolve.console.config;

import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import vn.tsolve.console.service.impl.PrometheusLoadReader;

/** The Console's outbound HTTP: Prometheus, each query bounded to 5 s (E10). */
@Configuration(proxyBeanMethods = false)
@ConditionalOnExpression(ConsoleCatalog.CONFIGURED)
public class ConsoleRestClients {

    private static final Duration PROMETHEUS_TIMEOUT = Duration.ofSeconds(5);

    @Bean
    PrometheusLoadReader prometheusLoadReader(ConsoleProperties properties) {
        return new PrometheusLoadReader(prometheusRestClientBuilder(properties), properties);
    }

    // Not a bean: a RestClient.Builder bean would replace Boot's shared one.
    public RestClient.Builder prometheusRestClientBuilder(ConsoleProperties properties) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(PROMETHEUS_TIMEOUT);
        factory.setReadTimeout(PROMETHEUS_TIMEOUT);
        String url = properties.prometheusUrl();
        return RestClient.builder().requestFactory(factory).baseUrl(url == null ? "" : url.strip());
    }
}

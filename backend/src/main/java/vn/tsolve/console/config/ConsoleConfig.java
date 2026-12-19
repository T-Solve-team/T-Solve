package vn.tsolve.console.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The Console's settings, and the start-up check of the Grafana link (AC-007.10). */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ConsoleProperties.class)
public class ConsoleConfig {

    private static final Logger LOG = LoggerFactory.getLogger(ConsoleConfig.class);

    @Bean
    @ConditionalOnExpression(ConsoleCatalog.CONFIGURED)
    SmartInitializingSingleton signupSecretCheck(ConsoleProperties properties) {
        return () -> {
            if (properties.signupTokenSecret() == null
                    || properties.signupTokenSecret().isBlank()) {
                throw new IllegalStateException("SIGNUP_TOKEN_SECRET is required");
            }
        };
    }

    @Bean
    SmartInitializingSingleton grafanaLinkCheck(ConsoleProperties properties) {
        return () -> warnWithoutGrafanaLink(properties);
    }

    /** One WARN naming the variable; the Console works on without the link. */
    static boolean warnWithoutGrafanaLink(ConsoleProperties properties) {
        if (properties.hasGrafanaLink()) {
            return false;
        }
        LOG.warn(
                "GRAFANA_TENANT_DASHBOARD_URL is not set or holds no {}: the Console shows no Grafana link",
                ConsoleProperties.SITE_NAME_TOKEN);
        return true;
    }
}

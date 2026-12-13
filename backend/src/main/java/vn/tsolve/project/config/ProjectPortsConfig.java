package vn.tsolve.project.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import vn.tsolve.project.service.JiraSyncRequests;
import vn.tsolve.project.service.impl.LoggingJiraSyncRequests;

/** Fallback bean configuration for project-integration ports awaiting an identity adapter (design W2). */
@Configuration
public class ProjectPortsConfig {
    @Bean
    @ConditionalOnMissingBean(JiraSyncRequests.class)
    public JiraSyncRequests jiraSyncRequests() {
        return new LoggingJiraSyncRequests();
    }
}

package vn.tsolve.triage.service.impl;

import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import vn.tsolve.triage.dto.AssistSetting;
import vn.tsolve.triage.service.AssistSettings;

public class StandInAssistSettings implements AssistSettings {
    @Configuration(proxyBeanMethods = false)
    static class Fallback {
        @Bean
        @ConditionalOnMissingBean(AssistSettings.class)
        AssistSettings standInAssistSettings() {
            return new StandInAssistSettings();
        }
    }

    @Override
    public AssistSetting of(UUID projectId) {
        return new AssistSetting(true, null);
    }
}

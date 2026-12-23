package vn.tsolve.project.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.project.repository.ProjectSettingsRepository;
import vn.tsolve.project.service.ProjectPeople;
import vn.tsolve.review.service.NeedsUpdateThresholds;
import vn.tsolve.tracker.service.AutoCloseSettings;
import vn.tsolve.tracker.service.ProjectResolvers;
import vn.tsolve.triage.service.AssistSettings;

class ProjectAssistPortsContextTest {

    @Test
    void registersProjectAssistPortsForConsumerInterfaces_AC_022_7() {
        new ApplicationContextRunner()
                .withBean(TenantScope.class, () -> mock(TenantScope.class))
                .withBean(ProjectSettingsRepository.class, () -> mock(ProjectSettingsRepository.class))
                .withBean(ProjectStateResolver.class, () -> mock(ProjectStateResolver.class))
                .withBean(ProjectPeople.class, () -> mock(ProjectPeople.class))
                .withUserConfiguration(ProjectAssistPorts.class, ProjectNeedsUpdateThresholds.class)
                // Scanned services register before any @Bean method, as in the application.
                .withUserConfiguration(ProjectAssistSettings.class, ProjectConfidenceThreshold.class)
                .run(context -> {
                    assertThat(context.getBeansOfType(AutoCloseSettings.class).values())
                            .singleElement()
                            .isInstanceOf(ProjectAssistPorts.class);
                    assertThat(context.getBeansOfType(ProjectResolvers.class).values())
                            .singleElement()
                            .isInstanceOf(ProjectAssistPorts.class);
                    assertThat(context.getBeansOfType(NeedsUpdateThresholds.class)
                                    .values())
                            .singleElement()
                            .isInstanceOf(ProjectNeedsUpdateThresholds.class);
                    assertThat(context.getBeansOfType(AssistSettings.class).values())
                            .singleElement()
                            .isInstanceOf(ProjectAssistSettings.class);
                    assertThat(context.getBeansOfType(vn.tsolve.analytics.service.port.AssistSettings.class)
                                    .values())
                            .singleElement()
                            .isInstanceOf(ProjectConfidenceThreshold.class);
                });
    }
}

package vn.tsolve.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import vn.tsolve.common.workspace.WorkingHours;

/** The default Working hours for a test slice without the workspace module. */
@TestConfiguration(proxyBeanMethods = false)
public class FixedWorkingHoursConfig {
    @Bean
    WorkingHours workingHours() {
        return FixedWorkingHours.DEFAULT;
    }
}

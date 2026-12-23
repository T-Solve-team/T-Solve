package vn.tsolve.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

class TriagePropertiesTest {

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withUserConfiguration(Properties.class);

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(TriageProperties.class)
    static class Properties {}

    @ParameterizedTest
    @CsvSource({
        "tsolve.triage.duplicate-similarity, abc",
        "tsolve.triage.duplicate-similarity, 1.5",
        "tsolve.triage.duplicate-similarity, -0.1",
        "tsolve.triage.duplicate-similarity, NaN",
        "tsolve.triage.duplicate-similarity, Infinity",
        "tsolve.triage.min-similarity, 1.5",
        "tsolve.triage.min-similarity, -0.1",
        "tsolve.triage.min-similarity, abc",
        "tsolve.triage.min-similarity, NaN"
    })
    void rejectsInvalidThresholdAtStartup_AC_005_11_AC_007_7_E11(String property, String value) {
        runner.withPropertyValues(property + "=" + value)
                .run(context -> assertThat(context).hasFailed());
    }

    static Stream<Arguments> validThresholds() {
        return Stream.of(
                Arguments.of(new String[0], 0.7, 0.85),
                Arguments.of(new String[] {"tsolve.triage.duplicate-similarity=0"}, 0.7, 0.0),
                Arguments.of(new String[] {"tsolve.triage.duplicate-similarity=0.91"}, 0.7, 0.91),
                Arguments.of(new String[] {"tsolve.triage.duplicate-similarity=1"}, 0.7, 1.0),
                Arguments.of(new String[] {"tsolve.triage.min-similarity=0"}, 0.0, 0.85),
                Arguments.of(new String[] {"tsolve.triage.min-similarity=0.55"}, 0.55, 0.85),
                Arguments.of(new String[] {"tsolve.triage.min-similarity=1"}, 1.0, 0.85));
    }

    @ParameterizedTest
    @MethodSource("validThresholds")
    void defaultsAndBindsInclusiveThresholds_AC_005_11_AC_007_7(
            String[] properties, double expectedMin, double expectedDuplicate) {
        runner.withPropertyValues(properties).run(context -> {
            TriageProperties bound = context.getBean(TriageProperties.class);
            assertThat(bound.minSimilarity()).isEqualTo(expectedMin);
            assertThat(bound.duplicateSimilarity()).isEqualTo(expectedDuplicate);
        });
    }
}

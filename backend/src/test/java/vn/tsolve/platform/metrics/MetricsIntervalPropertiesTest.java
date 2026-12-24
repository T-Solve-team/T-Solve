package vn.tsolve.platform.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import java.time.Duration;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class MetricsIntervalPropertiesTest {

    @ParameterizedTest(name = "intervalMinutes={0} -> {1}")
    @MethodSource("validIntervals")
    void usesDefaultOrConfiguredIntervalMinutes(Integer configuredMinutes, Duration expected) {
        assertThat(new MetricsIntervalProperties(configuredMinutes).interval()).isEqualTo(expected);
    }

    static Stream<Arguments> validIntervals() {
        return Stream.of(arguments(null, Duration.ofMinutes(15)), arguments(5, Duration.ofMinutes(5)));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    void rejectsNonPositiveIntervalMinutes(int invalidMinutes) {
        assertThatThrownBy(() -> new MetricsIntervalProperties(invalidMinutes))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("TENANT_METRICS_INTERVAL_MINUTES must be at least 1 (minutes)");
    }
}

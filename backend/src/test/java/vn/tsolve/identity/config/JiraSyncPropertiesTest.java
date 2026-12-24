package vn.tsolve.identity.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class JiraSyncPropertiesTest {

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 4})
    void rejectsIntervalShorterThanFiveMinutes(int minutes) {
        assertThatThrownBy(() -> new JiraSyncProperties(minutes))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("IDENTITY_JIRA_SYNC_INTERVAL_MINUTES must be at least 5");
    }

    @Test
    void acceptsFiveMinutesOrMoreAndReturnsDuration() {
        assertThat(new JiraSyncProperties(5).interval()).isEqualTo(Duration.ofMinutes(5));
        assertThat(new JiraSyncProperties(15).interval()).isEqualTo(Duration.ofMinutes(15));
    }
}

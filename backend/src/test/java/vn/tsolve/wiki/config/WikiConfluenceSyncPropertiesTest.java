package vn.tsolve.wiki.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class WikiConfluenceSyncPropertiesTest {
    @Test
    void acceptsFifteenMinutesOrMore_AC_009_5() {
        assertThat(new WikiConfluenceSyncProperties(15).interval()).isEqualTo(Duration.ofMinutes(15));
    }

    @Test
    void refusesToStartBelowFifteenMinutesNamingTheVariable_AC_009_5() {
        assertThatThrownBy(() -> new WikiConfluenceSyncProperties(14))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("WIKI_CONFLUENCE_SYNC_INTERVAL");
    }
}

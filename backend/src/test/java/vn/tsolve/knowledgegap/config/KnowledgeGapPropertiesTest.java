package vn.tsolve.knowledgegap.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

class KnowledgeGapPropertiesTest {

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withUserConfiguration(PropertiesConfig.class);

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(KnowledgeGapProperties.class)
    static class PropertiesConfig {}

    @Test
    void AC_002_8_readsJoinSimilarityWithDefault08AndBounds() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            KnowledgeGapProperties properties = context.getBean(KnowledgeGapProperties.class);
            assertThat(properties.joinSimilarity()).isEqualTo(0.8);
        });
        for (String value : new String[] {"0", "0.55", "1"}) {
            runner.withPropertyValues("tsolve.knowledge-gap.join-similarity=" + value)
                    .run(context -> {
                        assertThat(context).hasNotFailed();
                        KnowledgeGapProperties properties = context.getBean(KnowledgeGapProperties.class);
                        assertThat(properties.joinSimilarity()).isEqualTo(Double.parseDouble(value));
                    });
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.5", "-0.1", "abc", "NaN", "Infinity", "-Infinity"})
    void AC_002_8_failsToStartWhenJoinSimilarityIsInvalid_Edge34(String value) {
        runner.withPropertyValues("tsolve.knowledge-gap.join-similarity=" + value)
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void AC_006_6_readsReopenSignalsAndDaysWithDefaults3And14() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            KnowledgeGapProperties properties = context.getBean(KnowledgeGapProperties.class);
            assertThat(properties.reopenSignals()).isEqualTo(3);
            assertThat(properties.reopenDays()).isEqualTo(14);
        });
        runner.withPropertyValues("tsolve.knowledge-gap.reopen-signals=1", "tsolve.knowledge-gap.reopen-days=1")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    KnowledgeGapProperties properties = context.getBean(KnowledgeGapProperties.class);
                    assertThat(properties.reopenSignals()).isEqualTo(1);
                    assertThat(properties.reopenDays()).isEqualTo(1);
                });
        runner.withPropertyValues("tsolve.knowledge-gap.reopen-signals=5", "tsolve.knowledge-gap.reopen-days=30")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    KnowledgeGapProperties properties = context.getBean(KnowledgeGapProperties.class);
                    assertThat(properties.reopenSignals()).isEqualTo(5);
                    assertThat(properties.reopenDays()).isEqualTo(30);
                });
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "2.5", "abc"})
    void AC_006_6_failsToStartWhenReopenSignalsIsInvalid(String value) {
        runner.withPropertyValues("tsolve.knowledge-gap.reopen-signals=" + value)
                .run(context -> assertThat(context).hasFailed());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "1.5", "abc"})
    void AC_006_6_failsToStartWhenReopenDaysIsInvalid_Edge34(String value) {
        runner.withPropertyValues("tsolve.knowledge-gap.reopen-days=" + value)
                .run(context -> assertThat(context).hasFailed());
    }
}

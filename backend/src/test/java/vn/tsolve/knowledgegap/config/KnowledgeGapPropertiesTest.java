package vn.tsolve.knowledgegap.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
    void readsJoinSimilarityReopenSignalsAndReopenDaysWithDefaultsAndBounds_AC_002_8_AC_006_6() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            KnowledgeGapProperties properties = context.getBean(KnowledgeGapProperties.class);
            assertThat(properties.joinSimilarity()).isEqualTo(0.8);
            assertThat(properties.reopenSignals()).isEqualTo(3);
            assertThat(properties.reopenDays()).isEqualTo(14);
        });
        for (String value : new String[] {"0", "0.55", "1"}) {
            runner.withPropertyValues("tsolve.knowledge-gap.join-similarity=" + value)
                    .run(context -> {
                        assertThat(context).hasNotFailed();
                        KnowledgeGapProperties properties = context.getBean(KnowledgeGapProperties.class);
                        assertThat(properties.joinSimilarity()).isEqualTo(Double.parseDouble(value));
                    });
        }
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

    @ParameterizedTest(name = "{0}={1}")
    @CsvSource({
        "join-similarity, 1.5",
        "join-similarity, -0.1",
        "join-similarity, abc",
        "join-similarity, NaN",
        "join-similarity, Infinity",
        "join-similarity, -Infinity",
        "reopen-signals, 0",
        "reopen-signals, -1",
        "reopen-signals, 2.5",
        "reopen-signals, abc",
        "reopen-days, 0",
        "reopen-days, -1",
        "reopen-days, 1.5",
        "reopen-days, abc"
    })
    void failsToStartWhenASettingIsInvalid_Edge34_AC_002_8_AC_006_6(String setting, String value) {
        runner.withPropertyValues("tsolve.knowledge-gap." + setting + "=" + value)
                .run(context -> assertThat(context).hasFailed());
    }
}

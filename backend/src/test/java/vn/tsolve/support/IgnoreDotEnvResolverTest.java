package vn.tsolve.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class IgnoreDotEnvResolverTest {

    @Test
    void aDotEnvFileNeverReachesATestContext_BUG_501(@TempDir Path directory) throws IOException {
        Files.writeString(directory.resolve(".env"), "BUG_501_LEAK=from-dot-env");
        Files.writeString(directory.resolve("control.properties"), "BUG_501_CONTROL=read");

        var uri = directory.toUri();
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withPropertyValues("spring.config.import=optional:" + uri + ".env[.properties],optional:" + uri
                        + "control.properties")
                .run(context -> {
                    assertThat(context.getEnvironment().getProperty("BUG_501_CONTROL"))
                            .isEqualTo("read");
                    assertThat(context.getEnvironment().getProperty("BUG_501_LEAK"))
                            .isNull();
                });
    }
}

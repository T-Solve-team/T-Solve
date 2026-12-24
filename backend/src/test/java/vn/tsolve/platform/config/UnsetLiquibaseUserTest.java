package vn.tsolve.platform.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.autoconfigure.liquibase.LiquibaseProperties;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

class UnsetLiquibaseUserTest {

    private final UnsetLiquibaseUser postProcessor = new UnsetLiquibaseUser();

    @ParameterizedTest(name = "{0}")
    @MethodSource("liquibaseUsers")
    void clearsUserAndPasswordOnlyWhenUserIsBlank(
            String label, String initialUser, String expectedUser, String expectedPassword) {
        LiquibaseProperties properties = new LiquibaseProperties();
        properties.setUser(initialUser);
        properties.setPassword("secret");

        Object returned = postProcessor.postProcessAfterInitialization(properties, "liquibaseProperties");

        assertThat(returned).isSameAs(properties);
        assertThat(properties.getUser()).isEqualTo(expectedUser);
        assertThat(properties.getPassword()).isEqualTo(expectedPassword);
    }

    static Stream<Arguments> liquibaseUsers() {
        return Stream.of(
                arguments("empty user", "", null, null),
                arguments("blank user", "   ", null, null),
                arguments("non-blank user kept", "owner", "owner", "secret"));
    }

    @Test
    void initializeRegistersPostProcessorAndLeavesOtherBeansUntouched() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            postProcessor.initialize(context);
            context.registerBean("otherBean", String.class, () -> "keep-me");
            context.registerBean(LiquibaseProperties.class, () -> {
                LiquibaseProperties properties = new LiquibaseProperties();
                properties.setUser("");
                properties.setPassword("secret");
                return properties;
            });
            context.refresh();

            assertThat(context.getBean("otherBean", String.class)).isEqualTo("keep-me");
            LiquibaseProperties properties = context.getBean(LiquibaseProperties.class);
            assertThat(properties.getUser()).isNull();
            assertThat(properties.getPassword()).isNull();
        }
    }
}

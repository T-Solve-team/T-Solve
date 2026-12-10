package vn.tsolve.support;

import java.util.Map;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MapPropertySource;

/**
 * On the shared server of {@link PostgresTestBase} only the owner role may migrate {@code APP_DB}, and without tenant
 * routing the row guard hides every row from {@code DB_USER}. So every Spring context pointed at that database migrates
 * and queries as the owner, as {@code dev} does. Contexts on their own database are left alone; the guard itself is
 * tested over plain JDBC ({@code DataPlaneRolesIT}).
 */
class SharedDatabaseOwnerInitializer implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        if (PostgresTestBase.APP_DB.equals(context.getEnvironment().getProperty("DB_NAME"))) {
            context.getEnvironment()
                    .getPropertySources()
                    .addFirst(new MapPropertySource(
                            "sharedDatabaseOwner",
                            Map.of(
                                    "DB_MIGRATION_USER", PostgresTestBase.OWNER_USER,
                                    "DB_MIGRATION_PASSWORD", PostgresTestBase.OWNER_PASSWORD,
                                    "spring.datasource.username", PostgresTestBase.OWNER_USER,
                                    "spring.datasource.password", PostgresTestBase.OWNER_PASSWORD)));
        }
    }
}

package vn.tsolve.platform.config;

import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.liquibase.LiquibaseProperties;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.util.StringUtils;

/**
 * Without {@code DB_MIGRATION_USER} the placeholder leaves "", which Boot would use as a user name. Any user at all
 * also makes Boot build a second DataSource for Liquibase, so it has to be null. Registered in
 * {@code META-INF/spring.factories}, not as a component, so test slices get it too.
 */
class UnsetLiquibaseUser implements ApplicationContextInitializer<ConfigurableApplicationContext>, BeanPostProcessor {

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        context.getBeanFactory().addBeanPostProcessor(this);
    }

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) {
        if (bean instanceof LiquibaseProperties liquibase && !StringUtils.hasText(liquibase.getUser())) {
            liquibase.setUser(null);
            liquibase.setPassword(null);
        }
        return bean;
    }
}

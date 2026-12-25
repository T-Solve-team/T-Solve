package vn.tsolve.console.config;

import java.time.Clock;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.console.repository.SignupEmailCodeRepository;
import vn.tsolve.console.repository.WorkspaceSignupRepository;
import vn.tsolve.console.service.SignupCodeService;
import vn.tsolve.console.service.SignupService;
import vn.tsolve.console.service.impl.MxLookup;
import vn.tsolve.console.service.impl.SignupCodeCleanupJob;
import vn.tsolve.console.service.impl.SignupCodeServiceImpl;
import vn.tsolve.console.service.impl.SignupRateLimiter;
import vn.tsolve.console.service.impl.SignupServiceImpl;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.worker.service.EmailOutboxService;

@Configuration(proxyBeanMethods = false)
@ConditionalOnExpression(ConsoleCatalog.CONFIGURED)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class SignupCodeConfig {
    // Only the web process serves sign-up, so only it needs the secret; the ops process starts without it.
    static void requireTokenSecret(ConsoleProperties settings) {
        if (settings.signupTokenSecret() == null || settings.signupTokenSecret().isBlank()) {
            throw new IllegalStateException("SIGNUP_TOKEN_SECRET is required");
        }
    }

    @Bean
    @ConditionalOnMissingBean
    MxLookup mxLookup(ConsoleProperties settings) {
        return new MxLookup(settings.signupMxTimeout());
    }

    @Bean
    @ConditionalOnMissingBean
    SignupRateLimiter signupRateLimiter(
            StringRedisTemplate redis, ConsoleProperties settings, ObjectProvider<Clock> clocks) {
        return new SignupRateLimiter(redis, settings, clocks.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    SignupEmailCodeRepository signupEmailCodeRepository(BeanFactory factory) {
        return new SignupEmailCodeRepository(factory.getBean(ConsoleCatalog.JDBC_CLIENT, JdbcClient.class));
    }

    @Bean
    SignupCodeService signupCodeService(
            ConsoleProperties settings,
            SignupEmailCodeRepository codes,
            WorkspaceCatalog catalog,
            BeanFactory factory,
            ObjectProvider<Clock> clocks,
            MxLookup mx,
            SignupRateLimiter limits,
            @Lazy EmailOutboxService outbox,
            @Value("${TSOLVE_SITE_ORIGIN_TEMPLATE:}") String origin) {
        requireTokenSecret(settings);
        return new SignupCodeServiceImpl(
                settings,
                codes,
                catalog,
                transactions(factory),
                clocks.getIfAvailable(Clock::systemUTC),
                mx,
                limits,
                outbox,
                origin);
    }

    @Bean
    SignupService signupService(
            SignupEmailCodeRepository codes,
            WorkspaceCatalog catalog,
            BeanFactory factory,
            ObjectProvider<Clock> clocks,
            SignupRateLimiter limits,
            @Lazy EmailOutboxService outbox,
            @Value("${TSOLVE_SITE_ORIGIN_TEMPLATE:}") String origin) {
        // Not a bean of its own: ConsoleCatalogConfig already registers this repository in the full app.
        var signups = new WorkspaceSignupRepository(factory.getBean(ConsoleCatalog.JDBC_CLIENT, JdbcClient.class));
        return new SignupServiceImpl(
                codes,
                signups,
                catalog,
                limits,
                transactions(factory),
                outbox,
                clocks.getIfAvailable(Clock::systemUTC),
                origin);
    }

    @Bean
    @Profile("!console") // the web process cleans up; the Console must not do it a second time
    SignupCodeCleanupJob signupCodeCleanupJob(
            SignupEmailCodeRepository codes,
            BeanFactory factory,
            ObjectProvider<Clock> clocks,
            ConsoleProperties settings) {
        return new SignupCodeCleanupJob(
                codes, transactions(factory), clocks.getIfAvailable(Clock::systemUTC), settings.signupCodeRetention());
    }

    private TransactionTemplate transactions(BeanFactory factory) {
        var tx = new TransactionTemplate(
                factory.getBean(ConsoleCatalog.TRANSACTION_MANAGER, PlatformTransactionManager.class));
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return tx;
    }
}

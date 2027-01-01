package vn.tsolve.console.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import vn.tsolve.console.controller.SignupController;
import vn.tsolve.console.mapper.OperatorAuditMapper;
import vn.tsolve.console.service.SignupCodeService;
import vn.tsolve.console.service.impl.CatalogOperatorAuditTrail;
import vn.tsolve.console.service.impl.MxLookup;
import vn.tsolve.console.service.impl.OperatorAuditServiceImpl;
import vn.tsolve.console.service.impl.SignupRateLimiter;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.worker.service.EmailOutboxService;

class ConsoleCatalogConfigTest {

    @Test
    void wiresSignupOnWebCatalogWithReplaceableMx_AC_001_1_AC_001_14() {
        var mx = mock(MxLookup.class);
        new WebApplicationContextRunner()
                .withPropertyValues(
                        "tsolve.registry.url=jdbc:test",
                        "tsolve.console.signup-token-secret=test-only-secret",
                        "TSOLVE_SITE_ORIGIN_TEMPLATE=https://{slug}.test.example")
                .withBean("registryJdbcClient", JdbcClient.class, () -> mock(JdbcClient.class))
                .withBean(
                        "registryTransactionManager",
                        PlatformTransactionManager.class,
                        () -> mock(PlatformTransactionManager.class))
                .withBean(WorkspaceCatalog.class, () -> mock(WorkspaceCatalog.class))
                .withBean(MxLookup.class, () -> mx)
                .withBean(SignupRateLimiter.class, () -> mock(SignupRateLimiter.class))
                .withBean(EmailOutboxService.class, () -> mock(EmailOutboxService.class))
                .withUserConfiguration(ConsoleConfig.class, SignupCodeConfig.class, SignupController.class)
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(SignupController.class);
                    when(mx.notGoogle("company.test")).thenReturn(true);
                    assertThat(context.getBean(SignupCodeService.class)
                                    .check("alice@company.test", "192.0.2.1")
                                    .mxNotGoogle())
                            .isTrue();
                });

        // The default lookup and limiter, which the context above replaces with mocks.
        var settings = new ConsoleProperties(
                List.of("gmail.com"),
                10,
                5,
                60,
                5,
                10,
                30,
                30,
                30,
                10,
                0.05,
                20,
                24,
                300,
                100,
                30,
                null,
                null,
                "secret",
                Duration.ofSeconds(3),
                Duration.ofHours(24),
                3,
                15);
        @SuppressWarnings("unchecked")
        ObjectProvider<Clock> clocks = mock(ObjectProvider.class);
        when(clocks.getIfAvailable(any())).thenReturn(Clock.systemUTC());
        var config = new SignupCodeConfig();

        assertThat(config.mxLookup(settings)).isInstanceOf(MxLookup.class);
        assertThat(config.signupRateLimiter(mock(StringRedisTemplate.class), settings, clocks))
                .isInstanceOf(SignupRateLimiter.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void wiresTheAuditOnTheCatalogBeansOfPlatform_AC_010_10() {
        BeanFactory beans = mock(BeanFactory.class);
        when(beans.getBean(ConsoleCatalog.JDBC_CLIENT, JdbcClient.class)).thenReturn(mock(JdbcClient.class));
        when(beans.getBean(ConsoleCatalog.TRANSACTION_MANAGER, PlatformTransactionManager.class))
                .thenReturn(mock(PlatformTransactionManager.class));
        ObjectProvider<Clock> clocks = mock(ObjectProvider.class);
        when(clocks.getIfAvailable(any())).thenReturn(Clock.systemUTC());
        var config = new ConsoleCatalogConfig();

        var repository = config.operatorAuditEntryRepository(beans);

        assertThat(config.operatorAuditService(repository, Mappers.getMapper(OperatorAuditMapper.class), clocks))
                .isInstanceOf(OperatorAuditServiceImpl.class);
        assertThat(config.operatorAuditTrail(repository, mock(WorkspaceCatalog.class), beans, clocks))
                .isInstanceOf(CatalogOperatorAuditTrail.class);
    }
}

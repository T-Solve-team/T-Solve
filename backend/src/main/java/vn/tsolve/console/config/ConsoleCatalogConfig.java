package vn.tsolve.console.config;

import java.time.Clock;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.console.mapper.OperatorAuditMapper;
import vn.tsolve.console.repository.OperatorAuditEntryRepository;
import vn.tsolve.console.repository.ProvisioningAttemptRepository;
import vn.tsolve.console.repository.WorkspaceActionRepository;
import vn.tsolve.console.repository.WorkspaceSignupRepository;
import vn.tsolve.console.service.OperatorAuditService;
import vn.tsolve.console.service.impl.CatalogOperatorAuditTrail;
import vn.tsolve.console.service.impl.OperatorAuditServiceImpl;
import vn.tsolve.platform.service.OperatorAuditTrail;
import vn.tsolve.platform.service.WorkspaceCatalog;

/**
 * The Console's beans on the catalog database. They exist wherever the catalog does, in every profile: the web
 * process that serves the Console and the {@code ops} profile of the scripts both get {@link OperatorAuditTrail}
 * (AC-010.10).
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnExpression(ConsoleCatalog.CONFIGURED)
public class ConsoleCatalogConfig {

    @Bean
    WorkspaceActionRepository workspaceActionRepository(BeanFactory beans) {
        return new WorkspaceActionRepository(beans.getBean(ConsoleCatalog.JDBC_CLIENT, JdbcClient.class));
    }

    @Bean
    OperatorAuditEntryRepository operatorAuditEntryRepository(BeanFactory beanFactory) {
        return new OperatorAuditEntryRepository(beanFactory.getBean(ConsoleCatalog.JDBC_CLIENT, JdbcClient.class));
    }

    @Bean
    WorkspaceSignupRepository workspaceSignupRepository(BeanFactory beanFactory) {
        return new WorkspaceSignupRepository(beanFactory.getBean(ConsoleCatalog.JDBC_CLIENT, JdbcClient.class));
    }

    @Bean
    ProvisioningAttemptRepository provisioningAttemptRepository(BeanFactory beanFactory) {
        return new ProvisioningAttemptRepository(beanFactory.getBean(ConsoleCatalog.JDBC_CLIENT, JdbcClient.class));
    }

    @Bean
    OperatorAuditService operatorAuditService(
            OperatorAuditEntryRepository repository, OperatorAuditMapper mapper, ObjectProvider<Clock> clocks) {
        return new OperatorAuditServiceImpl(repository, mapper, clocks.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    OperatorAuditTrail operatorAuditTrail(
            OperatorAuditEntryRepository repository,
            WorkspaceCatalog catalog,
            BeanFactory beanFactory,
            ObjectProvider<Clock> clocks) {
        var transactions = new TransactionTemplate(
                beanFactory.getBean(ConsoleCatalog.TRANSACTION_MANAGER, PlatformTransactionManager.class));
        // its own transaction, whatever the caller has open (AC-010.8)
        transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return new CatalogOperatorAuditTrail(
                repository, catalog, transactions, clocks.getIfAvailable(Clock::systemUTC));
    }
}

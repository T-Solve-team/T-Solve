package vn.tsolve.console.config;

import java.time.Clock;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import vn.tsolve.console.mapper.OperatorAuditMapper;
import vn.tsolve.console.repository.OperatorAuditEntryRepository;
import vn.tsolve.console.service.OperatorAuditService;
import vn.tsolve.console.service.impl.OperatorAuditServiceImpl;

/** The Console's beans on the catalog database. They exist wherever the catalog does, in every profile. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnExpression(ConsoleCatalog.CONFIGURED)
public class ConsoleCatalogConfig {

    @Bean
    OperatorAuditEntryRepository operatorAuditEntryRepository(BeanFactory beanFactory) {
        return new OperatorAuditEntryRepository(beanFactory.getBean(ConsoleCatalog.JDBC_CLIENT, JdbcClient.class));
    }

    @Bean
    OperatorAuditService operatorAuditService(
            OperatorAuditEntryRepository repository, OperatorAuditMapper mapper, ObjectProvider<Clock> clocks) {
        return new OperatorAuditServiceImpl(repository, mapper, clocks.getIfAvailable(Clock::systemUTC));
    }
}

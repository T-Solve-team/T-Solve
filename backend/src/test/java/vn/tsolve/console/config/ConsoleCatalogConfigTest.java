package vn.tsolve.console.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import vn.tsolve.console.mapper.OperatorAuditMapper;
import vn.tsolve.console.service.impl.CatalogOperatorAuditTrail;
import vn.tsolve.console.service.impl.OperatorAuditServiceImpl;
import vn.tsolve.platform.service.WorkspaceCatalog;

class ConsoleCatalogConfigTest {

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

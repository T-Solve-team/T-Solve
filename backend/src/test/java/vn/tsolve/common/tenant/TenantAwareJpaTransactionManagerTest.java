package vn.tsolve.common.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.EntityTransaction;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.SimpleConnectionHandle;
import org.springframework.orm.jpa.JpaDialect;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.DefaultTransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class TenantAwareJpaTransactionManagerTest {

    private static final UUID WORKSPACE_ID = UUID.fromString("00000000-0000-4000-8000-00000000000a");

    private final EntityManagerFactory emf = mock(EntityManagerFactory.class);
    private final EntityManager em = mock(EntityManager.class);
    private final EntityTransaction entityTransaction = mock(EntityTransaction.class);
    private final DataSource dataSource = mock(DataSource.class);
    private final JpaDialect jpaDialect = mock(JpaDialect.class);
    private final Connection connection = mock(Connection.class);
    private final PreparedStatement setStatement = mock(PreparedStatement.class);

    private TenantAwareJpaTransactionManager manager;

    @BeforeEach
    void setUp() throws Exception {
        when(emf.createEntityManager()).thenReturn(em);
        when(em.getTransaction()).thenReturn(entityTransaction);
        when(jpaDialect.getJdbcConnection(em, false)).thenReturn(new SimpleConnectionHandle(connection));
        when(connection.prepareStatement("SELECT set_config('app.tenant_id', ?, true)"))
                .thenReturn(setStatement);

        manager = new TenantAwareJpaTransactionManager();
        manager.setEntityManagerFactory(emf);
        manager.setDataSource(dataSource);
        manager.setJpaDialect(jpaDialect);
    }

    @AfterEach
    void tearDown() {
        TenantBinding.clear();
        assertThat(TransactionSynchronizationManager.getResourceMap()).isEmpty();
        assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                .isFalse();
    }

    @Test
    void setsTransactionLocalTenantConfig() throws Exception {
        TenantBinding.set(WORKSPACE_ID);

        TransactionStatus status = manager.getTransaction(new DefaultTransactionDefinition());

        verify(setStatement).setString(1, WORKSPACE_ID.toString());
        verify(setStatement).execute();
        verify(setStatement).close();
        assertThat(TransactionSynchronizationManager.hasResource(emf)).isTrue();
        assertThat(TransactionSynchronizationManager.hasResource(dataSource)).isTrue();

        when(entityTransaction.isActive()).thenReturn(true);
        manager.rollback(status);
        verify(entityTransaction).rollback();
    }

    @Test
    void rollsBackAndCleansUpWhenSetConfigFails() throws Exception {
        TenantBinding.set(WORKSPACE_ID);
        SQLException failure = new SQLException("set_config failed");
        when(setStatement.execute()).thenThrow(failure);

        assertThatThrownBy(() -> manager.getTransaction(new DefaultTransactionDefinition()))
                .isInstanceOf(CannotCreateTransactionException.class)
                .hasMessage("Could not set the tenant of the transaction")
                .hasCause(failure);

        verify(entityTransaction).rollback();
        assertThat(TransactionSynchronizationManager.getResourceMap()).isEmpty();
    }

    @Test
    void rollsBackAndCleansUpWhenNoTenantIsBound() throws Exception {
        assertThatThrownBy(() -> manager.getTransaction(new DefaultTransactionDefinition()))
                .isInstanceOf(CannotCreateTransactionException.class)
                .hasMessage("Could not set the tenant of the transaction")
                .hasCauseInstanceOf(NoTenantException.class);

        verify(setStatement, never()).execute();
        verify(entityTransaction).rollback();
        assertThat(TransactionSynchronizationManager.getResourceMap()).isEmpty();
    }
}

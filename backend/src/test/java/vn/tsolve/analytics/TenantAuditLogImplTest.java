package vn.tsolve.analytics;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import vn.tsolve.common.audit.impl.TenantAuditLogImpl;
import vn.tsolve.common.tenant.NoTenantException;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;

class TenantAuditLogImplTest {
    private static final String ACTION = "WORKSPACE_RESTORED";
    private static final String ACTOR = "ops-script:operator";

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final ThreadLocalTenantContext tenant = new ThreadLocalTenantContext(id -> true);
    private final UUID workspace = UUID.randomUUID();
    private final TenantAuditLogImpl audit = new TenantAuditLogImpl(tenant, jdbc, new ObjectMapper(), transactions);

    @Test
    void AC_002_13_refusesMissingWorkspaceBeforeWriting() {
        assertThatThrownBy(() -> audit.record(ACTION, ACTOR, Map.of())).isInstanceOf(NoTenantException.class);
        verifyNoInteractions(jdbc, transactions);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"RESTORED", "workspace_restored"})
    void AC_002_13_refusesUnknownOrNullActionBeforeWriting(String action) {
        assertThatThrownBy(() -> tenant.runIn(workspace, () -> audit.record(action, ACTOR, Map.of())))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(jdbc, transactions);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" \t"})
    void AC_002_13_refusesNullOrBlankActorBeforeWriting(String actor) {
        assertThatThrownBy(() -> tenant.runIn(workspace, () -> audit.record(ACTION, actor, Map.of())))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(jdbc, transactions);
    }

    @Test
    void AC_002_13_refusesUnserializableDetailBeforeWriting() {
        assertThatThrownBy(
                        () -> tenant.runIn(workspace, () -> audit.record(ACTION, ACTOR, Map.of("value", new Object()))))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(jdbc, transactions);
    }
}

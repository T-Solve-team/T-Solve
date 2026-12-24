package vn.tsolve.analytics;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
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
    @MethodSource("invalidArguments")
    void AC_002_13_refusesInvalidActionActorOrDetailBeforeWriting(
            String action, String actor, Map<String, Object> detail) {
        assertThatThrownBy(() -> tenant.runIn(workspace, () -> audit.record(action, actor, detail)))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(jdbc, transactions);
    }

    private static Stream<Arguments> invalidArguments() {
        return Stream.of(
                Arguments.of(null, ACTOR, Map.of()),
                Arguments.of("RESTORED", ACTOR, Map.of()),
                Arguments.of("workspace_restored", ACTOR, Map.of()),
                Arguments.of(ACTION, null, Map.of()),
                Arguments.of(ACTION, "", Map.of()),
                Arguments.of(ACTION, " \t", Map.of()),
                Arguments.of(ACTION, ACTOR, Map.of("value", new Object())));
    }
}

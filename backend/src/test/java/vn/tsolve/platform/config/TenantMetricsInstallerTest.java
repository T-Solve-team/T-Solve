package vn.tsolve.platform.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.common.tenant.TenantMetrics;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.service.WorkspaceCatalog;

class TenantMetricsInstallerTest {

    private static final UUID WORKSPACE = UUID.fromString("00000000-0000-4000-8000-00000000000a");

    @AfterEach
    void resetMetrics() {
        TenantMetrics.reset();
    }

    // The test context cache closes an old context after a new one has started.
    @Test
    void anOlderContextThatClosesKeepsTheWiringOfTheNewerOne_BUG_496_AC_016_1() {
        AnnotationConfigApplicationContext older = context("older");
        try (AnnotationConfigApplicationContext newer = context("newer")) {
            older.close();

            assertThat(labelIn(newer)).isEqualTo("newer");
        }
    }

    @Test
    void aContextThatClosesRemovesItsOwnWiring_BUG_496() {
        AnnotationConfigApplicationContext only = context("only");
        TenantContext tenants = only.getBean(TenantContext.class);
        assertThat(labelIn(only)).isEqualTo("only");

        only.close();

        assertThat(tenants.runIn(WORKSPACE, () -> TenantMetrics.workspaceTag().getValue()))
                .isEqualTo(TenantMetrics.NONE);
    }

    @Test
    void leavesMetricsUninstalledWithoutACatalog_AC_016_1() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.registerBean(TenantContext.class, () -> new ThreadLocalTenantContext(id -> true));
            context.register(TenantMetricsInstaller.class);
            context.refresh();

            assertThat(labelIn(context)).isEqualTo(TenantMetrics.NONE);
        }
    }

    private static String labelIn(AnnotationConfigApplicationContext context) {
        return context.getBean(TenantContext.class)
                .runIn(WORKSPACE, () -> TenantMetrics.workspaceTag().getValue());
    }

    private static AnnotationConfigApplicationContext context(String siteName) {
        WorkspaceCatalog catalog = mock(WorkspaceCatalog.class);
        given(catalog.findById(WORKSPACE))
                .willReturn(Optional.of(new WorkspaceSummary(
                        WORKSPACE,
                        siteName,
                        siteName,
                        WorkspaceStatus.ACTIVE,
                        siteName + ".example",
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty())));
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.registerBean(TenantContext.class, () -> new ThreadLocalTenantContext(id -> true));
        context.registerBean(WorkspaceCatalog.class, () -> catalog);
        context.register(TenantMetricsInstaller.class);
        context.refresh();
        return context;
    }
}

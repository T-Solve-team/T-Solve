package vn.tsolve.workspace.hours;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.workspace.service.impl.BoundWorkspace;

/** Minimal branch set of WorkspaceSuspensionImpl and of BoundWorkspace's null-scope path. */
class WorkspaceSuspensionImplTest {
    private static final UUID WORKSPACE = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private final TenantScope scope = mock(TenantScope.class);
    private final WorkspaceCatalog catalog = mock(WorkspaceCatalog.class);

    @SuppressWarnings("unchecked")
    private WorkspaceSuspensionImpl suspension() {
        ObjectProvider<WorkspaceCatalog> catalogs = mock(ObjectProvider.class);
        when(catalogs.getIfAvailable()).thenReturn(catalog);
        return new WorkspaceSuspensionImpl(new BoundWorkspace(scope, mock(ObjectProvider.class)), catalogs);
    }

    @Test
    @SuppressWarnings("unchecked")
    @DisplayName("AC-018.11 no platform catalog bean counts as suspended")
    void absentCatalogIsSuspended_AC_018_11() {
        when(scope.currentWorkspaceId()).thenReturn(WORKSPACE);
        WorkspaceSuspensionImpl suspension = new WorkspaceSuspensionImpl(
                new BoundWorkspace(scope, mock(ObjectProvider.class)), mock(ObjectProvider.class));
        assertThat(suspension.isSuspended()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"ACTIVE,false", "SUSPENDED,true"})
    @DisplayName("AC-018.10 ACTIVE is not suspended, SUSPENDED is")
    void readsStatus_AC_018_10(WorkspaceStatus status, boolean suspended) {
        when(scope.currentWorkspaceId()).thenReturn(WORKSPACE);
        WorkspaceSummary summary = mock(WorkspaceSummary.class);
        when(summary.status()).thenReturn(status);
        when(catalog.findById(WORKSPACE)).thenReturn(Optional.of(summary));
        assertThat(suspension().isSuspended()).isEqualTo(suspended);
    }

    @Test
    @DisplayName("AC-018.11 a catalog failure counts as suspended, one error log naming the id only (WH-E13)")
    void failureIsSuspended_AC_018_11() {
        when(scope.currentWorkspaceId()).thenReturn(WORKSPACE);
        when(catalog.findById(WORKSPACE))
                .thenThrow(new IllegalStateException("jdbc:postgresql://secret-host/registry"));
        Logger logger = (Logger) LoggerFactory.getLogger(WorkspaceSuspensionImpl.class);
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
        try {
            assertThat(suspension().isSuspended()).isTrue();
        } finally {
            logger.detachAppender(logs);
        }
        assertThat(logs.list).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.ERROR);
            assertThat(event.getFormattedMessage())
                    .contains(WORKSPACE.toString())
                    .doesNotContain("secret-host");
            assertThat(event.getThrowableProxy()).isNull();
        });
    }

    @Test
    @DisplayName("AC-018.3 a request scope without a Workspace throws IllegalStateException, no catalog read")
    void refusesUnbound_AC_018_3() {
        assertThatThrownBy(() -> suspension().isSuspended()).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(catalog);
    }
}

package vn.tsolve.workspace.hours;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.worker.service.WorkerTenantService;
import vn.tsolve.workspace.service.impl.BoundWorkspace;

class WorkspaceSuspensionImplTest {
    private static final UUID WORKSPACE = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private final TenantScope scope = mock(TenantScope.class);
    private final WorkspaceCatalog catalog = mock(WorkspaceCatalog.class);

    @SuppressWarnings("unchecked")
    private WorkspaceSuspensionImpl suspension() {
        ObjectProvider<WorkerTenantService> workers = mock(ObjectProvider.class);
        return new WorkspaceSuspensionImpl(new BoundWorkspace(scope, workers), catalog);
    }

    private void status(WorkspaceStatus status) {
        WorkspaceSummary summary = mock(WorkspaceSummary.class);
        when(summary.status()).thenReturn(status);
        when(catalog.findById(WORKSPACE)).thenReturn(Optional.of(summary));
    }

    @Test
    @DisplayName("AC-018.10 ACTIVE is not suspended, SUSPENDED is")
    void readsStatus_AC_018_10() {
        when(scope.currentWorkspaceId()).thenReturn(WORKSPACE);
        status(WorkspaceStatus.ACTIVE);
        assertThat(suspension().isSuspended()).isFalse();
        status(WorkspaceStatus.SUSPENDED);
        assertThat(suspension().isSuspended()).isTrue();
    }

    @Test
    @DisplayName("AC-018.10 a Workspace the catalog does not know counts as suspended")
    void unknownIsSuspended_AC_018_10() {
        when(scope.currentWorkspaceId()).thenReturn(WORKSPACE);
        assertThat(suspension().isSuspended()).isTrue();
    }

    @Test
    @DisplayName("AC-018.11 a catalog failure counts as suspended with one error log naming the id only (WH-E13)")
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
    @DisplayName("AC-018.3 nothing bound throws IllegalStateException without reading the catalog")
    void refusesUnbound_AC_018_3() {
        when(scope.currentWorkspaceId()).thenThrow(new IllegalArgumentException("no tenant"));
        assertThatThrownBy(() -> suspension().isSuspended()).isInstanceOf(IllegalStateException.class);
        verifyNoMoreInteractions(catalog);
    }

    @Test
    @DisplayName("AC-018.12 the Suspended state only reads the catalog")
    void readsOnly_AC_018_12() {
        when(scope.currentWorkspaceId()).thenReturn(WORKSPACE);
        status(WorkspaceStatus.ACTIVE);
        suspension().isSuspended();
        verify(catalog).findById(WORKSPACE);
        verifyNoMoreInteractions(catalog);
    }
}

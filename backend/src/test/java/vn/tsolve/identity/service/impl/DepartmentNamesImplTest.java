package vn.tsolve.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import vn.tsolve.identity.repository.UserListRepository;
import vn.tsolve.identity.signin.port.TenantScope;

@ExtendWith(OutputCaptureExtension.class)
class DepartmentNamesImplTest {

    private static final UUID WORKSPACE_ID = UUID.fromString("10000000-0000-0000-0000-000000000064");
    private static final UUID ACTIVE_ID = UUID.fromString("20000000-0000-0000-0000-000000000064");
    private static final UUID DELETED_ID = UUID.fromString("20000000-0000-0000-0000-000000000065");

    private TenantScope tenantScope;
    private UserListRepository repository;
    private DepartmentNamesImpl service;

    @BeforeEach
    void setUp() {
        tenantScope = mock(TenantScope.class);
        repository = mock(UserListRepository.class);
        service = new DepartmentNamesImpl(tenantScope, repository);
    }

    @Test
    void answersEmptyForNullOrEmptySetWithoutQuery_AC_015_11() {
        when(tenantScope.currentWorkspaceId()).thenReturn(WORKSPACE_ID);

        assertThat(service.names(null)).isEmpty();
        assertThat(service.names(Set.of())).isEmpty();
        assertThat(service.names(Collections.singleton(null))).isEmpty();

        verify(tenantScope, times(3)).currentWorkspaceId();
        verifyNoInteractions(repository);
    }

    @Test
    void throwsWhenNoWorkspaceIsBound_AC_015_11() {
        IllegalStateException unbound = new IllegalStateException("no Workspace is bound to this thread");
        when(tenantScope.currentWorkspaceId()).thenThrow(unbound);

        assertThatThrownBy(() -> service.names(Set.of(ACTIVE_ID))).isSameAs(unbound);
        assertThatThrownBy(() -> service.names(Set.of())).isSameAs(unbound);
        assertThatThrownBy(() -> service.names(null)).isSameAs(unbound);

        verifyNoInteractions(repository);
    }

    @Test
    void delegatesToRepositoryWithoutLoggingDepartmentIds_AC_015_11_AC_015_6(CapturedOutput output) {
        when(tenantScope.currentWorkspaceId()).thenReturn(WORKSPACE_ID);
        Set<UUID> requested = Set.of(ACTIVE_ID, DELETED_ID);
        Map<UUID, String> expected = Map.of(ACTIVE_ID, "IT Support", DELETED_ID, "Archived Ops");
        when(repository.namesByPublicIds(requested)).thenReturn(expected);

        int outStart = output.getOut().length();
        int errStart = output.getErr().length();

        assertThat(service.names(requested)).containsExactlyInAnyOrderEntriesOf(expected);

        verify(tenantScope, times(1)).currentWorkspaceId();
        verify(repository, times(1)).namesByPublicIds(requested);
        verifyNoMoreInteractions(repository);
        assertThat(output.getOut().substring(outStart) + output.getErr().substring(errStart))
                .doesNotContain(ACTIVE_ID.toString(), DELETED_ID.toString(), WORKSPACE_ID.toString());
    }
}

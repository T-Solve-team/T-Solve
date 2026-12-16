package vn.tsolve.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import vn.tsolve.identity.dto.DirectoryAccount;
import vn.tsolve.identity.repository.AssignableAccountsRepository;
import vn.tsolve.identity.signin.port.TenantScope;

@ExtendWith(OutputCaptureExtension.class)
class AssignableAccountsImplTest {

    private static final UUID WORKSPACE_ID = UUID.fromString("10000000-0000-0000-0000-000000000061");
    private static final UUID ACCOUNT_ID = UUID.fromString("20000000-0000-0000-0000-000000000061");

    private TenantScope tenantScope;
    private AssignableAccountsRepository repository;
    private AssignableAccountsImpl service;

    @BeforeEach
    void setUp() {
        tenantScope = mock(TenantScope.class);
        repository = mock(AssignableAccountsRepository.class);
        service = new AssignableAccountsImpl(tenantScope, repository);
    }

    @Test
    void returnsEmptyWithoutQueryForNonPositiveLimit_AC_015_8() {
        when(tenantScope.currentWorkspaceId()).thenReturn(WORKSPACE_ID);

        assertThat(service.search("alice", 0)).isEmpty();
        assertThat(service.search("alice", -1)).isEmpty();
        assertThat(service.search(null, 0)).isEmpty();
        assertThat(service.search("", -20)).isEmpty();

        verify(tenantScope, times(4)).currentWorkspaceId();
        verifyNoInteractions(repository);
    }

    @Test
    void treatsNullQueryAsMatchAll_AC_015_8() {
        when(tenantScope.currentWorkspaceId()).thenReturn(WORKSPACE_ID);
        DirectoryAccount alice = new DirectoryAccount(ACCOUNT_ID, "alice@acme.test", "Alice", true);
        when(repository.search("", 20)).thenReturn(List.of(alice));

        assertThat(service.search(null, 20)).containsExactly(alice);
        assertThat(service.search("", 20)).containsExactly(alice);

        verify(tenantScope, times(2)).currentWorkspaceId();
        verify(repository, times(2)).search("", 20);
        verifyNoMoreInteractions(repository);
    }

    @Test
    void isNotAssignableForNullId_AC_015_8() {
        when(tenantScope.currentWorkspaceId()).thenReturn(WORKSPACE_ID);

        assertThat(service.isAssignable(null)).isFalse();

        verify(tenantScope, times(1)).currentWorkspaceId();
        verifyNoInteractions(repository);
    }

    @Test
    void throwsWhenNoWorkspaceIsBound_AC_015_8() {
        IllegalStateException unbound = new IllegalStateException("no Workspace is bound to this thread");
        when(tenantScope.currentWorkspaceId()).thenThrow(unbound);

        assertThatThrownBy(() -> service.search("alice", 20)).isSameAs(unbound);
        assertThatThrownBy(() -> service.search(null, 0)).isSameAs(unbound);
        assertThatThrownBy(() -> service.isAssignable(ACCOUNT_ID)).isSameAs(unbound);
        assertThatThrownBy(() -> service.isAssignable(null)).isSameAs(unbound);

        verifyNoInteractions(repository);
    }

    @Test
    void logsNoAccountIdOrEmail_AC_015_8(CapturedOutput output) {
        when(tenantScope.currentWorkspaceId()).thenReturn(WORKSPACE_ID);
        String email = "private.assignee@acme.test";
        DirectoryAccount account = new DirectoryAccount(ACCOUNT_ID, email, "Private Assignee", true);
        when(repository.search(email, 20)).thenReturn(List.of(account));
        when(repository.isAssignable(ACCOUNT_ID)).thenReturn(true);

        int outStart = output.getOut().length();
        int errStart = output.getErr().length();

        assertThat(service.search(email, 20)).containsExactly(account);
        assertThat(service.isAssignable(ACCOUNT_ID)).isTrue();

        assertThat(output.getOut().substring(outStart) + output.getErr().substring(errStart))
                .doesNotContain(ACCOUNT_ID.toString(), email, WORKSPACE_ID.toString());
    }
}

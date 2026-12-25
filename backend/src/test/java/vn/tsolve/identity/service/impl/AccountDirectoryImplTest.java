package vn.tsolve.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import vn.tsolve.identity.account.Account;
import vn.tsolve.identity.account.AccountRepository;
import vn.tsolve.identity.account.AccountStatus;
import vn.tsolve.identity.dto.DirectoryAccount;
import vn.tsolve.identity.service.AccountDirectory;
import vn.tsolve.identity.signin.port.TenantScope;

class AccountDirectoryImplTest {

    private static final UUID WORKSPACE_ID = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID ACTIVE_ID = UUID.fromString("20000000-0000-0000-0000-000000000001");
    private static final UUID DEACTIVATED_ID = UUID.fromString("20000000-0000-0000-0000-000000000002");
    private static final UUID MISSING_ID = UUID.fromString("20000000-0000-0000-0000-000000000003");
    private static final Instant CREATED_AT = Instant.parse("2026-12-09T10:00:00Z");

    private TenantScope tenantScope;
    private AccountRepository accounts;
    private AccountDirectoryImpl directory;

    @BeforeEach
    void setUp() {
        tenantScope = mock(TenantScope.class);
        accounts = mock(AccountRepository.class);
        directory = new AccountDirectoryImpl(tenantScope, accounts);
    }

    @Test
    void resolvesActiveAndDeactivatedAccountsInOneBatchQuery_AC_015_5() {
        when(tenantScope.currentWorkspaceId()).thenReturn(WORKSPACE_ID);
        Account active = account(ACTIVE_ID, "active@example.test", "Active User", AccountStatus.ACTIVE);
        Account deactivated = account(DEACTIVATED_ID, "inactive@example.test", null, AccountStatus.DEACTIVATED);
        Set<UUID> expectedIds = Set.of(ACTIVE_ID, DEACTIVATED_ID, MISSING_ID);
        when(accounts.findAllById(expectedIds)).thenReturn(List.of(active, deactivated));

        Map<UUID, DirectoryAccount> result =
                directory.findByIds(Arrays.asList(ACTIVE_ID, DEACTIVATED_ID, ACTIVE_ID, MISSING_ID, null));

        DirectoryAccount expectedActive = new DirectoryAccount(ACTIVE_ID, "active@example.test", "Active User", true);
        DirectoryAccount expectedDeactivated =
                new DirectoryAccount(DEACTIVATED_ID, "inactive@example.test", null, false);
        assertThat(result).isEqualTo(Map.of(ACTIVE_ID, expectedActive, DEACTIVATED_ID, expectedDeactivated));
        verify(tenantScope, times(1)).currentWorkspaceId();
        verify(accounts, times(1)).findAllById(expectedIds);
        verify(accounts, never()).findById(any());
        verifyNoMoreInteractions(accounts);
    }

    @Test
    void returnsEmptyMapWithoutQueryingRepositoryWhenIdsEmptyOrNull_AC_015_5() {
        when(tenantScope.currentWorkspaceId()).thenReturn(WORKSPACE_ID);

        assertThat(directory.findByIds(null)).isEmpty();
        assertThat(directory.findByIds(List.of())).isEmpty();
        assertThat(directory.findByIds(Collections.singletonList(null))).isEmpty();

        verify(tenantScope, times(3)).currentWorkspaceId();
        verifyNoInteractions(accounts);
    }

    @Test
    void requiresBoundWorkspaceBeforeBatchLookup_AC_015_5() {
        when(tenantScope.currentWorkspaceId()).thenThrow(new IllegalStateException("no Workspace is bound"));

        assertThatThrownBy(() -> directory.findByIds(List.of(ACTIVE_ID)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("no Workspace is bound");
        assertThatThrownBy(() -> directory.findByIds(List.of()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("no Workspace is bound");
        verifyNoInteractions(accounts);
    }

    @Test
    void findByIdHandlesNullAndDelegatesPresentOrMissingAccount_AC_015_5() {
        when(tenantScope.currentWorkspaceId()).thenReturn(WORKSPACE_ID);
        Account active = account(ACTIVE_ID, "active@example.test", "Active User", AccountStatus.ACTIVE);
        when(accounts.findById(ACTIVE_ID)).thenReturn(Optional.of(active));
        when(accounts.findById(MISSING_ID)).thenReturn(Optional.empty());

        assertThat(directory.findById(null)).isEmpty();
        assertThat(directory.findById(ACTIVE_ID))
                .contains(new DirectoryAccount(ACTIVE_ID, "active@example.test", "Active User", true));
        assertThat(directory.findById(MISSING_ID)).isEmpty();
        verify(accounts, never()).findById(null);
    }

    @Test
    void defaultFindByIdsDeduplicatesAndSkipsNullAndMissingIds_AC_015_5() {
        DirectoryAccount active = new DirectoryAccount(ACTIVE_ID, "active@example.test", "Active User", true);
        AccountDirectory defaultImpl = id -> ACTIVE_ID.equals(id) ? Optional.of(active) : Optional.empty();

        assertThat(defaultImpl.findByIds(null)).isEmpty();
        assertThat(defaultImpl.findByIds(List.of())).isEmpty();
        assertThat(defaultImpl.findByIds(Arrays.asList(ACTIVE_ID, ACTIVE_ID, MISSING_ID, null)))
                .isEqualTo(Map.of(ACTIVE_ID, active));
    }

    private static Account account(UUID id, String email, String fullName, AccountStatus status) {
        Account account = new Account(email, fullName, status, CREATED_AT);
        ReflectionTestUtils.setField(account, "id", id);
        return account;
    }
}

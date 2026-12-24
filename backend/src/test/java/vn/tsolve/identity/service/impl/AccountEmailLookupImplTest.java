package vn.tsolve.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import vn.tsolve.identity.account.Account;
import vn.tsolve.identity.account.AccountRepository;
import vn.tsolve.identity.account.AccountStatus;
import vn.tsolve.identity.signin.port.TenantScope;

class AccountEmailLookupImplTest {

    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();
    private static final UUID ACCOUNT = UUID.randomUUID();

    private final TenantScope scope = mock(TenantScope.class);
    private final AccountRepository accounts = mock(AccountRepository.class);
    private final AccountEmailLookupImpl lookup = new AccountEmailLookupImpl(scope, accounts);

    static Stream<Arguments> invalidRequests() {
        return Stream.of(
                Arguments.of(WORKSPACE, null, ACCOUNT, IllegalArgumentException.class),
                Arguments.of(WORKSPACE, WORKSPACE, null, IllegalArgumentException.class),
                Arguments.of(OTHER, WORKSPACE, ACCOUNT, IllegalStateException.class));
    }

    @ParameterizedTest
    @MethodSource("invalidRequests")
    void rejectsMissingIdsOrMismatchedWorkspaceWithoutReadingRepository(
            UUID bound, UUID workspaceId, UUID accountId, Class<? extends Throwable> expectedType) {
        when(scope.currentWorkspaceId()).thenReturn(bound);

        assertThatThrownBy(() -> lookup.emailOf(workspaceId, accountId)).isExactlyInstanceOf(expectedType);
        verifyNoInteractions(accounts);
    }

    @Test
    void returnsAccountEmailAndThrowsWhenAccountIsMissing() {
        when(scope.currentWorkspaceId()).thenReturn(WORKSPACE);
        when(accounts.findById(ACCOUNT))
                .thenReturn(Optional.of(new Account("alice@acme.test", "Alice", AccountStatus.ACTIVE, Instant.now())));
        assertThat(lookup.emailOf(WORKSPACE, ACCOUNT)).isEqualTo("alice@acme.test");

        UUID missing = UUID.randomUUID();
        when(accounts.findById(missing)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> lookup.emailOf(WORKSPACE, missing))
                .isExactlyInstanceOf(IllegalStateException.class)
                .hasMessage("no such Account in the Workspace");
    }
}

package vn.tsolve.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import vn.tsolve.identity.account.AccountRepository;
import vn.tsolve.identity.signin.IdentityClock;
import vn.tsolve.identity.signin.port.TenantScope;

class AccountActivityReaderImplTest {

    @Test
    void countsAccountsSignedInWithinLast24HoursInsideWorkspaceScope() {
        UUID workspaceId = UUID.randomUUID();
        Instant now = Instant.parse("2026-12-10T12:00:00Z");
        AccountRepository accounts = mock(AccountRepository.class);
        when(accounts.countSignedInSince(now.minus(Duration.ofHours(24)))).thenReturn(5L);
        TenantScope scope = new TenantScope() {
            @Override
            public UUID currentWorkspaceId() {
                return workspaceId;
            }

            @Override
            public <T> T runIn(UUID id, Supplier<T> work) {
                assertThat(id).isEqualTo(workspaceId);
                return work.get();
            }
        };

        var reader =
                new AccountActivityReaderImpl(scope, accounts, new IdentityClock(Clock.fixed(now, ZoneOffset.UTC)));

        assertThat(reader.activeAccountsInLast24Hours(workspaceId)).isEqualTo(5L);
        verify(accounts).countSignedInSince(now.minus(Duration.ofHours(24)));
    }
}

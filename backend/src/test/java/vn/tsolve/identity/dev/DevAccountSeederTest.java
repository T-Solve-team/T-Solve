package vn.tsolve.identity.dev;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import vn.tsolve.identity.account.Account;
import vn.tsolve.identity.account.AccountRepository;
import vn.tsolve.identity.account.AccountStatus;
import vn.tsolve.identity.signin.port.TenantScope;

class DevAccountSeederTest {

    @Test
    void createsMissingDevAccountWithRolesAndKeepsExistingAccount() {
        TenantScope scope = new TenantScope() {
            @Override
            public UUID currentWorkspaceId() {
                return DevAccounts.ACME_ID;
            }

            @Override
            public <T> T runIn(UUID workspaceId, Supplier<T> work) {
                return work.get();
            }
        };
        AccountRepository accounts = mock(AccountRepository.class);
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        UUID aliceId = UUID.randomUUID();
        Account existingBob = new Account("bob@beta.test", "Bob Beta", AccountStatus.ACTIVE, Instant.now());
        ReflectionTestUtils.setField(existingBob, "id", UUID.randomUUID());

        when(accounts.findByEmail("alice@acme.test")).thenReturn(Optional.empty());
        when(accounts.save(any(Account.class))).thenAnswer(invocation -> {
            Account saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", aliceId);
            return saved;
        });
        when(accounts.findByEmail("bob@beta.test")).thenReturn(Optional.of(existingBob));

        new DevAccountSeeder(scope, accounts, jdbc).run(new DefaultApplicationArguments());

        ArgumentCaptor<Account> saved = ArgumentCaptor.forClass(Account.class);
        verify(accounts, times(1)).save(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("alice@acme.test");
        assertThat(saved.getValue().getFullName()).isEqualTo("Alice Acme");
        assertThat(saved.getValue().getStatus()).isEqualTo(AccountStatus.ACTIVE);
        verify(jdbc, times(1))
                .update(contains("INSERT INTO user_role"), eq(aliceId), eq("ADMIN"), any(Timestamp.class));
    }
}

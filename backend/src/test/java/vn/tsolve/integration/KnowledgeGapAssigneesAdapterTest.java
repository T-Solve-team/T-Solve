package vn.tsolve.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vn.tsolve.identity.dto.DirectoryAccount;
import vn.tsolve.identity.service.AssignableAccounts;
import vn.tsolve.knowledgegap.service.AssigneeOption;

class KnowledgeGapAssigneesAdapterTest {

    private static final UUID ACCOUNT_1 = UUID.fromString("55220000-0000-0000-0000-000000000001");
    private static final UUID ACCOUNT_2 = UUID.fromString("55220000-0000-0000-0000-000000000002");
    private static final UUID ACCOUNT_3 = UUID.fromString("55220000-0000-0000-0000-000000000003");

    private final AssignableAccounts assignableAccounts = mock(AssignableAccounts.class);
    private final KnowledgeGapAssigneesAdapter adapter = new KnowledgeGapAssigneesAdapter(assignableAccounts);

    @Test
    void mapsAccountsToAssigneeOptionsInOrder_AC_004_4() {
        when(assignableAccounts.search("ng", 20))
                .thenReturn(List.of(
                        new DirectoryAccount(ACCOUNT_1, "alice@example.test", "Alice Nguyen", true),
                        new DirectoryAccount(ACCOUNT_2, "bob@example.test", "Bob Tran", true),
                        new DirectoryAccount(ACCOUNT_3, "charlie@example.test", null, true)));

        assertThat(adapter.search("ng", 20))
                .containsExactly(
                        new AssigneeOption(ACCOUNT_1, "Alice Nguyen", "alice@example.test"),
                        new AssigneeOption(ACCOUNT_2, "Bob Tran", "bob@example.test"),
                        new AssigneeOption(ACCOUNT_3, null, "charlie@example.test"));
        verify(assignableAccounts).search("ng", 20);
        verifyNoMoreInteractions(assignableAccounts);
    }

    @Test
    void passesQueryAndLimitThrough_AC_004_4() {
        when(assignableAccounts.search("alice", 5)).thenReturn(List.of());
        when(assignableAccounts.search("bob", 20)).thenReturn(List.of());
        when(assignableAccounts.search(null, 20)).thenReturn(List.of());

        adapter.search("alice", 5);
        adapter.search("bob", 50);
        adapter.search(null, 20);

        verify(assignableAccounts).search("alice", 5);
        verify(assignableAccounts).search("bob", 20);
        verify(assignableAccounts).search(null, 20);
        verifyNoMoreInteractions(assignableAccounts);
    }

    @Test
    void answersEligibilityFromIdentity_AC_004_6() {
        when(assignableAccounts.isAssignable(ACCOUNT_1)).thenReturn(true);
        when(assignableAccounts.isAssignable(ACCOUNT_2)).thenReturn(false);

        assertThat(adapter.isEligible(ACCOUNT_1)).isTrue();
        assertThat(adapter.isEligible(ACCOUNT_2)).isFalse();
        verify(assignableAccounts).isAssignable(ACCOUNT_1);
        verify(assignableAccounts).isAssignable(ACCOUNT_2);
        verifyNoMoreInteractions(assignableAccounts);
    }

    @Test
    void returnsEmptyWhenIdentityFindsNone_AC_004_4() {
        when(assignableAccounts.search("nobody", 20)).thenReturn(List.of());

        assertThat(adapter.search("nobody", 20)).isEmpty();
        verify(assignableAccounts).search("nobody", 20);
        verifyNoMoreInteractions(assignableAccounts);
    }
}

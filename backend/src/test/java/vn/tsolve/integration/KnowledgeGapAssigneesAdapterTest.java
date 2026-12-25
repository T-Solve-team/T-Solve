package vn.tsolve.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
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

    @ParameterizedTest
    @MethodSource("emptySearchForwardingCases")
    void forwardsQueryWithCappedLimitAndReturnsEmptyWhenNoneFound_AC_004_4(
            String query, int requestedLimit, int expectedLimit) {
        when(assignableAccounts.search(query, expectedLimit)).thenReturn(List.of());

        assertThat(adapter.search(query, requestedLimit)).isEmpty();
        verify(assignableAccounts).search(query, expectedLimit);
        verifyNoMoreInteractions(assignableAccounts);
    }

    private static Stream<Arguments> emptySearchForwardingCases() {
        return Stream.of(
                Arguments.of("alice", 5, 5),
                Arguments.of("bob", 50, 20),
                Arguments.of(null, 20, 20),
                Arguments.of("nobody", 20, 20));
    }

    @ParameterizedTest
    @MethodSource("eligibilityCases")
    void answersEligibilityFromIdentity_AC_004_6(UUID accountId, boolean expected) {
        when(assignableAccounts.isAssignable(accountId)).thenReturn(expected);

        assertThat(adapter.isEligible(accountId)).isEqualTo(expected);
        verify(assignableAccounts).isAssignable(accountId);
        verifyNoMoreInteractions(assignableAccounts);
    }

    private static Stream<Arguments> eligibilityCases() {
        return Stream.of(Arguments.of(ACCOUNT_1, true), Arguments.of(ACCOUNT_2, false));
    }
}

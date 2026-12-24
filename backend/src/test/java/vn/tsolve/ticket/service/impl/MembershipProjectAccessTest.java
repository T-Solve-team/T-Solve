package vn.tsolve.ticket.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import vn.tsolve.ticket.repository.ProjectAccessRepository;

class MembershipProjectAccessTest {

    private static final UUID ACCOUNT_ID = UUID.fromString("00000000-0000-0000-0000-000000000010");
    private static final UUID PROJECT_ID = UUID.fromString("00000000-0000-0000-0000-000000000020");

    private final ProjectAccessRepository repository = mock(ProjectAccessRepository.class);
    private final MembershipProjectAccess access = new MembershipProjectAccess(repository);

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void managesActiveDelegatesForValidAccountAndProject(boolean managed) {
        when(repository.managesActive(ACCOUNT_ID, PROJECT_ID)).thenReturn(managed);

        assertThat(access.managesActive(ACCOUNT_ID.toString(), PROJECT_ID)).isEqualTo(managed);
        verify(repository).managesActive(ACCOUNT_ID, PROJECT_ID);
    }

    static Stream<Arguments> invalidManagesActiveArgs() {
        return Stream.of(
                Arguments.of(ACCOUNT_ID.toString(), null),
                Arguments.of(null, PROJECT_ID),
                Arguments.of("not-a-uuid", PROJECT_ID));
    }

    @ParameterizedTest
    @MethodSource("invalidManagesActiveArgs")
    void managesActiveFailsClosedWithoutQueryingForInvalidArguments(String user, UUID projectId) {
        assertThat(access.managesActive(user, projectId)).isFalse();
        verifyNoInteractions(repository);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void isActiveDelegatesWhenProjectIdIsPresent(boolean active) {
        when(repository.isActive(PROJECT_ID)).thenReturn(active);

        assertThat(access.isActive(PROJECT_ID)).isEqualTo(active);
        verify(repository).isActive(PROJECT_ID);
    }

    @Test
    void isActiveReturnsFalseWithoutQueryingWhenProjectIdIsNull() {
        assertThat(access.isActive(null)).isFalse();
        verifyNoInteractions(repository);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "OPS")
    void jiraProjectKeyDelegatesWhenProjectIdIsPresent(String key) {
        when(repository.jiraProjectKey(PROJECT_ID)).thenReturn(Optional.ofNullable(key));

        assertThat(access.jiraProjectKey(PROJECT_ID)).isEqualTo(Optional.ofNullable(key));
        verify(repository).jiraProjectKey(PROJECT_ID);
    }

    @Test
    void jiraProjectKeyReturnsEmptyWithoutQueryingWhenProjectIdIsNull() {
        assertThat(access.jiraProjectKey(null)).isEmpty();
        verifyNoInteractions(repository);
    }
}

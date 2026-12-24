package vn.tsolve.triage.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.tsolve.triage.dto.ManagedProject;
import vn.tsolve.triage.repository.ManagedProjectRepository;

@ExtendWith(MockitoExtension.class)
class MembershipManagedProjectsTest {

    @Mock
    private ManagedProjectRepository repository;

    @InjectMocks
    private MembershipManagedProjects service;

    @Test
    void returnsManagedProjectsForValidAccountId_AC_003_1() {
        UUID accountId = UUID.fromString("00000000-0000-4000-8000-000000000001");
        ManagedProject project = new ManagedProject(1L, "00000000-0000-4000-8000-000000000101", "ITSUP");
        given(repository.managedBy(accountId)).willReturn(List.of(project));

        assertThat(service.of(accountId.toString())).containsExactly(project);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "not-a-uuid")
    void returnsEmptyListWithoutQueryingWhenUserIsNotAUuid_AC_003_3(String user) {
        assertThat(service.of(user)).isEmpty();
        verifyNoInteractions(repository);
    }
}

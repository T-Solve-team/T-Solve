package vn.tsolve.search.scope.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Set;
import org.junit.jupiter.api.Test;
import vn.tsolve.search.scope.repository.ScopeTicketRepository;

class DevAllVisibleScopeTest {
    @Test
    void returnsEveryProjectInBothProjectSets_AC_006_11() {
        var repository = mock(ScopeTicketRepository.class);
        when(repository.activeDepartments()).thenReturn(Set.of(1L));
        when(repository.projects()).thenReturn(Set.of(7L, 9L));

        var scope = new DevAllVisibleScope(repository).of(null);

        assertThat(scope.departmentIds()).containsExactly(1L);
        assertThat(scope.managedProjectIds()).containsExactlyInAnyOrder(7L, 9L);
        assertThat(scope.memberProjectIds()).containsExactlyInAnyOrder(7L, 9L);
        assertThat(scope.writerId()).isEmpty();
        verify(repository).projects();
    }
}

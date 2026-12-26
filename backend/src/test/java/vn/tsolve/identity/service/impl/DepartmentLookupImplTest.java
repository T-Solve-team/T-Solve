package vn.tsolve.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vn.tsolve.common.session.dto.DepartmentRef;
import vn.tsolve.identity.repository.ScopeAccessRepository;

class DepartmentLookupImplTest {

    @Test
    void answersTheOwnDepartmentsOfTheManager() {
        UUID userId = UUID.randomUUID();
        var department = new DepartmentRef(UUID.randomUUID(), "Support");
        ScopeAccessRepository repository = mock(ScopeAccessRepository.class);
        when(repository.managerDepartments(userId)).thenReturn(List.of(department));

        assertThat(new DepartmentLookupImpl(repository).findDepartments(userId)).containsExactly(department);
    }
}

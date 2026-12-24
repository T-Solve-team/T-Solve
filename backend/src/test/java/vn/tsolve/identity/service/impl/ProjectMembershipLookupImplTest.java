package vn.tsolve.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vn.tsolve.common.session.dto.ProjectMembership;
import vn.tsolve.common.session.dto.ProjectRole;
import vn.tsolve.identity.repository.ScopeAccessRepository;

class ProjectMembershipLookupImplTest {

    @Test
    void delegatesFindProjectsToScopeAccessRepository() {
        UUID userId = UUID.randomUUID();
        var membership =
                new ProjectMembership(UUID.randomUUID(), "SUP", UUID.randomUUID(), "Support", ProjectRole.MEMBER);
        ScopeAccessRepository repository = mock(ScopeAccessRepository.class);
        when(repository.projects(userId)).thenReturn(List.of(membership));

        assertThat(new ProjectMembershipLookupImpl(repository).findProjects(userId))
                .containsExactly(membership);
    }
}

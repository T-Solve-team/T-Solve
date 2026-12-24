package vn.tsolve.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vn.tsolve.common.session.dto.ProjectRole;
import vn.tsolve.identity.repository.ProjectRolesRepository;
import vn.tsolve.identity.signin.port.TenantScope;

class ProjectRolesImplTest {

    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final UUID PROJECT = UUID.randomUUID();
    private static final UUID ACCOUNT = UUID.randomUUID();

    private TenantScope scope;
    private ProjectRolesRepository repository;
    private ProjectRolesImpl service;

    @BeforeEach
    void setUp() {
        scope = mock(TenantScope.class);
        repository = mock(ProjectRolesRepository.class);
        when(scope.currentWorkspaceId()).thenReturn(WORKSPACE);
        service = new ProjectRolesImpl(scope, repository);
    }

    @Test
    void returnsEmptyOrFalseWithoutQueryingRepositoryWhenIdIsNull() {
        assertThat(service.projectManagers(null)).isEmpty();
        assertThat(service.resolvers(null)).isEmpty();
        assertThat(service.isProjectManager(null, PROJECT)).isFalse();
        assertThat(service.isProjectManager(ACCOUNT, null)).isFalse();
        assertThat(service.isResolver(null, PROJECT)).isFalse();
        assertThat(service.isResolver(ACCOUNT, null)).isFalse();
        verifyNoInteractions(repository);
    }

    @Test
    void delegatesRoleLookupsAndChecksForNonNullIds() {
        when(repository.findAccounts(PROJECT, ProjectRole.PROJECT_MANAGER)).thenReturn(Set.of(ACCOUNT));
        when(repository.findAccounts(PROJECT, ProjectRole.MEMBER)).thenReturn(Set.of(ACCOUNT));
        when(repository.hasRole(ACCOUNT, PROJECT, ProjectRole.PROJECT_MANAGER)).thenReturn(true);
        when(repository.hasRole(ACCOUNT, PROJECT, ProjectRole.MEMBER)).thenReturn(false);

        assertThat(service.projectManagers(PROJECT)).containsExactly(ACCOUNT);
        assertThat(service.resolvers(PROJECT)).containsExactly(ACCOUNT);
        assertThat(service.isProjectManager(ACCOUNT, PROJECT)).isTrue();
        assertThat(service.isResolver(ACCOUNT, PROJECT)).isFalse();
        verify(repository).findAccounts(PROJECT, ProjectRole.PROJECT_MANAGER);
        verify(repository).findAccounts(PROJECT, ProjectRole.MEMBER);
    }
}

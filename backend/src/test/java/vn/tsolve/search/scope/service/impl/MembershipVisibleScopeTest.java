package vn.tsolve.search.scope.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.session.dto.ProjectMembership;
import vn.tsolve.common.session.dto.ProjectRole;
import vn.tsolve.common.session.lookup.ProjectMembershipLookup;
import vn.tsolve.identity.service.ScopeAccessService;
import vn.tsolve.search.scope.repository.ScopeTicketRepository;
import vn.tsolve.search.scope.repository.ScopeTicketRepository.ActiveDepartment;
import vn.tsolve.search.scope.service.VisibleScope.Scope;

class MembershipVisibleScopeTest {
    private static final TSolveUser USER =
            new TSolveUser(UUID.randomUUID(), "resolver@example.test", "Resolver", Set.of(Role.TICKET_RESOLVER));

    private final ScopeTicketRepository repository = mock(ScopeTicketRepository.class);
    private final ScopeAccessService access = mock(ScopeAccessService.class);
    private final ProjectMembershipLookup memberships = mock(ProjectMembershipLookup.class);
    private final MembershipVisibleScope scope = new MembershipVisibleScope(repository, access, memberships);

    @Test
    void departmentsAreTheActiveOnesIdentityGrantsAndTheWriterIsTheAccountId_AC_012_1_AC_012_3() {
        UUID it = UUID.randomUUID();
        UUID hr = UUID.randomUUID();
        UUID ops = UUID.randomUUID();
        when(repository.activeDepartmentRefs())
                .thenReturn(List.of(department(1L, it), department(2L, hr), department(3L, ops)));
        when(access.canAccessDepartment(USER.id(), it)).thenReturn(true);
        when(access.canAccessDepartment(USER.id(), ops)).thenReturn(true);

        var answer = scope.of(USER);

        assertThat(answer.departmentIds()).containsExactlyInAnyOrder(1L, 3L);
        assertThat(answer.writerId()).contains(USER.id());
    }

    @Test
    void managedProjectsAreTheProjectManagerMembershipsAndMemberProjectsIncludeEveryRole_AC_012_2_AC_012_7() {
        UUID managed = UUID.randomUUID();
        UUID member = UUID.randomUUID();
        when(memberships.findProjects(USER.id()))
                .thenReturn(List.of(
                        membership(managed, ProjectRole.PROJECT_MANAGER), membership(member, ProjectRole.MEMBER)));
        when(repository.projectIds(Set.of(managed))).thenReturn(Set.of(7L));
        when(repository.projectIds(Set.of(member, managed))).thenReturn(Set.of(7L, 9L));

        var answer = scope.of(USER);

        assertThat(answer.memberProjectIds()).containsExactlyInAnyOrder(7L, 9L);
        assertThat(answer.managedProjectIds()).containsExactly(7L);
        verify(memberships).findProjects(USER.id());
        verify(repository).projectIds(Set.of(managed));
    }

    @ParameterizedTest
    @MethodSource("scopes")
    void aScopeIsEmptyOnlyWithoutDepartmentsProjectsAndWriter_AC_012_7(Scope candidate, boolean empty) {
        assertThat(candidate.isEmpty()).isEqualTo(empty);
    }

    private static Stream<Arguments> scopes() {
        return Stream.of(
                Arguments.of(Scope.empty(), true),
                Arguments.of(new Scope(Set.of(), Set.of(), Set.of(), null), true),
                Arguments.of(new Scope(Set.of(1L), Set.of(), Set.of(), Optional.empty()), false),
                Arguments.of(new Scope(Set.of(), Set.of(7L), Set.of(), Optional.empty()), false),
                Arguments.of(new Scope(Set.of(), Set.of(), Set.of(9L), Optional.empty()), false),
                Arguments.of(new Scope(Set.of(), Set.of(), Set.of(), Optional.of(USER.id())), false));
    }

    @Test
    void noGrantedDepartmentAndNoManagedProjectLeavesOnlyTheWriter_AC_012_4() {
        UUID member = UUID.randomUUID();
        when(repository.activeDepartmentRefs()).thenReturn(List.of(department(1L, UUID.randomUUID())));
        when(memberships.findProjects(USER.id())).thenReturn(List.of(membership(member, ProjectRole.MEMBER)));
        when(repository.projectIds(Set.of(member))).thenReturn(Set.of(9L));

        var answer = scope.of(USER);

        assertThat(answer.departmentIds()).isEmpty();
        assertThat(answer.managedProjectIds()).isEmpty();
        assertThat(answer.writerId()).contains(USER.id());
        assertThat(answer.memberProjectIds()).containsExactly(9L);
        verify(repository, never()).projectIds(Set.of());
    }

    @Test
    void readsTheDatabaseOnEveryCall_AC_012_5() {
        scope.of(USER);
        scope.of(USER);

        verify(repository, times(2)).activeDepartmentRefs();
        verify(memberships, times(2)).findProjects(USER.id());
    }

    private static ActiveDepartment department(long id, UUID publicId) {
        return new ActiveDepartment() {
            @Override
            public Long getDepartmentId() {
                return id;
            }

            @Override
            public UUID getPublicId() {
                return publicId;
            }
        };
    }

    private static ProjectMembership membership(UUID projectId, ProjectRole role) {
        return new ProjectMembership(projectId, "KEY", UUID.randomUUID(), "Department", role);
    }
}

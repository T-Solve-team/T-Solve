package vn.tsolve.project.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.tsolve.common.session.dto.DepartmentRef;
import vn.tsolve.identity.service.ProjectRoles;
import vn.tsolve.project.dto.OwnProject;
import vn.tsolve.project.dto.PersonDepartments;
import vn.tsolve.project.repository.PersonDepartmentsRepository;
import vn.tsolve.project.repository.ProjectMemberRepository;

@ExtendWith(MockitoExtension.class)
class MembershipProjectPeopleTest {
    private static final UUID PROJECT = new UUID(542, 300);
    private static final UUID ACCOUNT = new UUID(542, 301);
    private static final UUID DEPARTMENT = new UUID(542, 302);

    @Mock
    private ProjectRoles projectRoles;

    @Mock
    private PersonDepartmentsRepository personDepartments;

    @Mock
    private ProjectMemberRepository members;

    private MembershipProjectPeople people;

    @BeforeEach
    void setUp() {
        people = new MembershipProjectPeople(projectRoles, personDepartments, members);
    }

    @Test
    void delegatesProjectManagersToIdentityProjectRoles_AC_015_2_AC_015_5() {
        Set<UUID> managers = Set.of(ACCOUNT);
        given(projectRoles.projectManagers(PROJECT)).willReturn(managers);

        assertThat(people.projectManagers(PROJECT)).isEqualTo(managers);
        verify(projectRoles).projectManagers(PROJECT);
    }

    @Test
    void delegatesResolversToIdentityProjectRoles_AC_020_1_AC_022_3() {
        Set<UUID> resolvers = Set.of(ACCOUNT);
        given(projectRoles.resolvers(PROJECT)).willReturn(resolvers);

        assertThat(people.resolvers(PROJECT)).isEqualTo(resolvers);
        verify(projectRoles).resolvers(PROJECT);
    }

    @Test
    void delegatesIsProjectManagerToIdentityProjectRoles_AC_001_3() {
        given(projectRoles.isProjectManager(ACCOUNT, PROJECT)).willReturn(true);

        assertThat(people.isProjectManager(ACCOUNT, PROJECT)).isTrue();
        verify(projectRoles).isProjectManager(ACCOUNT, PROJECT);
    }

    @Test
    void keepsTheProjectsWhereTheAccountIsResolverOrProjectManager_AC_024_1() {
        OwnProject resolved = new OwnProject(new UUID(1, 1), "AAA");
        OwnProject managed = new OwnProject(new UUID(1, 2), "BBB");
        OwnProject other = new OwnProject(new UUID(1, 3), "CCC");
        given(members.activeProjectsOf(ACCOUNT)).willReturn(List.of(resolved, managed, other));
        given(projectRoles.isResolver(ACCOUNT, resolved.projectId())).willReturn(true);
        given(projectRoles.isProjectManager(ACCOUNT, managed.projectId())).willReturn(true);

        assertThat(people.ownProjects(ACCOUNT)).containsExactly(resolved, managed);
    }

    @Test
    void mapsRepositoryDepartmentLookupResult_AC_015_2_AC_015_6() {
        PersonDepartments found =
                new PersonDepartments(ACCOUNT, "Alice Nguyen", List.of(new DepartmentRef(DEPARTMENT, "Operations")));
        given(personDepartments.findByAccountId(ACCOUNT)).willReturn(Optional.of(found));

        assertThat(people.departmentsOf(ACCOUNT)).contains(found);
        verify(personDepartments).findByAccountId(ACCOUNT);
    }

    @Test
    void returnsEmptyWhenAccountDoesNotExistOrIdIsNull_AC_015_2_AC_015_6() {
        given(personDepartments.findByAccountId(ACCOUNT)).willReturn(Optional.empty());

        assertThat(people.departmentsOf(ACCOUNT)).isEmpty();
        assertThat(people.departmentsOf(null)).isEmpty();
        verifyNoInteractions(projectRoles);
    }
}

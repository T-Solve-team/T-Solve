package vn.tsolve.project.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.tsolve.project.dto.PersonDepartment;
import vn.tsolve.project.dto.ProjectState;
import vn.tsolve.project.dto.WaitingReason;
import vn.tsolve.project.dto.WaitingReasonCode;
import vn.tsolve.project.entity.ProjectStatus;
import vn.tsolve.project.repository.ProjectSettingsRepository.ProjectSettingsRow;
import vn.tsolve.project.service.ProjectPeople;

@ExtendWith(MockitoExtension.class)
class ProjectStateResolverTest {
    private static final UUID PROJECT = new UUID(542, 100);
    private static final UUID DEPT_A = new UUID(542, 1);
    private static final UUID DEPT_B = new UUID(542, 2);
    private static final UUID PM_ALICE = new UUID(542, 11);
    private static final UUID PM_BOB = new UUID(542, 12);
    private static final UUID PM_ZOE = new UUID(542, 13);

    @Mock
    private ProjectPeople people;

    private ProjectStateResolver resolver;

    @BeforeEach
    void setUp() {
        resolver = new ProjectStateResolver(people);
    }

    @Test
    void returnsRemovedWhenStatusIsRemoved_AC_015_5() {
        ProjectSettingsRow withDept = row(ProjectStatus.REMOVED, DEPT_A);
        ProjectSettingsRow withoutDept = row(ProjectStatus.REMOVED, null);

        assertThat(resolver.state(withDept)).isEqualTo(ProjectState.REMOVED);
        assertThat(resolver.state(withoutDept)).isEqualTo(ProjectState.REMOVED);
        verifyNoInteractions(people);
    }

    @Test
    void returnsActiveWhenActiveProjectHasManagerAndDepartment_AC_015_5() {
        given(people.projectManagers(PROJECT)).willReturn(Set.of(PM_ALICE));

        assertThat(resolver.state(row(ProjectStatus.ACTIVE, DEPT_A))).isEqualTo(ProjectState.ACTIVE);
    }

    @Test
    void returnsWaitingToCompleteWhenActiveProjectHasNoProjectManager_AC_015_5() {
        given(people.projectManagers(PROJECT)).willReturn(Set.of());

        assertThat(resolver.state(row(ProjectStatus.ACTIVE, DEPT_A))).isEqualTo(ProjectState.WAITING_TO_COMPLETE);
    }

    @Test
    void returnsWaitingToCompleteWhenActiveProjectHasNoDepartment_AC_015_5() {
        assertThat(resolver.state(row(ProjectStatus.ACTIVE, null))).isEqualTo(ProjectState.WAITING_TO_COMPLETE);
    }

    @Test
    void returnsWaitingToCompleteWhenActiveProjectHasNeitherManagerNorDepartment_AC_015_5() {
        assertThat(resolver.state(row(ProjectStatus.ACTIVE, null))).isEqualTo(ProjectState.WAITING_TO_COMPLETE);
    }

    @Test
    void returnsNoWaitingReasonWhenProjectIsRemoved_AC_015_6() {
        assertThat(resolver.waitingReason(row(ProjectStatus.REMOVED, null))).isEmpty();
        verifyNoInteractions(people);
    }

    @Test
    void returnsNoWaitingReasonWhenProjectIsActive_AC_015_6() {
        given(people.projectManagers(PROJECT)).willReturn(Set.of(PM_ALICE, PM_BOB));

        assertThat(resolver.waitingReason(row(ProjectStatus.ACTIVE, DEPT_A))).isEmpty();
    }

    @Test
    void returnsNoProjectManagerReasonWhenNoManagersExist_AC_015_6() {
        given(people.projectManagers(PROJECT)).willReturn(Set.of());

        WaitingReason expected = new WaitingReason(WaitingReasonCode.NO_PROJECT_MANAGER, List.of());
        assertThat(resolver.waitingReason(row(ProjectStatus.ACTIVE, DEPT_A))).contains(expected);
        assertThat(resolver.waitingReason(row(ProjectStatus.ACTIVE, null))).contains(expected);
    }

    @Test
    void returnsSeveralDepartmentsInStableNameOrderBeforeWithoutDepartment_AC_015_6() {
        Set<UUID> managers = new LinkedHashSet<>(List.of(PM_ZOE, PM_BOB, PM_ALICE));
        PersonDepartment zoe = new PersonDepartment(PM_ZOE, "Zoe Tran", DEPT_B, "Support");
        PersonDepartment bob = new PersonDepartment(PM_BOB, "Bob Le", null, null);
        PersonDepartment alice = new PersonDepartment(PM_ALICE, "Alice Nguyen", DEPT_A, "Operations");
        given(people.projectManagers(PROJECT)).willReturn(managers);
        given(people.departmentOf(PM_ZOE)).willReturn(Optional.of(zoe));
        given(people.departmentOf(PM_BOB)).willReturn(Optional.of(bob));
        given(people.departmentOf(PM_ALICE)).willReturn(Optional.of(alice));

        List<PersonDepartment> ordered = List.of(alice, bob, zoe);
        WaitingReason expected = new WaitingReason(WaitingReasonCode.PROJECT_MANAGERS_IN_SEVERAL_DEPARTMENTS, ordered);
        assertThat(resolver.waitingReason(row(ProjectStatus.ACTIVE, null))).contains(expected);
    }

    @Test
    void returnsFirstProjectManagerWithoutDepartmentInStableNameOrder_AC_015_6() {
        Set<UUID> managers = new LinkedHashSet<>(List.of(PM_ZOE, PM_BOB, PM_ALICE));
        PersonDepartment zoe = new PersonDepartment(PM_ZOE, "Zoe Tran", null, null);
        PersonDepartment bob = new PersonDepartment(PM_BOB, "Bob Le", DEPT_A, "Operations");
        PersonDepartment alice = new PersonDepartment(PM_ALICE, "Alice Nguyen", null, null);
        given(people.projectManagers(PROJECT)).willReturn(managers);
        given(people.departmentOf(PM_ZOE)).willReturn(Optional.of(zoe));
        given(people.departmentOf(PM_BOB)).willReturn(Optional.of(bob));
        given(people.departmentOf(PM_ALICE)).willReturn(Optional.of(alice));

        WaitingReason expected =
                new WaitingReason(WaitingReasonCode.PROJECT_MANAGER_WITHOUT_DEPARTMENT, List.of(alice));
        assertThat(resolver.waitingReason(row(ProjectStatus.ACTIVE, null))).contains(expected);
    }

    @Test
    void treatsMissingAccountRecordAsProjectManagerWithoutDepartment_AC_015_6() {
        given(people.projectManagers(PROJECT)).willReturn(Set.of(PM_ALICE));
        given(people.departmentOf(PM_ALICE)).willReturn(Optional.empty());

        PersonDepartment missing = new PersonDepartment(PM_ALICE, null, null, null);
        WaitingReason expected =
                new WaitingReason(WaitingReasonCode.PROJECT_MANAGER_WITHOUT_DEPARTMENT, List.of(missing));
        assertThat(resolver.waitingReason(row(ProjectStatus.ACTIVE, null))).contains(expected);
    }

    @Test
    void ordersNullFullNameLastWhenChoosingFirstManagerWithoutDepartment_AC_015_6() {
        Set<UUID> managers = new LinkedHashSet<>(List.of(PM_BOB, PM_ALICE));
        PersonDepartment unnamed = new PersonDepartment(PM_BOB, null, null, null);
        PersonDepartment alice = new PersonDepartment(PM_ALICE, "Alice Nguyen", null, null);
        given(people.projectManagers(PROJECT)).willReturn(managers);
        given(people.departmentOf(PM_BOB)).willReturn(Optional.of(unnamed));
        given(people.departmentOf(PM_ALICE)).willReturn(Optional.of(alice));

        WaitingReason expected =
                new WaitingReason(WaitingReasonCode.PROJECT_MANAGER_WITHOUT_DEPARTMENT, List.of(alice));
        assertThat(resolver.waitingReason(row(ProjectStatus.ACTIVE, null))).contains(expected);
    }

    @Test
    void returnsEmptyWaitingReasonWhenManagersShareOneDepartmentPendingSync_AC_015_2_AC_015_6() {
        PersonDepartment alice = new PersonDepartment(PM_ALICE, "Alice Nguyen", DEPT_A, "Operations");
        PersonDepartment bob = new PersonDepartment(PM_BOB, "Bob Le", DEPT_A, "Operations");
        given(people.projectManagers(PROJECT)).willReturn(Set.of(PM_ALICE, PM_BOB));
        given(people.departmentOf(PM_ALICE)).willReturn(Optional.of(alice));
        given(people.departmentOf(PM_BOB)).willReturn(Optional.of(bob));

        ProjectSettingsRow pendingSync = row(ProjectStatus.ACTIVE, null);
        assertThat(resolver.state(pendingSync)).isEqualTo(ProjectState.WAITING_TO_COMPLETE);
        assertThat(resolver.waitingReason(pendingSync)).isEmpty();
    }

    private static ProjectSettingsRow row(ProjectStatus status, UUID departmentId) {
        return new ProjectSettingsRow(
                PROJECT, status, departmentId, true, null, false, 8, 16, null, null, null, null, null);
    }
}

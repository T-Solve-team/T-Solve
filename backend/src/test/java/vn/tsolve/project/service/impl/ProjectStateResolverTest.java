package vn.tsolve.project.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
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
    private static final UUID PM_BLANK = new UUID(542, 14);
    private static final UUID PM_MISSING = new UUID(542, 15);

    @Mock
    private ProjectPeople people;

    private ProjectStateResolver resolver;

    @BeforeEach
    void setUp() {
        resolver = new ProjectStateResolver(people);
    }

    @Test
    void returnsRemovedWhenStatusIsRemoved_AC_015_5() {
        assertThat(resolver.state(row(ProjectStatus.REMOVED, DEPT_A))).isEqualTo(ProjectState.REMOVED);
        assertThat(resolver.state(row(ProjectStatus.REMOVED, null))).isEqualTo(ProjectState.REMOVED);
        verifyNoInteractions(people);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("activeProjectStates")
    void resolvesActiveOrWaitingState_AC_015_5(
            String scenario, UUID departmentId, Consumer<ProjectPeople> stubPeople, ProjectState expected) {
        stubPeople.accept(people);

        assertThat(resolver.state(row(ProjectStatus.ACTIVE, departmentId))).isEqualTo(expected);
    }

    private static Stream<Arguments> activeProjectStates() {
        return Stream.of(
                Arguments.of(
                        "has manager and department",
                        DEPT_A,
                        (Consumer<ProjectPeople>)
                                p -> given(p.projectManagers(PROJECT)).willReturn(Set.of(PM_ALICE)),
                        ProjectState.ACTIVE),
                Arguments.of(
                        "has department but no manager",
                        DEPT_A,
                        (Consumer<ProjectPeople>)
                                p -> given(p.projectManagers(PROJECT)).willReturn(Set.of()),
                        ProjectState.WAITING_TO_COMPLETE),
                Arguments.of(
                        "has no department", null, (Consumer<ProjectPeople>) p -> {}, ProjectState.WAITING_TO_COMPLETE),
                Arguments.of(
                        "has managers but its department is still pending sync",
                        null,
                        (Consumer<ProjectPeople>)
                                p -> lenient().when(p.projectManagers(PROJECT)).thenReturn(Set.of(PM_ALICE, PM_BOB)),
                        ProjectState.WAITING_TO_COMPLETE));
    }

    @Test
    void returnsNoWaitingReasonWhenProjectIsRemoved_AC_015_6() {
        assertThat(resolver.waitingReason(row(ProjectStatus.REMOVED, null))).isEmpty();
        verifyNoInteractions(people);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("waitingReasonCases")
    void resolvesWaitingReason_AC_015_2_AC_015_6(
            String scenario, UUID departmentId, Consumer<ProjectPeople> stubPeople, Optional<WaitingReason> expected) {
        stubPeople.accept(people);

        assertThat(resolver.waitingReason(row(ProjectStatus.ACTIVE, departmentId)))
                .isEqualTo(expected);
    }

    private static Stream<Arguments> waitingReasonCases() {
        PersonDepartment aliceOps = new PersonDepartment(PM_ALICE, "Alice Nguyen", DEPT_A, "Operations");
        PersonDepartment bobOps = new PersonDepartment(PM_BOB, "Bob Le", DEPT_A, "Operations");
        PersonDepartment bobNoDept = new PersonDepartment(PM_BOB, "Bob Le", null, null);
        PersonDepartment zoeSup = new PersonDepartment(PM_ZOE, "Zoe Tran", DEPT_B, "Support");
        PersonDepartment aliceNoDept = new PersonDepartment(PM_ALICE, "Alice Nguyen", null, null);
        PersonDepartment zoeNoDept = new PersonDepartment(PM_ZOE, "Zoe Tran", null, null);
        PersonDepartment missingAlice = new PersonDepartment(PM_ALICE, null, null, null);
        PersonDepartment unnamedBob = new PersonDepartment(PM_BOB, null, null, null);
        PersonDepartment aliceUpper1 = new PersonDepartment(PM_ALICE, "Alice", DEPT_A, "Operations");
        PersonDepartment aliceUpper2 = new PersonDepartment(PM_BOB, "Alice", DEPT_A, "Operations");
        PersonDepartment aliceLower = new PersonDepartment(PM_ZOE, "alice", DEPT_B, "Support");

        return Stream.of(
                Arguments.of(
                        "active with department and managers",
                        DEPT_A,
                        (Consumer<ProjectPeople>)
                                p -> given(p.projectManagers(PROJECT)).willReturn(Set.of(PM_ALICE, PM_BOB)),
                        Optional.empty()),
                Arguments.of(
                        "no managers with department",
                        DEPT_A,
                        (Consumer<ProjectPeople>)
                                p -> given(p.projectManagers(PROJECT)).willReturn(Set.of()),
                        Optional.of(new WaitingReason(WaitingReasonCode.NO_PROJECT_MANAGER, List.of()))),
                Arguments.of(
                        "no managers without department",
                        null,
                        (Consumer<ProjectPeople>)
                                p -> given(p.projectManagers(PROJECT)).willReturn(Set.of()),
                        Optional.of(new WaitingReason(WaitingReasonCode.NO_PROJECT_MANAGER, List.of()))),
                Arguments.of(
                        "several departments takes precedence in name order",
                        null,
                        (Consumer<ProjectPeople>) p -> {
                            given(p.projectManagers(PROJECT))
                                    .willReturn(new LinkedHashSet<>(List.of(PM_ZOE, PM_BOB, PM_ALICE)));
                            given(p.departmentOf(PM_ZOE)).willReturn(Optional.of(zoeSup));
                            given(p.departmentOf(PM_BOB)).willReturn(Optional.of(bobNoDept));
                            given(p.departmentOf(PM_ALICE)).willReturn(Optional.of(aliceOps));
                        },
                        Optional.of(new WaitingReason(
                                WaitingReasonCode.PROJECT_MANAGERS_IN_SEVERAL_DEPARTMENTS,
                                List.of(aliceOps, bobNoDept, zoeSup)))),
                Arguments.of(
                        "several departments tie-breaks by exact case then account id",
                        null,
                        (Consumer<ProjectPeople>) p -> {
                            given(p.projectManagers(PROJECT))
                                    .willReturn(new LinkedHashSet<>(List.of(PM_ZOE, PM_BOB, PM_ALICE)));
                            given(p.departmentOf(PM_ZOE)).willReturn(Optional.of(aliceLower));
                            given(p.departmentOf(PM_BOB)).willReturn(Optional.of(aliceUpper2));
                            given(p.departmentOf(PM_ALICE)).willReturn(Optional.of(aliceUpper1));
                        },
                        Optional.of(new WaitingReason(
                                WaitingReasonCode.PROJECT_MANAGERS_IN_SEVERAL_DEPARTMENTS,
                                List.of(aliceUpper1, aliceUpper2, aliceLower)))),
                Arguments.of(
                        "first manager without department in name order",
                        null,
                        (Consumer<ProjectPeople>) p -> {
                            given(p.projectManagers(PROJECT))
                                    .willReturn(new LinkedHashSet<>(List.of(PM_ZOE, PM_BOB, PM_ALICE)));
                            given(p.departmentOf(PM_ZOE)).willReturn(Optional.of(zoeNoDept));
                            given(p.departmentOf(PM_BOB)).willReturn(Optional.of(bobOps));
                            given(p.departmentOf(PM_ALICE)).willReturn(Optional.of(aliceNoDept));
                        },
                        Optional.of(new WaitingReason(
                                WaitingReasonCode.PROJECT_MANAGER_WITHOUT_DEPARTMENT, List.of(aliceNoDept)))),
                Arguments.of(
                        "missing account record treated as without department",
                        null,
                        (Consumer<ProjectPeople>) p -> {
                            given(p.projectManagers(PROJECT)).willReturn(Set.of(PM_ALICE));
                            given(p.departmentOf(PM_ALICE)).willReturn(Optional.empty());
                        },
                        Optional.of(new WaitingReason(
                                WaitingReasonCode.PROJECT_MANAGER_WITHOUT_DEPARTMENT, List.of(missingAlice)))),
                Arguments.of(
                        "null fullName ordered last",
                        null,
                        (Consumer<ProjectPeople>) p -> {
                            given(p.projectManagers(PROJECT))
                                    .willReturn(new LinkedHashSet<>(List.of(PM_BOB, PM_ALICE)));
                            given(p.departmentOf(PM_BOB)).willReturn(Optional.of(unnamedBob));
                            given(p.departmentOf(PM_ALICE)).willReturn(Optional.of(aliceNoDept));
                        },
                        Optional.of(new WaitingReason(
                                WaitingReasonCode.PROJECT_MANAGER_WITHOUT_DEPARTMENT, List.of(aliceNoDept)))),
                Arguments.of(
                        "managers share one department pending sync",
                        null,
                        (Consumer<ProjectPeople>) p -> {
                            given(p.projectManagers(PROJECT)).willReturn(Set.of(PM_ALICE, PM_BOB));
                            given(p.departmentOf(PM_ALICE)).willReturn(Optional.of(aliceOps));
                            given(p.departmentOf(PM_BOB)).willReturn(Optional.of(bobOps));
                        },
                        Optional.empty()));
    }

    @Test
    void sortsNonBlankProjectManagerNamesIgnoringCaseAndSkipsNullOrBlank_AC_001_1_AC_013_2_AC_017_1() {
        given(people.projectManagers(PROJECT))
                .willReturn(new LinkedHashSet<>(List.of(PM_ZOE, PM_BOB, PM_ALICE, PM_BLANK, PM_MISSING)));
        given(people.departmentOf(PM_ZOE))
                .willReturn(Optional.of(new PersonDepartment(PM_ZOE, "bob", DEPT_A, "Operations")));
        given(people.departmentOf(PM_BOB))
                .willReturn(Optional.of(new PersonDepartment(PM_BOB, "Bob", DEPT_A, "Operations")));
        given(people.departmentOf(PM_ALICE))
                .willReturn(Optional.of(new PersonDepartment(PM_ALICE, "Alice", DEPT_A, "Operations")));
        given(people.departmentOf(PM_BLANK))
                .willReturn(Optional.of(new PersonDepartment(PM_BLANK, "   ", DEPT_A, "Operations")));
        given(people.departmentOf(PM_MISSING)).willReturn(Optional.empty());

        assertThat(resolver.projectManagerNames(PROJECT)).containsExactly("Alice", "Bob", "bob");
    }

    private static ProjectSettingsRow row(ProjectStatus status, UUID departmentId) {
        return new ProjectSettingsRow(
                PROJECT, status, departmentId, true, null, false, 8, 16, null, null, null, null, null);
    }
}

package vn.tsolve.project.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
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
import vn.tsolve.identity.service.ProjectCategoryDepartments;
import vn.tsolve.project.dto.PersonDepartment;
import vn.tsolve.project.service.ProjectPeople;

@ExtendWith(MockitoExtension.class)
class DepartmentDeciderTest {
    private static final UUID PROJECT = new UUID(542, 200);
    private static final UUID DEPT_A = new UUID(542, 1);
    private static final UUID DEPT_B = new UUID(542, 2);
    private static final UUID PM_A = new UUID(542, 21);
    private static final UUID PM_B = new UUID(542, 22);

    @Mock
    private ProjectCategoryDepartments categoryDepartments;

    @Mock
    private ProjectPeople people;

    private DepartmentDecider decider;

    @BeforeEach
    void setUp() {
        decider = new DepartmentDecider(categoryDepartments, people);
    }

    @Test
    void usesMappedCategoryDepartmentOverProjectManagers_AC_015_2() {
        given(categoryDepartments.departmentOf("10001")).willReturn(Optional.of(DEPT_A));

        assertThat(decider.decide(PROJECT, "10001")).contains(DEPT_A);
        verifyNoInteractions(people);
    }

    @Test
    void fallsBackToProjectManagersDepartmentWhenCategoryIsUnmapped_AC_015_2() {
        given(categoryDepartments.departmentOf("10099")).willReturn(Optional.empty());
        given(people.projectManagers(PROJECT)).willReturn(Set.of(PM_A));
        given(people.departmentOf(PM_A)).willReturn(Optional.of(new PersonDepartment(PM_A, "Alice", DEPT_B, "Ops")));

        assertThat(decider.decide(PROJECT, "10099")).contains(DEPT_B);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("projectManagerDecisionCases")
    void decidesFromProjectManagersWhenCategoryIsNull_AC_015_2(
            String scenario, Consumer<ProjectPeople> stubPeople, Optional<UUID> expected) {
        stubPeople.accept(people);

        assertThat(decider.decide(PROJECT, null)).isEqualTo(expected);
        verifyNoInteractions(categoryDepartments);
    }

    private static Stream<Arguments> projectManagerDecisionCases() {
        return Stream.of(
                Arguments.of(
                        "single manager with department",
                        (Consumer<ProjectPeople>) p -> {
                            given(p.projectManagers(PROJECT)).willReturn(Set.of(PM_A));
                            given(p.departmentOf(PM_A))
                                    .willReturn(Optional.of(new PersonDepartment(PM_A, "Alice", DEPT_A, "Ops")));
                        },
                        Optional.of(DEPT_A)),
                Arguments.of(
                        "two managers in same department",
                        (Consumer<ProjectPeople>) p -> {
                            given(p.projectManagers(PROJECT)).willReturn(Set.of(PM_A, PM_B));
                            given(p.departmentOf(PM_A))
                                    .willReturn(Optional.of(new PersonDepartment(PM_A, "Alice", DEPT_A, "Ops")));
                            given(p.departmentOf(PM_B))
                                    .willReturn(Optional.of(new PersonDepartment(PM_B, "Bob", DEPT_A, "Ops")));
                        },
                        Optional.of(DEPT_A)),
                Arguments.of(
                        "no project managers",
                        (Consumer<ProjectPeople>)
                                p -> given(p.projectManagers(PROJECT)).willReturn(Set.of()),
                        Optional.empty()),
                Arguments.of(
                        "second manager has no department",
                        (Consumer<ProjectPeople>) p -> {
                            given(p.projectManagers(PROJECT)).willReturn(new LinkedHashSet<>(List.of(PM_A, PM_B)));
                            given(p.departmentOf(PM_A))
                                    .willReturn(Optional.of(new PersonDepartment(PM_A, "Alice", DEPT_A, "Ops")));
                            given(p.departmentOf(PM_B))
                                    .willReturn(Optional.of(new PersonDepartment(PM_B, "Bob", null, null)));
                        },
                        Optional.empty()),
                Arguments.of(
                        "manager account is missing",
                        (Consumer<ProjectPeople>) p -> {
                            given(p.projectManagers(PROJECT)).willReturn(Set.of(PM_A));
                            given(p.departmentOf(PM_A)).willReturn(Optional.empty());
                        },
                        Optional.empty()),
                Arguments.of(
                        "two managers in different departments",
                        (Consumer<ProjectPeople>) p -> {
                            given(p.projectManagers(PROJECT)).willReturn(new LinkedHashSet<>(List.of(PM_A, PM_B)));
                            given(p.departmentOf(PM_A))
                                    .willReturn(Optional.of(new PersonDepartment(PM_A, "Alice", DEPT_A, "Ops")));
                            given(p.departmentOf(PM_B))
                                    .willReturn(Optional.of(new PersonDepartment(PM_B, "Bob", DEPT_B, "Support")));
                        },
                        Optional.empty()));
    }
}

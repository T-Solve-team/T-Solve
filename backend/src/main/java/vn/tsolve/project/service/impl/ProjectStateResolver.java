package vn.tsolve.project.service.impl;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;
import vn.tsolve.common.session.dto.DepartmentRef;
import vn.tsolve.project.dto.PersonDepartments;
import vn.tsolve.project.dto.ProjectState;
import vn.tsolve.project.dto.WaitingReason;
import vn.tsolve.project.dto.WaitingReasonCode;
import vn.tsolve.project.entity.ProjectStatus;
import vn.tsolve.project.repository.ProjectSettingsRepository.ProjectSettingsRow;
import vn.tsolve.project.service.ProjectPeople;

/** Computes a Project's transient state and waiting reason without storing them (AC-015.5, AC-015.6). */
@Component
public class ProjectStateResolver {
    private static final Comparator<String> CI_NAME = Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER);
    private static final Comparator<String> EXACT_NAME = Comparator.nullsLast(Comparator.naturalOrder());

    private final ProjectPeople people;

    public ProjectStateResolver(ProjectPeople people) {
        this.people = people;
    }

    /** Computed Project state: REMOVED by status, WAITING_TO_COMPLETE if missing a PM or Department, else ACTIVE. */
    public ProjectState state(ProjectSettingsRow row) {
        if (row.status() == ProjectStatus.REMOVED) {
            return ProjectState.REMOVED;
        }
        if (row.departmentId() == null
                || people.projectManagers(row.projectId()).isEmpty()) {
            return ProjectState.WAITING_TO_COMPLETE;
        }
        return ProjectState.ACTIVE;
    }

    /** Waiting reason in AC-015.6 precedence order while the Project is WAITING_TO_COMPLETE, otherwise empty. */
    public Optional<WaitingReason> waitingReason(ProjectSettingsRow row) {
        if (row.status() == ProjectStatus.REMOVED) {
            return Optional.empty();
        }
        Set<UUID> managerIds = people.projectManagers(row.projectId());
        if (managerIds.isEmpty()) {
            return Optional.of(new WaitingReason(WaitingReasonCode.NO_PROJECT_MANAGER, List.of()));
        }
        if (row.departmentId() != null) {
            return Optional.empty();
        }
        List<PersonDepartments> managers = managerIds.stream()
                .map(this::personOrMissing)
                .sorted(ProjectStateResolver::compareByName)
                .toList();
        long distinctDepartments = managers.stream()
                .flatMap(person -> person.departments().stream())
                .map(DepartmentRef::departmentId)
                .distinct()
                .count();
        boolean sharesOne = SharedDepartments.of(managers.stream()
                                .map(PersonDepartments::departments)
                                .toList())
                        .size()
                == 1;
        if (distinctDepartments >= 2 && !sharesOne) {
            return Optional.of(new WaitingReason(WaitingReasonCode.PROJECT_MANAGERS_IN_SEVERAL_DEPARTMENTS, managers));
        }
        Optional<PersonDepartments> withoutDepartment = managers.stream()
                .filter(person -> person.departments().isEmpty())
                .findFirst();
        if (withoutDepartment.isPresent()) {
            WaitingReason reason = new WaitingReason(
                    WaitingReasonCode.PROJECT_MANAGER_WITHOUT_DEPARTMENT, List.of(withoutDepartment.get()));
            return Optional.of(reason);
        }
        // All Project Managers share exactly one Department; the next sync sets the Project's Department (AC-015.2).
        return Optional.empty();
    }

    /** Full names of the Project's Active Project Managers, sorted ignoring case (AC-001.1, AC-013.2, AC-017.1). */
    public List<String> projectManagerNames(UUID projectId) {
        return people.projectManagers(projectId).stream()
                .map(this::personOrMissing)
                .map(PersonDepartments::fullName)
                .filter(name -> name != null && !name.isBlank())
                .sorted(CI_NAME.thenComparing(EXACT_NAME))
                .toList();
    }

    private PersonDepartments personOrMissing(UUID accountId) {
        return people.departmentsOf(accountId).orElseGet(() -> new PersonDepartments(accountId, null, List.of()));
    }

    private static int compareByName(PersonDepartments first, PersonDepartments second) {
        int byIgnoreCase = CI_NAME.compare(first.fullName(), second.fullName());
        if (byIgnoreCase != 0) {
            return byIgnoreCase;
        }
        int byExactName = EXACT_NAME.compare(first.fullName(), second.fullName());
        if (byExactName != 0) {
            return byExactName;
        }
        return first.accountId().compareTo(second.accountId());
    }
}

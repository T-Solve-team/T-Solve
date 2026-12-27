package vn.tsolve.project.dto;

import java.util.List;

/**
 * Waiting reason for a Project in WAITING_TO_COMPLETE (AC-015.6): every Project Manager for several Departments, the
 * first without a Department in name order for a missing Department, or empty when no Project Manager exists.
 */
public record WaitingReason(WaitingReasonCode code, List<PersonDepartments> people) {
    public WaitingReason {
        people = people == null ? List.of() : List.copyOf(people);
    }
}

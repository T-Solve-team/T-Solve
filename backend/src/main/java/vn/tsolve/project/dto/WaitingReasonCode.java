package vn.tsolve.project.dto;

/** Why an active Project is waiting to complete, ordered by precedence (AC-015.6). */
public enum WaitingReasonCode {
    NO_PROJECT_MANAGER,
    PROJECT_MANAGERS_IN_SEVERAL_DEPARTMENTS,
    PROJECT_MANAGER_WITHOUT_DEPARTMENT
}

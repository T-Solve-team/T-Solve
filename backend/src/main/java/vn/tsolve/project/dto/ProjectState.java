package vn.tsolve.project.dto;

/** Computed state of a Project; never stored (AC-015.5). */
public enum ProjectState {
    ACTIVE,
    WAITING_TO_COMPLETE,
    REMOVED
}

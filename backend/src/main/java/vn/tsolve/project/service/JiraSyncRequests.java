package vn.tsolve.project.service;

/** Requests an immediate Jira synchronisation run for the bound Workspace (AC-014.4, AC-014.5, design W2). */
public interface JiraSyncRequests {
    /** Asks identity to run a synchronisation for the bound Workspace (AC-014.4). */
    void requestRun();
}

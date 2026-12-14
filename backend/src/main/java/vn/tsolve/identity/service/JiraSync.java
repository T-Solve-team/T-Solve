package vn.tsolve.identity.service;

import java.util.UUID;

/** Queues a Jira user synchronisation run of the bound Workspace, as "Sync now" does (AC-015.9, AC-013.2). */
public interface JiraSync {
    /** Id of the queued run, or of the run already queued or running. */
    UUID requestRun();
}

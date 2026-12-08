package vn.tsolve.identity.service;

import vn.tsolve.identity.dto.JiraSyncRunResponse;

public interface JiraSyncService {
    /** Reserves one run in the bound Workspace and offers it to the worker. */
    void queueRun();

    /** Reserves work for a recurring tick or redelivers a run left running by an interrupted worker. */
    void queueRecurringRun();

    JiraSyncRunResponse getLatestRun();
}

package vn.tsolve.jiraapp.service;

import java.util.UUID;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.jiraapp.dto.SolutionCheckJob;
import vn.tsolve.jiraapp.dto.SolutionCheckJobResult;
import vn.tsolve.jiraapp.dto.SolutionCheckRequest;

/** The checks of the Solution Form before Finish submits, and their other way out (jira-app AC-004.11 to AC-004.21). */
public interface SolutionCheckService {

    /**
     * Starts the job that looks for a very close Solution and for sensitive text (AC-004.19); 503 MSG06 when the pool
     * is full or the job cannot be stored.
     */
    SolutionCheckJob start(JiraAppPrincipal caller, String issueKey, SolutionCheckRequest request);

    /** The caller's own job; 404 MSG06 for any other one (AC-007.6). */
    SolutionCheckJobResult result(JiraAppPrincipal caller, UUID jobId);

    /**
     * Records that an existing Solution solved the issue and deletes the caller's Draft; creates no ticket (AC-004.14).
     * Only for a Resolver of the Project, and never for an issue that already has a ticket (AC-004.21).
     */
    void useExisting(JiraAppPrincipal caller, String issueKey, UUID solutionId);
}

package vn.tsolve.jiraapp.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** The checks' answer once the job is DONE; only the status before that (jira-app AC-004.19). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SolutionCheckJobResult(
        JiraAppJobStatus status, MergeCandidate merge, List<SensitiveText> findings, Boolean aiChecked) {

    public static SolutionCheckJobResult of(JiraAppJobStatus status, SolutionChecks checks) {
        return checks == null
                ? new SolutionCheckJobResult(status, null, null, null)
                : new SolutionCheckJobResult(status, checks.merge(), checks.findings(), checks.aiChecked());
    }
}

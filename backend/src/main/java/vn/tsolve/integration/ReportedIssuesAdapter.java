package vn.tsolve.integration;

import java.util.Set;
import org.springframework.stereotype.Component;
import vn.tsolve.tracker.service.IssueReporters;
import vn.tsolve.triage.service.ReportedIssues;

/**
 * Bridges triage's {@link ReportedIssues} port (T7: an Employee sees the issues they reported) to the Reporter email
 * the tracker stores (AC-011.12). Lives here because triage already depends on tracker.
 */
@Component
public class ReportedIssuesAdapter implements ReportedIssues {

    private final IssueReporters reporters;

    public ReportedIssuesAdapter(IssueReporters reporters) {
        this.reporters = reporters;
    }

    @Override
    public Set<String> issueKeysReportedBy(String email) {
        return reporters.issueKeysReportedBy(email);
    }
}

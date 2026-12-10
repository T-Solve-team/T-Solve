package vn.tsolve.triage.service;

import java.util.Set;

public interface ReportedIssues {

    /** The issue keys in the bound Workspace whose Jira reporter email matches the account email. */
    Set<String> issueKeysReportedBy(String email);
}

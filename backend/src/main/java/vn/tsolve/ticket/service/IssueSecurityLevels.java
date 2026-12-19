package vn.tsolve.ticket.service;

import java.util.Optional;

/**
 * Whether one Jira issue has a security level, read with the Workspace's service account: it decides the Solution scope
 * of a Solution Form ticket (D56). It calls Jira, so never call it inside a transaction.
 */
public interface IssueSecurityLevels {

    /** Empty when Jira cannot tell: no account, no answer in time, or an issue the account may not see. Never throws. */
    Optional<Boolean> hasSecurityLevel(String issueKey);
}

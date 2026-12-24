package vn.tsolve.ticket.service.impl;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.service.IssueSecurityLevels;

/**
 * Restricts the tickets stored before the Solution scope followed the issue's security level (D57, BUG-495). Run it in
 * a Workspace and outside a transaction: it calls Jira once per issue, and each correction commits on its own, so a run
 * that stops half-way can be repeated.
 */
// ponytail: one issue at a time (~200 ms each); read them in one JQL search if a Workspace has many thousands.
@Component
public class SolutionScopeCorrection {

    /** Counts of issues, and the keys of those Jira did not let T-Solve read, which keep their scope (AC-011.9). */
    public record Result(int corrected, int unchanged, List<String> unreadable) {}

    private final TicketRepository tickets;
    private final IssueSecurityLevels securityLevels;

    public SolutionScopeCorrection(TicketRepository tickets, IssueSecurityLevels securityLevels) {
        this.tickets = tickets;
        this.securityLevels = securityLevels;
    }

    public Result run() {
        int corrected = 0;
        int unchanged = 0;
        List<String> unreadable = new ArrayList<>();
        for (String issueKey : tickets.findUnrestrictedJiraIssueKeys()) {
            Optional<Boolean> hasLevel = securityLevels.hasSecurityLevel(issueKey);
            if (hasLevel.isEmpty()) {
                unreadable.add(issueKey);
            } else if (hasLevel.get()) {
                tickets.restrictToProject(issueKey);
                corrected++;
            } else {
                unchanged++;
            }
        }
        return new Result(corrected, unchanged, List.copyOf(unreadable));
    }
}

package vn.tsolve.ticket.service;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface SolutionUses {

    Map<String, SolutionUse> forIssues(Collection<String> issueKeys);

    /**
     * Title of a Published Ticket (matched by internal or public UUID) that the Account may open under AC-008.1
     * (AC-014.6), or empty otherwise.
     */
    Optional<String> publishedTitle(UUID accountId, UUID ticketId);
}

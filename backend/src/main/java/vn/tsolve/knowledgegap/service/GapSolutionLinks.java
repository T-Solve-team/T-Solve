package vn.tsolve.knowledgegap.service;

import java.util.Optional;
import java.util.UUID;

public interface GapSolutionLinks {
    /** Title of a Published Solution (Ticket UUID) the Account may open (ticket-repository AC-008.1). */
    Optional<String> solution(UUID accountId, UUID solutionId);
}

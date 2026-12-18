package vn.tsolve.ticket.service;

import java.util.UUID;

public interface SolutionUseRecorder {

    void recordResolverUse(String issueKey, UUID ticketId, UUID accountId);
}

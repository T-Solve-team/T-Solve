package vn.tsolve.ticket.service;

import java.util.UUID;
import vn.tsolve.ticket.dto.EvidenceFile;

public interface TicketEvidenceService {
    EvidenceFile download(UUID accountId, UUID ticketId, UUID evidenceId);
}

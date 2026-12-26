package vn.tsolve.ticket.service.impl;

import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.platform.service.FileStorage;
import vn.tsolve.ticket.dto.EvidenceFile;
import vn.tsolve.ticket.repository.TicketEvidenceRepository;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.service.TicketEvidenceService;
import vn.tsolve.ticket.service.TicketOpenAccess;

@Service
public class TicketEvidenceServiceImpl implements TicketEvidenceService {

    private final TicketRepository tickets;
    private final TicketOpenAccess openAccess;
    private final TicketEvidenceRepository evidence;
    private final EvidenceFiles files;

    public TicketEvidenceServiceImpl(
            TicketRepository tickets,
            TicketOpenAccess openAccess,
            TicketEvidenceRepository evidence,
            ObjectProvider<FileStorage> storage) {
        this.tickets = tickets;
        this.openAccess = openAccess;
        this.evidence = evidence;
        this.files = new EvidenceFiles(storage);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public EvidenceFile download(UUID accountId, UUID ticketId, UUID evidenceId) {
        var ticket = tickets.findForReviewDetail(ticketId).orElseThrow(() -> new NotFoundException("MSG04", Map.of()));
        if (!openAccess.mayOpen(accountId, ticket)) {
            throw new AccessDeniedException("Ticket access required");
        }
        var file = evidence.findByIdAndTicketId(evidenceId, ticket.getId())
                .orElseThrow(() -> new NotFoundException("MSG04", Map.of()));
        return files.read(file.getFileName(), file.getStorageKey());
    }
}

package vn.tsolve.ticket.service.impl;

import java.time.Clock;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.identity.exception.ScopeAccessDeniedException;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.entity.TicketStatus;
import vn.tsolve.ticket.exception.InvalidIssueKeyException;
import vn.tsolve.ticket.exception.SolutionNotUsableException;
import vn.tsolve.ticket.repository.SolutionUseRepository;
import vn.tsolve.ticket.repository.SolutionUseRepository.IssueUse;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.service.SolutionUse;
import vn.tsolve.ticket.service.SolutionUseRecorder;
import vn.tsolve.ticket.service.SolutionUses;
import vn.tsolve.ticket.service.TicketOpenAccess;

@Service
@Transactional(readOnly = true)
public class SolutionUseServiceImpl implements SolutionUseRecorder, SolutionUses {

    private static final Logger log = LoggerFactory.getLogger(SolutionUseServiceImpl.class);

    /** The length of `solution_use.issue_key` (changeset 078). */
    private static final int MAX_ISSUE_KEY_LENGTH = 50;

    private final TicketRepository tickets;
    private final SolutionUseRepository uses;
    private final TicketOpenAccess openAccess;
    private final Clock clock;

    public SolutionUseServiceImpl(
            TicketRepository tickets, SolutionUseRepository uses, TicketOpenAccess openAccess, Clock clock) {
        this.tickets = tickets;
        this.uses = uses;
        this.openAccess = openAccess;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void recordResolverUse(String issueKey, UUID ticketId, UUID accountId) {
        if (isInvalidIssueKey(issueKey)) {
            throw new InvalidIssueKeyException();
        }
        Ticket ticket =
                tickets.findForReviewDetail(ticketId).orElseThrow(() -> new NotFoundException("MSG04", Map.of()));
        // Check Ticket Detail access before status so an unauthorised caller learns nothing about the Ticket's status.
        if (!openAccess.mayOpen(accountId, ticket)) {
            throw new ScopeAccessDeniedException();
        }
        if (ticket.getStatus() != TicketStatus.PUBLISHED && ticket.getStatus() != TicketStatus.NEEDS_UPDATE) {
            throw new SolutionNotUsableException();
        }
        uses.upsertResolverUse(issueKey, ticket.getId(), accountId, clock.instant());
    }

    // After commit the tracker's closing transaction can still be bound, so this write runs in a new transaction.
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordAutomaticUse(String issueKey, UUID bestTicketId) {
        if (bestTicketId == null || isInvalidIssueKey(issueKey)) {
            return;
        }
        Optional<Ticket> ticket = tickets.findForReviewDetail(bestTicketId);
        if (ticket.isEmpty()) {
            log.info("Skipped automatic use for {}: ticket {} not found", issueKey, bestTicketId);
            return;
        }
        uses.insertAutomaticUse(issueKey, ticket.get().getId(), clock.instant());
    }

    @Override
    public Map<String, SolutionUse> forIssues(Collection<String> issueKeys) {
        if (issueKeys.isEmpty()) {
            return Map.of();
        }
        return uses.findResolverUses(issueKeys).stream()
                .collect(Collectors.toUnmodifiableMap(
                        IssueUse::getIssueKey,
                        row -> new SolutionUse(row.getTicketPublicId(), row.getAccountId(), row.getUsedAt())));
    }

    @Override
    public Optional<String> publishedTitle(UUID accountId, UUID ticketId) {
        return tickets.findForReviewDetail(ticketId)
                .filter(ticket -> ticket.getStatus() == TicketStatus.PUBLISHED)
                .filter(ticket -> openAccess.mayOpen(accountId, ticket))
                .map(Ticket::getTitle);
    }

    private static boolean isInvalidIssueKey(String issueKey) {
        return issueKey == null || issueKey.isBlank() || issueKey.length() > MAX_ISSUE_KEY_LENGTH;
    }
}

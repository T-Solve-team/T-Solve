package vn.tsolve.ticket.service.impl;

import java.time.Clock;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.identity.exception.ScopeAccessDeniedException;
import vn.tsolve.knowledgegap.service.GapSolutionLinks;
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
public class SolutionUseServiceImpl implements SolutionUseRecorder, SolutionUses, GapSolutionLinks {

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
        if (issueKey == null || issueKey.isBlank() || issueKey.length() > MAX_ISSUE_KEY_LENGTH) {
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
    public Optional<String> solution(UUID accountId, UUID solutionId) {
        return tickets.findForReviewDetail(solutionId)
                .filter(ticket -> ticket.getStatus() == TicketStatus.PUBLISHED)
                .filter(ticket -> openAccess.mayOpen(accountId, ticket))
                .map(Ticket::getTitle);
    }
}

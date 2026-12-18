package vn.tsolve.review.service.impl;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.review.config.NeedsUpdateDefaults;
import vn.tsolve.review.dto.ProjectThresholds;
import vn.tsolve.review.service.NeedsUpdateSignalService;
import vn.tsolve.review.service.NeedsUpdateThresholds;
import vn.tsolve.review.service.SuggestionWrongMarks;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.entity.TicketStatus;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.repository.TicketRepository.RatingCounts;
import vn.tsolve.ticket.service.TicketReportService;

@Service
public class NeedsUpdateSignalServiceImpl implements NeedsUpdateSignalService {

    private static final String SYSTEM_ACTOR = "T-Solve";

    private final TicketRepository tickets;
    private final TicketReportService ticketReports;
    private final NeedsUpdateThresholds projectThresholds;
    private final NeedsUpdateDefaults defaults;
    private final SuggestionWrongMarks wrongMarks;
    private final Clock clock;

    public NeedsUpdateSignalServiceImpl(
            TicketRepository tickets,
            TicketReportService ticketReports,
            NeedsUpdateThresholds projectThresholds,
            NeedsUpdateDefaults defaults,
            SuggestionWrongMarks wrongMarks,
            Clock clock) {
        this.tickets = tickets;
        this.ticketReports = ticketReports;
        this.projectThresholds = projectThresholds;
        this.defaults = defaults;
        this.wrongMarks = wrongMarks;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void check(UUID ticketId) {
        if (ticketId == null) {
            return;
        }
        List<Ticket> locked = tickets.lockForReview(List.of(ticketId));
        if (locked.isEmpty()) {
            return;
        }
        Ticket ticket = locked.getFirst();
        if (ticket.getStatus() != TicketStatus.PUBLISHED) {
            return;
        }

        UUID id = ticket.getId();
        Instant since = tickets.findLastStillRightAt(id).orElse(Instant.EPOCH);
        ProjectThresholds overrides = projectThresholds.of(ticket.getProjectId());
        if (overrides == null) {
            overrides = ProjectThresholds.EMPTY;
        }
        BigDecimal helpfulRateThreshold = overrides.helpfulRate().orElse(defaults.helpfulRate());
        int minRatings = overrides.minRatings().orElse(defaults.minRatings());
        int wrongMarkThreshold = overrides.wrongMarks().orElse(defaults.wrongMarks());
        int wrongDays = overrides.wrongDays().orElse(defaults.wrongDays());

        RatingCounts ratings = tickets.countRatingsAfter(id, since);
        long totalRatings = ratings == null ? 0L : ratings.getTotal();
        long helpfulRatings = ratings == null ? 0L : ratings.getHelpful();
        if (isLowHelpfulRate(helpfulRatings, totalRatings, minRatings, helpfulRateThreshold)) {
            String reason = "Low helpful rate: " + helpfulRatings + " of " + totalRatings;
            ticketReports.moveToNeedsUpdate(List.of(id), null, SYSTEM_ACTOR, reason);
            return;
        }

        Instant windowStart = clock.instant().minus(Duration.ofDays(wrongDays));
        Instant markSince = since.isAfter(windowStart) ? since : windowStart;
        Set<UUID> resolvers = wrongMarks.distinctResolvers(id, markSince);
        int wrongCount = resolvers == null ? 0 : resolvers.size();
        if (wrongCount >= wrongMarkThreshold) {
            String reason = "Marked wrong by " + wrongCount + " Resolvers in " + wrongDays + " days";
            ticketReports.moveToNeedsUpdate(List.of(id), null, SYSTEM_ACTOR, reason);
        }
    }

    private static boolean isLowHelpfulRate(long helpful, long total, int minRatings, BigDecimal threshold) {
        if (total < minRatings) {
            return false;
        }
        return BigDecimal.valueOf(helpful).compareTo(threshold.multiply(BigDecimal.valueOf(total))) < 0;
    }
}

package vn.tsolve.jiraapp.service.impl;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.jiraapp.dto.AiReply;
import vn.tsolve.jiraapp.dto.IssueAssistPart;
import vn.tsolve.jiraapp.dto.SourceSolution;
import vn.tsolve.ticket.service.SolutionFormTicketService;
import vn.tsolve.triage.dto.PanelDetail;
import vn.tsolve.triage.service.IssueAssistPanel;

/** Builds the Issue Assist part of the panel for a member (jira-app STORY-015). */
@Component
class IssueAssistPanelReader {

    private static final Logger log = LoggerFactory.getLogger(IssueAssistPanelReader.class);

    private final IssueAssistPanel issueAssist;
    private final SolutionFormTicketService tickets;
    private final WorkspaceSiteOrigin origins;

    IssueAssistPanelReader(
            IssueAssistPanel issueAssist, SolutionFormTicketService tickets, WorkspaceSiteOrigin origins) {
        this.issueAssist = issueAssist;
        this.tickets = tickets;
        this.origins = origins;
    }

    /** Null when AC-015.13 applies; a failed read never breaks the rest of the panel (AC-015.13). */
    IssueAssistPart read(TSolveUser user, String issueKey, String cloudId) {
        try {
            Optional<PanelDetail> found = issueAssist.detail(issueKey, user);
            if (found.isEmpty()) {
                return null;
            }
            PanelDetail detail = found.get();
            String origin = origins.of(cloudId).orElse(null);
            // Both are needed: the time for the line, the id for "View comment" (AC-015.2).
            AiReply reply = detail.commentedAt() == null || detail.commentId() == null
                    ? null
                    : new AiReply(
                            detail.commentedAt(),
                            detail.commentId(),
                            percent(detail.confidence()),
                            source(user, detail.bestTicketId(), origin));
            if (reply == null && !detail.askedFirst()) {
                return null;
            }
            String detailUrl = origin == null ? null : origin + issueAssist.detailPath(issueKey);
            // hasAskLog comes with the conversation links of Task 36 (AC-015.15).
            return new IssueAssistPart(false, detailUrl, reply, detail.askedFirst(), false);
        } catch (RuntimeException e) {
            log.warn(
                    "Issue Assist part unavailable for {}: {}",
                    issueKey,
                    e.getClass().getSimpleName());
            return IssueAssistPart.failed();
        }
    }

    private SourceSolution source(TSolveUser user, UUID ticketId, String origin) {
        if (ticketId == null) {
            return null;
        }
        return tickets.findOpenableSolution(user.id(), ticketId)
                .map(solution -> new SourceSolution(
                        solution.id(),
                        solution.title(),
                        origin == null ? null : origin + "/tickets/" + solution.id(),
                        solution.needsUpdate()))
                .orElse(null);
    }

    private static int percent(BigDecimal confidence) {
        return confidence == null
                ? 0
                : confidence.movePointRight(2).setScale(0, RoundingMode.HALF_UP).intValue();
    }
}

package vn.tsolve.jiraapp.service.impl;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import vn.tsolve.chatbot.answer.service.AskConversationLinks;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.identity.service.ProjectRoles;
import vn.tsolve.jiraapp.dto.AiReply;
import vn.tsolve.jiraapp.dto.IssueAssistPart;
import vn.tsolve.jiraapp.dto.JiraIssueContext.Member;
import vn.tsolve.jiraapp.dto.PossibleDuplicate;
import vn.tsolve.jiraapp.dto.SourceSolution;
import vn.tsolve.ticket.service.SolutionFormTicketService;
import vn.tsolve.triage.dto.IssueAssistDecision;
import vn.tsolve.triage.dto.PanelDetail;
import vn.tsolve.triage.service.IssueAssistPanel;

/** Builds the Issue Assist part of the panel for a member (jira-app STORY-015). */
@Component
class IssueAssistPanelReader {

    private static final Logger log = LoggerFactory.getLogger(IssueAssistPanelReader.class);

    private final IssueAssistPanel issueAssist;
    private final SolutionFormTicketService tickets;
    private final WorkspaceSiteOrigin origins;
    private final AskConversationLinks askLogs;
    private final ProjectRoles roles;

    IssueAssistPanelReader(
            IssueAssistPanel issueAssist,
            SolutionFormTicketService tickets,
            WorkspaceSiteOrigin origins,
            AskConversationLinks askLogs,
            ProjectRoles roles) {
        this.issueAssist = issueAssist;
        this.tickets = tickets;
        this.origins = origins;
        this.askLogs = askLogs;
        this.roles = roles;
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
            boolean hasAskLog = askLogs.hasLog(issueKey);
            // An issue linked to an Ask T-Solve conversation was asked first, whatever its classification (AC-015.15).
            boolean askedFirst = detail.askedFirst() || hasAskLog;
            PossibleDuplicate duplicate = detail.duplicateIssueKey() == null
                    ? null
                    : new PossibleDuplicate(detail.duplicateIssueKey(), detail.canDecideDuplicate());
            if (reply == null && !askedFirst && duplicate == null) {
                return null;
            }
            String detailUrl = origin == null ? null : origin + issueAssist.detailPath(issueKey);
            return new IssueAssistPart(false, detailUrl, reply, askedFirst, hasAskLog, duplicate);
        } catch (RuntimeException e) {
            log.warn(
                    "Issue Assist part unavailable for {}: {}",
                    issueKey,
                    e.getClass().getSimpleName());
            return IssueAssistPart.failed();
        }
    }

    /**
     * The issue's suggested Solution for a Resolver of the Project who may open it (AC-004.14), else null; a failed read
     * never keeps the Solution Form closed.
     */
    SourceSolution suggested(Member member, String issueKey, String cloudId) {
        try {
            if (!roles.isResolver(member.user().id(), member.projectId())) {
                return null;
            }
            return issueAssist
                    .detail(issueKey, member.user())
                    .map(detail -> source(
                            member.user(),
                            detail.bestTicketId(),
                            origins.of(cloudId).orElse(null)))
                    .orElse(null);
        } catch (RuntimeException e) {
            log.warn(
                    "Suggested Solution unavailable for {}: {}",
                    issueKey,
                    e.getClass().getSimpleName());
            return null;
        }
    }

    /** AC-015.22 to AC-015.24: triage checks the Resolver and the open duplicate, and answers each refusal. */
    void decideDuplicate(TSolveUser user, String issueKey, String decision) {
        issueAssist.decideDuplicate(issueKey, user, new IssueAssistDecision(decision));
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

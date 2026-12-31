package vn.tsolve.jiraapp.service.impl;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import vn.tsolve.ai.exception.AiRewriteUnavailableException;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.jiraapp.dto.IssueAssistPart;
import vn.tsolve.jiraapp.dto.IssuePanelResponse;
import vn.tsolve.jiraapp.dto.JiraIssueContext.Member;
import vn.tsolve.jiraapp.dto.SolutionFormRequest;
import vn.tsolve.jiraapp.dto.SolutionFormResponse;
import vn.tsolve.jiraapp.dto.SolutionFormResponse.Origin;
import vn.tsolve.jiraapp.dto.SolutionRewriteJob;
import vn.tsolve.jiraapp.dto.SolutionRewriteJobResult;
import vn.tsolve.jiraapp.dto.SubmitSolutionRequest;
import vn.tsolve.jiraapp.dto.SubmittedTicketResponse;
import vn.tsolve.jiraapp.dto.SuggestionAnswerResponse;
import vn.tsolve.jiraapp.dto.SuggestionQuestion;
import vn.tsolve.jiraapp.exception.SolutionRewriteJobNotFoundException;
import vn.tsolve.jiraapp.service.JiraAppSolutionService;
import vn.tsolve.jiraapp.service.JiraIssueAccess;
import vn.tsolve.jiraapp.service.SolutionFormAi;
import vn.tsolve.jiraapp.service.impl.RedisAskJobStore.Job;
import vn.tsolve.ticket.dto.SolutionFormSubmission;
import vn.tsolve.ticket.dto.SolutionSections;
import vn.tsolve.ticket.dto.SubmittedSolutionTicket;
import vn.tsolve.ticket.entity.SolutionScope;
import vn.tsolve.ticket.entity.TicketStatus;
import vn.tsolve.ticket.service.IssueSecurityLevels;
import vn.tsolve.ticket.service.SolutionDraftService;
import vn.tsolve.ticket.service.SolutionFormTicketService;
import vn.tsolve.tracker.dto.AnswerKind;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.service.IssueAnswerService;
import vn.tsolve.tracker.service.IssueOutcomes;

// Not @Transactional: the AI calls must run outside a transaction (backend AGENTS §4); each ticket and Draft call runs
// in its own service transaction, inside the Workspace JiraIssueAccess binds.
@Service
public class JiraAppSolutionServiceImpl implements JiraAppSolutionService {

    private static final Logger log = LoggerFactory.getLogger(JiraAppSolutionServiceImpl.class);
    private static final String REWRITE_PREFIX = "jira-app:rewrite:";

    private final JiraIssueAccess access;
    private final SolutionFormTicketService tickets;
    private final SolutionDraftService drafts;
    private final SolutionFormAi ai;
    private final RedisAskJobStore jobs;
    private final IssueAssistPanelReader issueAssist;
    private final IssueSecurityLevels securityLevels;
    private final IssueAnswerService answers;
    private final IssueOutcomes outcomes;

    public JiraAppSolutionServiceImpl(
            JiraIssueAccess access,
            SolutionFormTicketService tickets,
            SolutionDraftService drafts,
            SolutionFormAi ai,
            RedisAskJobStore jobs,
            IssueAssistPanelReader issueAssist,
            IssueSecurityLevels securityLevels,
            IssueAnswerService answers,
            IssueOutcomes outcomes) {
        this.access = access;
        this.tickets = tickets;
        this.drafts = drafts;
        this.ai = ai;
        this.jobs = jobs;
        this.issueAssist = issueAssist;
        this.securityLevels = securityLevels;
        this.answers = answers;
        this.outcomes = outcomes;
    }

    @Override
    public SolutionFormResponse openForm(JiraAppPrincipal caller, String issueKey, SolutionFormRequest request) {
        if (request.resubmit()) {
            return openResubmission(caller, issueKey);
        }
        return access.inIssue(caller, issueKey, context -> {
            if (!context.member() || tickets.findStatus(issueKey).isPresent()) {
                return SolutionFormResponse.closed();
            }
            if (request.automatic() && solvedByTSolve(issueKey)) {
                return SolutionFormResponse.closed();
            }
            Member member = context.requireMember();
            Optional<SolutionSections> draft = drafts.find(member.user().id(), member.projectId(), issueKey);
            SolutionSections sections =
                    draft.orElseGet(() -> IssueText.sections(request.summary(), request.description()));
            return new SolutionFormResponse(
                    true,
                    draft.isPresent() ? Origin.DRAFT : Origin.ISSUE,
                    sections,
                    null,
                    issueAssist.suggested(member, issueKey, caller.cloudId()));
        });
    }

    // AC-001.6: the Solution already exists, so a person who only closes the issue is not asked to write one.
    private boolean solvedByTSolve(String issueKey) {
        return outcomes.of(issueKey)
                .filter(view -> view.outcome() == IssueOutcome.SOLVED_AUTOMATICALLY)
                .isPresent();
    }

    // The writer's Draft first, else the ticket's current Solution; only while the ticket is resubmittable
    // (AC-012.2, AC-012.3).
    private SolutionFormResponse openResubmission(JiraAppPrincipal caller, String issueKey) {
        return access.inIssue(caller, issueKey, context -> {
            if (!context.member()) {
                return SolutionFormResponse.closed();
            }
            Member member = context.requireMember();
            Optional<SolutionSections> current =
                    tickets.findResubmittable(issueKey, member.user().id());
            if (current.isEmpty()) {
                return SolutionFormResponse.closed();
            }
            return drafts.find(member.user().id(), member.projectId(), issueKey)
                    .map(draft -> new SolutionFormResponse(true, Origin.DRAFT, draft, null))
                    .orElseGet(() -> new SolutionFormResponse(true, Origin.TICKET, current.get(), null));
        });
    }

    @Override
    public SubmittedTicketResponse submit(JiraAppPrincipal caller, String issueKey, SubmitSolutionRequest request) {
        return access.inIssue(caller, issueKey, context -> {
            Member member = context.requireMember();
            TSolveUser writer = member.user();
            SolutionFormSubmission submission = new SolutionFormSubmission(
                    member.projectId(),
                    issueKey,
                    request.summary(),
                    writer.id(),
                    writer.fullName(),
                    writer.email(),
                    request.sections(),
                    scopeOf(issueKey));
            SubmittedSolutionTicket ticket =
                    request.resubmit() ? tickets.resubmit(submission) : tickets.submit(submission);
            return new SubmittedTicketResponse(ticket.id(), ticket.ticketId(), ticket.status());
        });
    }

    // The server asks Jira itself, never the Jira App's request. When Jira cannot tell, the service account may not be
    // allowed to see the issue, so the ticket stays in its Project (AC-004.16, AC-004.17; ticket-repository D56).
    private SolutionScope scopeOf(String issueKey) {
        return securityLevels.hasSecurityLevel(issueKey).orElse(true)
                ? SolutionScope.PROJECT
                : SolutionScope.DEPARTMENT;
    }

    @Override
    public void saveDraft(JiraAppPrincipal caller, String issueKey, SolutionSections sections) {
        access.inIssue(caller, issueKey, context -> {
            Member member = context.requireMember();
            drafts.save(member.user().id(), member.projectId(), issueKey, sections);
            return null;
        });
    }

    @Override
    public SolutionRewriteJob startRewrite(JiraAppPrincipal caller, SolutionSections sections) {
        access.asUser(caller, user -> true);
        UUID id = UUID.randomUUID();
        Job<SolutionSections> job = Job.pending(caller, false);
        try {
            jobs.create(REWRITE_PREFIX, id, job);
            ai.startRewrite(sections, (rewritten, error) -> {
                if (error != null) logFailure(id, error);
                try {
                    jobs.update(REWRITE_PREFIX, id, error == null ? job.done(rewritten) : job.failed(error));
                } catch (RuntimeException e) {
                    logFailure(id, e);
                }
            });
        } catch (DataAccessException | RejectedExecutionException e) {
            logFailure(id, e);
            try {
                jobs.delete(REWRITE_PREFIX, id);
            } catch (RuntimeException cleanupError) {
                logFailure(id, cleanupError);
            }
            throw new AiRewriteUnavailableException();
        }
        return new SolutionRewriteJob(id);
    }

    @Override
    public SolutionRewriteJobResult rewriteResult(JiraAppPrincipal caller, UUID jobId) {
        Optional<Job<SolutionSections>> stored;
        try {
            stored = jobs.find(REWRITE_PREFIX, jobId, SolutionSections.class);
        } catch (DataAccessException e) {
            logFailure(jobId, e);
            throw new AiRewriteUnavailableException();
        }
        Job<SolutionSections> job =
                stored.filter(record -> record.ownedBy(caller)).orElseThrow(SolutionRewriteJobNotFoundException::new);
        return new SolutionRewriteJobResult(job.status(), job.payload());
    }

    private static void logFailure(UUID id, Throwable error) {
        JiraAppJobs.logFailure(log, "Jira App rewrite job", id, error);
    }

    @Override
    public IssuePanelResponse panel(JiraAppPrincipal caller, String issueKey) {
        return access.inIssue(caller, issueKey, context -> {
            SuggestionQuestion question =
                    answers.canAnswerFromPanel(issueKey, caller.accountId()) ? SuggestionQuestion.MSG81 : null;
            if (!context.linked()) {
                return IssuePanelResponse.notLinked(question);
            }
            UUID user = context.user().orElseThrow().id();
            Optional<TicketStatus> status = tickets.findStatus(issueKey);
            boolean hasDraft = context.member()
                    && status.isEmpty()
                    && drafts.find(user, context.projectId().orElseThrow(), issueKey)
                            .isPresent();
            boolean mayResubmit = context.member()
                    && status.filter(TicketStatus.CHANGES_REQUESTED::equals).isPresent()
                    && tickets.findResubmittable(issueKey, user).isPresent();
            SolutionScope scope = status.filter(TicketStatus.PUBLISHED::equals).isPresent()
                    ? tickets.findPublishedScope(issueKey).orElse(null)
                    : null;
            // Only a member of the issue's Project sees what the AI told the Reporter (AC-015.1, AC-015.13).
            IssueAssistPart part = context.member()
                    ? issueAssist.read(context.user().orElseThrow(), issueKey, caller.cloudId())
                    : null;
            return new IssuePanelResponse(
                    true,
                    status.orElse(null),
                    hasDraft,
                    context.member() && status.isEmpty(),
                    mayResubmit,
                    scope,
                    part,
                    question);
        });
    }

    @Override
    public SuggestionAnswerResponse answerSuggestion(JiraAppPrincipal caller, String issueKey, AnswerKind answer) {
        return access.inIssue(caller, issueKey, context -> {
            answers.answerFromPanel(issueKey, caller.accountId(), answer);
            return new SuggestionAnswerResponse(answer == AnswerKind.SOLVED ? "MSG82" : "MSG83");
        });
    }

    @Override
    public void decideDuplicate(JiraAppPrincipal caller, String issueKey, String decision) {
        access.inIssue(caller, issueKey, context -> {
            if (!context.member()) {
                throw new AccessDeniedException("Only a member may decide a Possible duplicate");
            }
            issueAssist.decideDuplicate(context.user().orElseThrow(), issueKey, decision);
            return null;
        });
    }
}

package vn.tsolve.jiraapp.service.impl;

import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import vn.tsolve.ai.dto.MergeSuggestion;
import vn.tsolve.ai.dto.ScanResult;
import vn.tsolve.ai.dto.SolutionContent;
import vn.tsolve.ai.exception.AiUnavailableException;
import vn.tsolve.ai.service.SensitiveDataScanner;
import vn.tsolve.ai.service.SolutionAiService;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.identity.service.ProjectRoles;
import vn.tsolve.jiraapp.dto.JiraIssueContext.Member;
import vn.tsolve.jiraapp.dto.MergeCandidate;
import vn.tsolve.jiraapp.dto.SensitiveText;
import vn.tsolve.jiraapp.dto.SolutionCheckJob;
import vn.tsolve.jiraapp.dto.SolutionCheckJobResult;
import vn.tsolve.jiraapp.dto.SolutionCheckRequest;
import vn.tsolve.jiraapp.dto.SolutionChecks;
import vn.tsolve.jiraapp.exception.JiraIssueAccessDeniedException;
import vn.tsolve.jiraapp.exception.SolutionCheckJobNotFoundException;
import vn.tsolve.jiraapp.service.JiraIssueAccess;
import vn.tsolve.jiraapp.service.SolutionCheckService;
import vn.tsolve.jiraapp.service.impl.RedisAskJobStore.Job;
import vn.tsolve.ticket.dto.SolutionSections;
import vn.tsolve.ticket.exception.TicketAlreadyExistsException;
import vn.tsolve.ticket.service.SolutionDraftService;
import vn.tsolve.ticket.service.SolutionFormTicketService;
import vn.tsolve.ticket.service.SolutionUseRecorder;

// Not @Transactional: the AI calls must run outside a transaction (backend AGENTS §4).
@Service
public class SolutionCheckServiceImpl implements SolutionCheckService {

    private static final Logger log = LoggerFactory.getLogger(SolutionCheckServiceImpl.class);
    private static final String PREFIX = "jira-app:check:";
    static final Duration MERGE_TIMEOUT = Duration.ofSeconds(15);
    // The scanner waits up to 60 s for the AI and still answers with the pattern findings after it.
    static final Duration SCAN_TIMEOUT = JiraAppJobs.jobTimeout(Duration.ofSeconds(70), "The scan timeout");

    private final JiraIssueAccess access;
    private final ProjectRoles roles;
    private final SolutionAiService ai;
    private final SensitiveDataScanner scanner;
    private final WorkspaceSiteOrigin origins;
    private final SolutionFormTicketService tickets;
    private final SolutionDraftService drafts;
    private final SolutionUseRecorder uses;
    private final RedisAskJobStore jobs;
    private final Executor checkExecutor;
    private final Executor completionExecutor;
    private final BiConsumer<CompletableFuture<?>, Duration> deadline;

    // Its own pool, as for questions and rewrites (BUG-183). One job takes two threads.
    @Autowired
    public SolutionCheckServiceImpl(
            JiraIssueAccess access,
            ProjectRoles roles,
            SolutionAiService ai,
            SensitiveDataScanner scanner,
            WorkspaceSiteOrigin origins,
            SolutionFormTicketService tickets,
            SolutionDraftService drafts,
            SolutionUseRecorder uses,
            RedisAskJobStore jobs,
            JiraAppJobCompletions completions,
            @Value("${JIRA_APP_CHECK_THREADS:8}") int checkThreads) {
        this(
                access,
                roles,
                ai,
                scanner,
                origins,
                tickets,
                drafts,
                uses,
                jobs,
                JiraAppJobs.pool(checkThreads, "JIRA_APP_CHECK_THREADS", "jira-app-check-"),
                completions.executor(),
                (future, limit) -> future.orTimeout(limit.toMillis(), TimeUnit.MILLISECONDS));
    }

    SolutionCheckServiceImpl(
            JiraIssueAccess access,
            ProjectRoles roles,
            SolutionAiService ai,
            SensitiveDataScanner scanner,
            WorkspaceSiteOrigin origins,
            SolutionFormTicketService tickets,
            SolutionDraftService drafts,
            SolutionUseRecorder uses,
            RedisAskJobStore jobs,
            Executor checkExecutor,
            Executor completionExecutor,
            BiConsumer<CompletableFuture<?>, Duration> deadline) {
        this.access = access;
        this.roles = roles;
        this.ai = ai;
        this.scanner = scanner;
        this.origins = origins;
        this.tickets = tickets;
        this.drafts = drafts;
        this.uses = uses;
        this.jobs = jobs;
        this.checkExecutor = checkExecutor;
        this.completionExecutor = completionExecutor;
        this.deadline = deadline;
    }

    @PreDestroy
    void stop() {
        if (checkExecutor instanceof ExecutorService pool) {
            pool.shutdownNow();
        }
    }

    @Override
    public SolutionCheckJob start(JiraAppPrincipal caller, String issueKey, SolutionCheckRequest request) {
        boolean resolver = access.inIssue(caller, issueKey, context -> isResolver(context.requireMember()));
        String origin = origins.of(caller.cloudId()).orElse(null);
        var sections = toAi(request.sections());
        UUID id = UUID.randomUUID();
        Job<SolutionChecks> job = Job.pending(caller, false);
        try {
            jobs.create(PREFIX, id, job);
            // The similarity search reads the Workspace's database as the viewer, so it runs in the issue's scope.
            CompletableFuture<Optional<MergeSuggestion>> merge = JiraAppJobs.supply(
                    () -> access.inIssue(
                            caller,
                            issueKey,
                            context -> ai.mergeCandidate(
                                    context.requireMember().user().id(),
                                    new SolutionContent(request.summary(), "", sections))),
                    checkExecutor);
            deadline.accept(merge, MERGE_TIMEOUT);
            CompletableFuture<ScanResult> scan = JiraAppJobs.supply(() -> scanner.scan(sections), checkExecutor);
            deadline.accept(scan, SCAN_TIMEOUT);
            // AC-004.13: a check that fails or is too slow found nothing, and the other one still counts.
            merge.exceptionally(error -> {
                        logFailure(id, error);
                        return Optional.empty();
                    })
                    .thenCombine(
                            scan.exceptionally(error -> {
                                logFailure(id, error);
                                return new ScanResult(List.of(), false);
                            }),
                            (close, found) -> checks(close, found, origin, resolver))
                    .whenCompleteAsync((checks, error) -> store(id, job, checks, error), completionExecutor);
        } catch (DataAccessException | RejectedExecutionException e) {
            logFailure(id, e);
            try {
                jobs.delete(PREFIX, id);
            } catch (RuntimeException cleanupError) {
                logFailure(id, cleanupError);
            }
            throw new AiUnavailableException();
        }
        return new SolutionCheckJob(id);
    }

    private void store(UUID id, Job<SolutionChecks> job, SolutionChecks checks, Throwable error) {
        if (error != null) {
            logFailure(id, error);
        }
        try {
            jobs.update(PREFIX, id, error == null ? job.done(checks) : job.failed(error));
        } catch (RuntimeException e) {
            logFailure(id, e);
        }
    }

    @Override
    public SolutionCheckJobResult result(JiraAppPrincipal caller, UUID jobId) {
        Optional<Job<SolutionChecks>> stored;
        try {
            stored = jobs.find(PREFIX, jobId, SolutionChecks.class);
        } catch (DataAccessException e) {
            logFailure(jobId, e);
            throw new AiUnavailableException();
        }
        Job<SolutionChecks> job =
                stored.filter(record -> record.ownedBy(caller)).orElseThrow(SolutionCheckJobNotFoundException::new);
        return SolutionCheckJobResult.of(job.status(), job.payload());
    }

    @Override
    public void useExisting(JiraAppPrincipal caller, String issueKey, UUID solutionId) {
        access.inIssue(caller, issueKey, context -> {
            Member member = context.requireMember();
            if (!isResolver(member)) {
                throw new JiraIssueAccessDeniedException();
            }
            if (tickets.findStatus(issueKey).isPresent()) {
                throw new TicketAlreadyExistsException(issueKey);
            }
            // The use first: a refusal changes nothing (AC-004.15), and a second try after a failed delete is harmless.
            uses.recordResolverUse(issueKey, solutionId, member.user().id());
            drafts.delete(member.user().id(), member.projectId(), issueKey);
            return null;
        });
    }

    // A Resolver member is a Resolver of this Project, never its Project Manager (identity ID18).
    private boolean isResolver(Member member) {
        return roles.isResolver(member.user().id(), member.projectId());
    }

    private static SolutionChecks checks(
            Optional<MergeSuggestion> close, ScanResult found, String origin, boolean resolver) {
        return new SolutionChecks(
                close.map(solution -> new MergeCandidate(
                                solution.solutionId(),
                                solution.title(),
                                origin == null ? null : origin + "/tickets/" + solution.solutionId(),
                                (int) Math.round(solution.similarity() * 100),
                                resolver))
                        .orElse(null),
                found.findings().stream()
                        .map(finding -> new SensitiveText(
                                finding.kind(), finding.label(), finding.section(), finding.maskedExcerpt()))
                        .toList(),
                found.aiChecked());
    }

    private static void logFailure(UUID id, Throwable error) {
        JiraAppJobs.logFailure(log, "Jira App check job", id, error);
    }

    private static vn.tsolve.ai.dto.SolutionSections toAi(SolutionSections sections) {
        return new vn.tsolve.ai.dto.SolutionSections(
                sections.symptoms(),
                sections.rootCause(),
                sections.resolutionSteps(),
                sections.workaround(),
                sections.scopeOfApplicability());
    }
}

package vn.tsolve.tracker.service.impl;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import vn.tsolve.common.workspace.WorkingHours;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.AutoClose;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TrackerIssueState;
import vn.tsolve.tracker.entity.CountdownPause;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.exception.JiraRejectedException;
import vn.tsolve.tracker.exception.JiraUnavailableException;
import vn.tsolve.tracker.repository.CountdownPauseRepository;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.repository.SuggestionResultRepository.PendingCountdown;
import vn.tsolve.tracker.repository.SuggestionResultRepository.RunningCountdown;
import vn.tsolve.tracker.service.CountdownService;
import vn.tsolve.tracker.service.JiraServiceAccount;

/**
 * Advances Issue Assist countdowns for the bound Workspace (STORY-018): pause and resume on Workspace suspension or
 * lost Jira connection, starting PENDING rows when AutoClose is enabled, and running due steps within the per-tick row
 * and time budgets.
 *
 * <p>The {@code suspended_at} marker on {@code tracker_countdown_pause} is maintained here via the
 * {@code WorkspaceSuspension.isSuspended()} backstop, and is also set and cleared by the platform suspension listener
 * once KAN-240 lands.
 *
 * <p>Not {@code @Transactional}: outbound Jira calls run outside database transactions (backend AGENTS §4); multi-row
 * pause/resume updates run in short transactions through {@link CountdownTransactions}.
 */
@Service
public class CountdownServiceImpl implements CountdownService {

    static final int MAX_DUE_ROWS_PER_TICK = 50;
    static final int PENDING_PAGE_SIZE = 200;
    static final Duration TICK_BUDGET = Duration.ofMinutes(10);
    static final Duration CLAIM_DURATION = Duration.ofMinutes(12);
    static final Duration RETRY_STEP = Duration.ofMinutes(15);
    static final int MAX_RETRY_STEPS = 16;
    static final int MAX_COMMENT_CHECKS_PER_TICK = 50;
    /** Shorter than two ticks of 15 minutes, so every second tick looks at the same Issue again. */
    static final Duration COMMENT_CHECK_INTERVAL = Duration.ofMinutes(25);

    private static final Logger log = LoggerFactory.getLogger(CountdownServiceImpl.class);
    private static final int HTTP_UNAUTHORIZED = 401;
    private static final AutoClose AUTO_CLOSE_DISABLED = new AutoClose(false, 0, 0);
    private static final String STATE_PENDING = "PENDING";
    private static final String STATE_REMINDER_DUE = "REMINDER_DUE";
    private static final String STATE_CLOSE_DUE = "CLOSE_DUE";

    private final SuggestionResultRepository suggestionResultRepository;
    private final CountdownPauseRepository pauseRepository;
    private final JiraServiceAccount serviceAccount;
    private final TicketTrackerClient jira;
    private final IssueAssistPorts ports;
    private final CountdownStopCheck stopCheck;
    private final CountdownReminderStep reminderStep;
    private final CountdownCloseStep closeStep;
    private final CountdownTransactions transactions;
    private final Clock clock;

    @Autowired
    public CountdownServiceImpl(
            SuggestionResultRepository suggestionResultRepository,
            CountdownPauseRepository pauseRepository,
            JiraServiceAccount serviceAccount,
            TicketTrackerClient jira,
            IssueAssistPorts ports,
            CountdownStopCheck stopCheck,
            CountdownReminderStep reminderStep,
            CountdownCloseStep closeStep,
            CountdownTransactions transactions) {
        this(
                suggestionResultRepository,
                pauseRepository,
                serviceAccount,
                jira,
                ports,
                stopCheck,
                reminderStep,
                closeStep,
                transactions,
                Clock.systemUTC());
    }

    CountdownServiceImpl(
            SuggestionResultRepository suggestionResultRepository,
            CountdownPauseRepository pauseRepository,
            JiraServiceAccount serviceAccount,
            TicketTrackerClient jira,
            IssueAssistPorts ports,
            CountdownStopCheck stopCheck,
            CountdownReminderStep reminderStep,
            CountdownCloseStep closeStep,
            CountdownTransactions transactions,
            Clock clock) {
        this.suggestionResultRepository = suggestionResultRepository;
        this.pauseRepository = pauseRepository;
        this.serviceAccount = serviceAccount;
        this.jira = jira;
        this.ports = ports;
        this.stopCheck = stopCheck;
        this.reminderStep = reminderStep;
        this.closeStep = closeStep;
        this.transactions = transactions;
        this.clock = clock;
    }

    @Override
    public void tick(Instant now) {
        if (now == null) {
            throw new IllegalArgumentException("Tick time is required");
        }
        Instant startedAt = clock.instant();

        Optional<WorkingHours> workingHoursOpt = ports.workingHours();
        if (workingHoursOpt.isEmpty()) {
            log.info("Working hours not available");
            return;
        }
        WorkingHours workingHours = workingHoursOpt.get();

        Optional<JiraAccount> accountOpt = checkPauseAndResolveAccount(workingHours, now);
        if (accountOpt.isEmpty()) {
            return;
        }
        JiraAccount account = accountOpt.get();

        Map<UUID, AutoClose> autoCloseCache = new HashMap<>();
        startPendingCountdowns(workingHours, autoCloseCache, now);
        processDueCountdowns(account, workingHours, autoCloseCache, startedAt, now);
        checkReporterComments(account, autoCloseCache, startedAt, now);
    }

    // AC-018.4: a Reporter who answers with a comment waits for a person, whether automatic closing is on or off.
    private void checkReporterComments(
            JiraAccount account, Map<UUID, AutoClose> autoCloseCache, Instant startedAt, Instant now) {
        if (pauseRepository
                .findBySingletonTrue()
                .filter(CountdownPause::isPaused)
                .isPresent()) {
            return; // Jira refused the credentials in this tick (AC-018.6).
        }
        List<SuggestionResult> rows =
                suggestionResultRepository.findCommentChecks(now, PageRequest.of(0, MAX_COMMENT_CHECKS_PER_TICK));
        for (SuggestionResult row : rows) {
            if (Duration.between(startedAt, clock.instant()).compareTo(TICK_BUDGET) >= 0) {
                log.info("Countdown tick reached time budget during comment checks");
                return;
            }
            String issueKey = row.getJiraIssueKey();
            try {
                AutoClose autoClose = autoCloseCache.computeIfAbsent(row.getProjectId(), ports::autoClose);
                if (autoClose == AUTO_CLOSE_DISABLED) {
                    continue; // The setting could not be read in this tick: "off" is not known to be true.
                }
                boolean closing = autoClose.enabled();
                Instant dueAt = row.getCountdownDueAt();
                boolean isDue = dueAt != null && !dueAt.isAfter(now);
                if (closing && isDue) {
                    continue; // Its own countdown step looks at the comments too.
                }
                if (suggestionResultRepository.claimCommentCheck(row.getId(), now, nextCommentCheck(dueAt, now)) == 0) {
                    continue;
                }
                TrackerIssueState state = jira.issueState(account, issueKey);
                if (closing) {
                    stopCheck.check(row, state, account, now);
                } else {
                    stopCheck.checkReporterComment(row, state, account, now);
                }
            } catch (JiraRejectedException e) {
                if (e.getStatus() == HTTP_UNAUTHORIZED) {
                    pauseForJira401(row.getId(), now);
                    log.warn("Countdown paused: Jira rejected {} with status 401", issueKey);
                    return;
                }
                log.warn("Comment check rejected for {} (status {})", issueKey, e.getStatus());
            } catch (RuntimeException e) {
                // The claim runs out by itself and a later tick looks again.
                log.warn(
                        "Comment check failed for {} ({})",
                        issueKey,
                        e.getClass().getSimpleName());
            }
        }
    }

    // Never holds a row past its own coming step. A step already due (closing is off) does not shorten the spacing.
    private static Instant nextCommentCheck(Instant dueAt, Instant now) {
        Instant next = now.plus(COMMENT_CHECK_INTERVAL);
        return dueAt != null && dueAt.isAfter(now) && dueAt.isBefore(next) ? dueAt : next;
    }

    private Optional<JiraAccount> checkPauseAndResolveAccount(WorkingHours workingHours, Instant now) {
        if (ports.isWorkspaceSuspended()) {
            recordSuspended(now);
            log.info("Countdown paused: workspace is suspended");
            return Optional.empty();
        }

        Optional<JiraAccount> accountOpt = serviceAccount.current();
        if (accountOpt.isEmpty()) {
            recordJiraLostAndClearSuspended(now);
            log.info("Countdown paused: Jira service account is not connected");
            return Optional.empty();
        }

        JiraAccount account = accountOpt.get();
        Optional<CountdownPause> existing = pauseRepository.findBySingletonTrue();
        if (existing.isEmpty() || !existing.get().isPaused()) {
            return Optional.of(account);
        }

        CountdownPause pause = existing.get();
        if (pause.isJiraLost() && !probeJiraConnection(account)) {
            if (pause.isSuspended()) {
                clearSuspendedWhileJiraLost();
            }
            return Optional.empty();
        }

        resumeAndShift(workingHours, now);
        return Optional.of(account);
    }

    private void recordSuspended(Instant now) {
        transactions.run(() -> {
            pauseRepository.insertSingletonIfMissing();
            Optional<CountdownPause> current = pauseRepository.findBySingletonTrueForUpdate();
            if (current.isEmpty()) {
                return;
            }
            CountdownPause pause = current.get();
            if (pause.markSuspended(now)) {
                pauseRepository.save(pause);
            }
        });
    }

    private void recordJiraLostAndClearSuspended(Instant now) {
        transactions.run(() -> {
            pauseRepository.insertSingletonIfMissing();
            Optional<CountdownPause> current = pauseRepository.findBySingletonTrueForUpdate();
            if (current.isEmpty()) {
                return;
            }
            CountdownPause pause = current.get();
            // Set jira_lost_at before clearing suspended_at so paused_since stays anchored at the first cause.
            boolean changed = pause.markJiraLost(now);
            if (pause.clearSuspended()) {
                changed = true;
            }
            if (changed) {
                pauseRepository.save(pause);
            }
        });
    }

    private void clearSuspendedWhileJiraLost() {
        transactions.run(() -> {
            pauseRepository.insertSingletonIfMissing();
            Optional<CountdownPause> current = pauseRepository.findBySingletonTrueForUpdate();
            if (current.isEmpty()) {
                return;
            }
            CountdownPause pause = current.get();
            if (pause.clearSuspended()) {
                pauseRepository.save(pause);
            }
        });
    }

    private boolean probeJiraConnection(JiraAccount account) {
        try {
            jira.selfAccountId(account);
            return true;
        } catch (JiraRejectedException e) {
            log.warn("Countdown remains paused: Jira check rejected (status {})", e.getStatus());
            return false;
        } catch (JiraUnavailableException e) {
            log.warn(
                    "Countdown remains paused: Jira check unavailable (status {})",
                    e.getStatus() == 0 ? "none" : e.getStatus());
            return false;
        }
    }

    private void resumeAndShift(WorkingHours workingHours, Instant now) {
        transactions.run(() -> {
            Optional<CountdownPause> current = pauseRepository.findBySingletonTrueForUpdate();
            if (current.isEmpty() || !current.get().isPaused()) {
                return;
            }
            CountdownPause pause = current.get();
            Instant pausedSince = pause.effectivePausedSince();
            pause.clearAll();
            pauseRepository.save(pause);

            // isPaused() above guarantees a cause, so effectivePausedSince() is never null.
            if (!now.isAfter(pausedSince)) {
                return;
            }
            Duration pauseWorkingTime = workingHours.between(pausedSince, now);
            if (pauseWorkingTime == null || !pauseWorkingTime.isPositive()) {
                return;
            }

            List<RunningCountdown> running = suggestionResultRepository.findRunningCountdowns();
            for (RunningCountdown row : running) {
                if (STATE_PENDING.equals(row.getCountdownState())) {
                    if (row.getCountdownFrom() != null) {
                        Instant shiftedFrom = workingHours.plus(row.getCountdownFrom(), pauseWorkingTime);
                        suggestionResultRepository.shiftPendingFrom(row.getId(), shiftedFrom);
                    }
                } else if (row.getCountdownDueAt() != null) {
                    Instant shiftedDue = workingHours.plus(row.getCountdownDueAt(), pauseWorkingTime);
                    suggestionResultRepository.shiftDueAt(row.getId(), shiftedDue);
                }
            }
            log.info(
                    "Resumed countdown after pause: shifted {} running rows by {} minutes",
                    running.size(),
                    pauseWorkingTime.toMinutes());
        });
    }

    private void startPendingCountdowns(WorkingHours workingHours, Map<UUID, AutoClose> autoCloseCache, Instant now) {
        PageRequest pageRequest = PageRequest.of(0, PENDING_PAGE_SIZE);
        List<PendingCountdown> page = suggestionResultRepository.findPendingCountdowns(pageRequest);
        while (!page.isEmpty()) {
            for (PendingCountdown row : page) {
                try {
                    if (row.getOutcome() != IssueOutcome.WAITING_FOR_REPORTER) {
                        suggestionResultRepository.stopRunningCountdown(row.getId());
                        continue;
                    }
                    AutoClose autoClose = autoCloseCache.computeIfAbsent(row.getProjectId(), ports::autoClose);
                    if (!autoClose.enabled()) {
                        continue;
                    }
                    Instant from = row.getCountdownFrom() != null ? row.getCountdownFrom() : now;
                    Instant dueAt = workingHours.plus(from, Duration.ofHours(autoClose.reminderHours()));
                    suggestionResultRepository.startCountdown(row.getId(), dueAt);
                } catch (RuntimeException e) {
                    log.warn(
                            "Failed to start pending countdown for {} ({})",
                            row.getJiraIssueKey(),
                            e.getClass().getSimpleName());
                }
            }
            if (page.size() < PENDING_PAGE_SIZE) {
                break;
            }
            UUID lastId = page.get(page.size() - 1).getId();
            page = suggestionResultRepository.findPendingCountdownsAfter(lastId, pageRequest);
        }
    }

    private void processDueCountdowns(
            JiraAccount account,
            WorkingHours workingHours,
            Map<UUID, AutoClose> autoCloseCache,
            Instant startedAt,
            Instant now) {
        PageRequest pageRequest = PageRequest.of(0, MAX_DUE_ROWS_PER_TICK);
        List<SuggestionResult> page = suggestionResultRepository.findDueCountdowns(now, pageRequest);
        Instant claimedUntil = now.plus(CLAIM_DURATION);
        int handled = 0;

        while (!page.isEmpty()) {
            for (SuggestionResult row : page) {
                if (handled >= MAX_DUE_ROWS_PER_TICK) {
                    return;
                }
                if (Duration.between(startedAt, clock.instant()).compareTo(TICK_BUDGET) >= 0) {
                    log.info("Countdown tick reached time budget after {} rows", handled);
                    return;
                }
                if (row.getOutcome() != IssueOutcome.WAITING_FOR_REPORTER) {
                    try {
                        suggestionResultRepository.stopRunningCountdown(row.getId());
                    } catch (RuntimeException e) {
                        log.warn(
                                "Failed to stop answered countdown for {} ({})",
                                row.getJiraIssueKey(),
                                e.getClass().getSimpleName());
                    }
                    continue;
                }

                String issueKey = row.getJiraIssueKey();
                AutoClose autoClose;
                try {
                    autoClose = autoCloseCache.computeIfAbsent(row.getProjectId(), ports::autoClose);
                } catch (RuntimeException e) {
                    autoCloseCache.put(row.getProjectId(), AUTO_CLOSE_DISABLED);
                    log.warn(
                            "Failed to read AutoClose setting for {} ({})",
                            issueKey,
                            e.getClass().getSimpleName());
                    continue;
                }
                if (!autoClose.enabled()) {
                    continue;
                }

                if (suggestionResultRepository.claimCountdown(row.getId(), row.getCountdownState(), now, claimedUntil)
                        == 0) {
                    continue;
                }
                handled++;

                try {
                    TrackerIssueState state = jira.issueState(account, issueKey);
                    boolean stopped;
                    try {
                        stopped = stopCheck.check(row, state, account, now);
                    } catch (JiraUnavailableException e) {
                        // Design (STORY-018): stop-check outage only releases the claim;
                        // attempts stay for reminder/close.
                        safeReleaseClaim(row.getId(), issueKey);
                        log.warn(
                                "Countdown stop check deferred for {} (state {}, status {})",
                                issueKey,
                                row.getCountdownState(),
                                e.getStatus() == 0 ? "none" : e.getStatus());
                        continue;
                    }
                    if (stopped) {
                        continue;
                    }
                    if (STATE_REMINDER_DUE.equals(row.getCountdownState())) {
                        reminderStep.run(row, state, account, autoClose, workingHours, now);
                    } else if (STATE_CLOSE_DUE.equals(row.getCountdownState())) {
                        closeStep.run(row, state, account, now);
                    }
                } catch (JiraRejectedException e) {
                    if (e.getStatus() == HTTP_UNAUTHORIZED) {
                        pauseForJira401(row.getId(), now);
                        log.warn("Countdown paused: Jira rejected {} with status 401", issueKey);
                        return;
                    }
                    safeRecordAttemptAndBackOff(row, now);
                    log.warn(
                            "Countdown step rejected for {} (state {}, status {})",
                            issueKey,
                            row.getCountdownState(),
                            e.getStatus());
                } catch (JiraUnavailableException e) {
                    safeRecordAttemptAndBackOff(row, now);
                    log.warn(
                            "Countdown step deferred for {} (state {}, status {})",
                            issueKey,
                            row.getCountdownState(),
                            e.getStatus() == 0 ? "none" : e.getStatus());
                } catch (RuntimeException e) {
                    safeRecordAttemptAndBackOff(row, now);
                    log.warn(
                            "Countdown step failed for {} ({})",
                            issueKey,
                            e.getClass().getSimpleName());
                }
            }
            if (page.size() < MAX_DUE_ROWS_PER_TICK || handled >= MAX_DUE_ROWS_PER_TICK) {
                break;
            }
            if (Duration.between(startedAt, clock.instant()).compareTo(TICK_BUDGET) >= 0) {
                log.info("Countdown tick reached time budget after {} rows", handled);
                break;
            }
            SuggestionResult last = page.get(page.size() - 1);
            page = suggestionResultRepository.findDueCountdownsAfter(
                    now, last.getCountdownDueAt(), last.getId(), pageRequest);
        }
    }

    private void pauseForJira401(UUID suggestionId, Instant now) {
        transactions.run(() -> {
            // Pause row is always locked before suggestion_result rows (same order as resumeAndShift).
            pauseRepository.insertSingletonIfMissing();
            Optional<CountdownPause> current = pauseRepository.findBySingletonTrueForUpdate();
            if (current.isPresent()) {
                CountdownPause pause = current.get();
                if (pause.markJiraLost(now)) {
                    pauseRepository.save(pause);
                }
            }
            suggestionResultRepository.releaseClaim(suggestionId);
        });
    }

    private void safeRecordAttemptAndBackOff(SuggestionResult row, Instant now) {
        int steps = Math.min(row.getCountdownAttempts() + 1, MAX_RETRY_STEPS);
        Instant retryAt = now.plus(RETRY_STEP.multipliedBy(steps));
        try {
            suggestionResultRepository.recordAttemptAndHoldUntil(row.getId(), retryAt);
        } catch (RuntimeException e) {
            log.warn(
                    "Failed to record countdown attempt for {} ({})",
                    row.getJiraIssueKey(),
                    e.getClass().getSimpleName());
        }
    }

    private void safeReleaseClaim(UUID suggestionId, String issueKey) {
        try {
            suggestionResultRepository.releaseClaim(suggestionId);
        } catch (RuntimeException e) {
            log.warn(
                    "Failed to release countdown claim for {} ({})",
                    issueKey,
                    e.getClass().getSimpleName());
        }
    }
}

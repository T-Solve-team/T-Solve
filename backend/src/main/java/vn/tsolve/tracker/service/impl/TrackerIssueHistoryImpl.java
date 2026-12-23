package vn.tsolve.tracker.service.impl;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TrackerIssueRecord;
import vn.tsolve.tracker.dto.TrackerIssueRecordPage;
import vn.tsolve.tracker.exception.JiraRejectedException;
import vn.tsolve.tracker.exception.JiraUnavailableException;
import vn.tsolve.tracker.exception.TrackerUnavailableException;
import vn.tsolve.tracker.service.JiraServiceAccount;
import vn.tsolve.tracker.service.TrackerIssueHistory;

@Service
public class TrackerIssueHistoryImpl implements TrackerIssueHistory {

    private static final Logger log = LoggerFactory.getLogger(TrackerIssueHistoryImpl.class);

    /** At most 50 pages of 100 issues, newest first: past that the oldest ones are left out (AC-022.2). */
    static final int MAX_PAGES = 50;

    private final JiraServiceAccount serviceAccount;
    private final TicketTrackerClient jira;

    public TrackerIssueHistoryImpl(JiraServiceAccount serviceAccount, TicketTrackerClient jira) {
        this.serviceAccount = serviceAccount;
        this.jira = jira;
    }

    @Override
    public List<TrackerIssueRecord> issues(String projectKey, Instant since) {
        Optional<JiraAccount> account = serviceAccount.current();
        if (account.isEmpty()) {
            log.warn("Jira issue history {}: no Jira account", projectKey);
            throw new TrackerUnavailableException();
        }
        // By key: an issue that moves between pages while they are read is returned once, in its latest state.
        Map<String, TrackerIssueRecord> issues = new LinkedHashMap<>();
        String pageToken = null;
        for (int page = 1; page <= MAX_PAGES; page++) {
            TrackerIssueRecordPage read = read(account.get(), projectKey, since, pageToken, page);
            for (TrackerIssueRecord issue : read.issues()) {
                if (isSince(issue, since)) {
                    issues.put(issue.key(), issue);
                }
            }
            pageToken = read.nextPageToken();
            if (pageToken == null) {
                return List.copyOf(issues.values());
            }
        }
        log.warn("Jira issue history {}: stopped after page {}, older issues left out", projectKey, MAX_PAGES);
        return List.copyOf(issues.values());
    }

    private TrackerIssueRecordPage read(
            JiraAccount account, String projectKey, Instant since, String pageToken, int page) {
        int status;
        try {
            return jira.issuesSince(account, projectKey, since, pageToken);
        } catch (JiraRejectedException e) {
            status = e.getStatus();
        } catch (JiraUnavailableException e) {
            status = e.getStatus();
        }
        // Status 0: no answer, a timeout or an unreadable body.
        log.warn("Jira issue history {}: page {} failed (status {})", projectKey, page, status);
        throw new TrackerUnavailableException();
    }

    // The search starts earlier than asked (see JiraClient.issuesSince), so the exact time is checked here.
    private static boolean isSince(TrackerIssueRecord issue, Instant since) {
        return isSince(issue.createdAt(), since)
                || isSince(issue.resolvedAt(), since)
                || isSince(issue.statusCategoryChangedAt(), since);
    }

    private static boolean isSince(Instant at, Instant since) {
        return at != null && !at.isBefore(since);
    }
}

package vn.tsolve.tracker.service.impl;

import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.service.JiraServiceAccount;

/**
 * Reads the issue reporter's email from Jira and stores it once in the suggestion result (AC-011.12), for triage's
 * "issues I reported" (T7). The email is optional: hidden by Jira, no reporter, or any failure stores nothing and the
 * job goes on. Only the issue key and the outcome are logged, never the email.
 */
@Component
class ReporterEmailReader {

    private static final Logger log = LoggerFactory.getLogger(ReporterEmailReader.class);

    private final JiraServiceAccount serviceAccount;
    private final TicketTrackerClient jira;
    private final SuggestionResultRepository repository;

    ReporterEmailReader(
            JiraServiceAccount serviceAccount, TicketTrackerClient jira, SuggestionResultRepository repository) {
        this.serviceAccount = serviceAccount;
        this.jira = jira;
        this.repository = repository;
    }

    /** Never throws: the suggestion job goes on whatever happens here. */
    void read(UUID suggestionId, String issueKey) {
        try {
            Optional<JiraAccount> account = serviceAccount.current();
            if (account.isEmpty()) {
                log.info("Reporter email not read for {}: no Jira service account", issueKey);
                return;
            }
            String reporter = jira.issueState(account.get(), issueKey).reporterAccountId();
            if (reporter == null) {
                log.info("Reporter email not stored for {}: no reporter", issueKey);
                return;
            }
            Optional<String> email =
                    jira.userEmail(account.get(), reporter).map(String::strip).filter(value -> !value.isEmpty());
            if (email.isEmpty()) {
                log.info("Reporter email not stored for {}: hidden", issueKey);
                return;
            }
            int changed = repository.storeReporterEmail(suggestionId, email.get());
            log.info("Reporter email {} for {}", changed == 1 ? "stored" : "already stored", issueKey);
        } catch (RuntimeException e) {
            log.info(
                    "Reporter email not stored for {}: {}",
                    issueKey,
                    e.getClass().getSimpleName());
        }
    }
}

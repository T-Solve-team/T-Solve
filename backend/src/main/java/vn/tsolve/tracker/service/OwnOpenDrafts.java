package vn.tsolve.tracker.service;

import java.util.Set;
import java.util.UUID;

/**
 * Reads the caller's open Draft issue keys for My Tickets (AC-024.15, AC-024.16). Implemented by {@code jiraapp}
 * because {@code ticket} already depends on {@code tracker}.
 */
public interface OwnOpenDrafts {

    Set<String> issueKeys(UUID userId);
}

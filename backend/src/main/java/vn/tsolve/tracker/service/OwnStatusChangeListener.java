package vn.tsolve.tracker.service;

import vn.tsolve.tracker.dto.OwnStatusChange;

/**
 * Told of a move into or out of Done made on My Tickets, because Jira sends the T-Solve Jira App no event for its own
 * changes (AC-024.12). Called outside any transaction, after Jira accepted the move; implemented by {@code jiraapp}.
 */
public interface OwnStatusChangeListener {

    void statusChanged(OwnStatusChange change);
}

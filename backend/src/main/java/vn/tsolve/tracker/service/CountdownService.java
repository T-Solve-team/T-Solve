package vn.tsolve.tracker.service;

import java.time.Instant;

/**
 * Advances the bound Workspace's Issue Assist countdowns (STORY-018): pause/resume on suspension or lost Jira
 * connection, starting PENDING rows when AutoClose is enabled, and running due reminder/close steps within a bounded
 * tick.
 */
public interface CountdownService {

    void tick(Instant now);
}

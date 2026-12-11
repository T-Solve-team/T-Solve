package vn.tsolve.knowledgegap.service;

import java.time.ZoneId;

public interface GapWorkspaceZone {
    /** Time zone of the bound Workspace for due-date and overdue day boundaries. */
    ZoneId zone();
}

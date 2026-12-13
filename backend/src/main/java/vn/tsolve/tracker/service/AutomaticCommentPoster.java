package vn.tsolve.tracker.service;

import java.util.UUID;

public interface AutomaticCommentPoster {

    /**
     * Posts the Automatic comment for a stored suggestion as in STORY-016 and records AC-016.6. A Jira failure is
     * thrown only as {@code JiraUnavailableException} or {@code JiraRejectedException}: callers map just those two to
     * a Jira answer, and anything else is a programming error.
     */
    void post(UUID suggestionId);
}

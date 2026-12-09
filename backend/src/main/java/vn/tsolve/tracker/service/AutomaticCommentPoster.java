package vn.tsolve.tracker.service;

import java.util.UUID;

public interface AutomaticCommentPoster {

    /** Posts the Automatic comment for a stored suggestion as in STORY-016 and records AC-016.6. */
    void post(UUID suggestionId);
}

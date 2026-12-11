package vn.tsolve.tracker.service.impl;

import java.time.Instant;
import org.springframework.stereotype.Component;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TrackerIssueState;
import vn.tsolve.tracker.entity.SuggestionResult;

/**
 * Evaluates TR5 stop conditions before each countdown step (AC-018.4, AC-018.5). No-op collaborator until Task 33
 * implements the stop checks and Reporter-comment hand-over.
 */
@Component
class CountdownStopCheck {

    boolean check(SuggestionResult row, TrackerIssueState state, JiraAccount account, Instant now) {
        return false;
    }
}

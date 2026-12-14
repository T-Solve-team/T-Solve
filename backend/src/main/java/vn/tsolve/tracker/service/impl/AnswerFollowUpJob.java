package vn.tsolve.tracker.service.impl;

import java.util.UUID;
import org.springframework.stereotype.Component;
import vn.tsolve.tracker.service.IssueAnswerService;
import vn.tsolve.worker.service.TenantJobHandler;

/**
 * Finishes a recorded answer whose close or hand-over met Jira unavailable (edge row 112): runs in the answer's
 * Workspace with the suggestion result's id; a failure propagates so JobRunr retries it, and a rerun is safe because
 * {@link IssueAnswerService#finish} does nothing for an Issue already finished.
 */
@Component
public class AnswerFollowUpJob implements TenantJobHandler {

    static final String TYPE = "tracker.answer-follow-up";

    private final IssueAnswerService answers;

    public AnswerFollowUpJob(IssueAnswerService answers) {
        this.answers = answers;
    }

    @Override
    public String handlerType() {
        return TYPE;
    }

    @Override
    public void execute(UUID recordId) {
        answers.finish(recordId);
    }
}

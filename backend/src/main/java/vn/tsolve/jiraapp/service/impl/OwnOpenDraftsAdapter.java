package vn.tsolve.jiraapp.service.impl;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import vn.tsolve.ticket.dto.OpenDraft;
import vn.tsolve.ticket.service.SolutionDraftService;
import vn.tsolve.tracker.service.OwnOpenDrafts;

@Component
class OwnOpenDraftsAdapter implements OwnOpenDrafts {

    private final SolutionDraftService drafts;

    OwnOpenDraftsAdapter(SolutionDraftService drafts) {
        this.drafts = drafts;
    }

    @Override
    public Set<String> issueKeys(UUID userId) {
        return drafts.findOpenDrafts(userId).stream().map(OpenDraft::issueKey).collect(Collectors.toSet());
    }
}

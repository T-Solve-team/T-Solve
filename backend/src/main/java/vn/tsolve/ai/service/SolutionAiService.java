package vn.tsolve.ai.service;

import java.util.Optional;
import java.util.UUID;
import vn.tsolve.ai.dto.IssueContent;
import vn.tsolve.ai.dto.MergeSuggestion;
import vn.tsolve.ai.dto.ResolveOutcome;
import vn.tsolve.ai.dto.SolutionContent;
import vn.tsolve.ai.dto.SolutionDraft;
import vn.tsolve.ai.dto.SolutionSections;

public interface SolutionAiService {
    SolutionDraft draft(IssueContent issue);

    Optional<SolutionDraft> draftOnResolve(IssueContent issue, ResolveOutcome outcome);

    Optional<MergeSuggestion> mergeCandidate(UUID viewerUserId, SolutionContent content);

    SolutionSections rewrite(SolutionSections solution);
}

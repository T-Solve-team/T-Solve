package vn.tsolve.ai.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import vn.tsolve.ai.dto.BatchDraft;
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

    List<BatchDraft> draftBatch(List<IssueContent> issues, BatchProgress progress);

    SolutionSections rewrite(SolutionSections solution);
}

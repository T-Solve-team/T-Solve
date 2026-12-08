package vn.tsolve.ai.service;

import java.util.Optional;
import vn.tsolve.ai.dto.IssueContent;
import vn.tsolve.ai.dto.ResolveOutcome;
import vn.tsolve.ai.dto.SolutionDraft;
import vn.tsolve.ai.dto.SolutionSections;

public interface SolutionAiService {
    SolutionDraft draft(IssueContent issue);

    Optional<SolutionDraft> draftOnResolve(IssueContent issue, ResolveOutcome outcome);

    SolutionSections rewrite(SolutionSections solution);
}

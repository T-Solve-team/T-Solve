package vn.tsolve.jiraapp.dto;

import java.util.List;

/** The answer of both checks on Finish: a failed one found nothing (jira-app AC-004.13). */
public record SolutionChecks(MergeCandidate merge, List<SensitiveText> findings, boolean aiChecked) {}

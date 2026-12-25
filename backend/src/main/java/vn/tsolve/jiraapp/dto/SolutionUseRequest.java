package vn.tsolve.jiraapp.dto;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** The existing Solution that solved the issue (jira-app AC-004.14). */
public record SolutionUseRequest(@NotNull UUID solutionId) {}

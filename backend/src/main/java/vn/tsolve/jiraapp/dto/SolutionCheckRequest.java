package vn.tsolve.jiraapp.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import vn.tsolve.ticket.dto.SolutionSections;

/** What Finish is about to submit, checked first (jira-app AC-004.19). */
public record SolutionCheckRequest(
        @NotNull @Size(max = 255) String summary,
        @NotNull @Valid SolutionSections sections) {}

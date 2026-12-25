package vn.tsolve.jiraapp.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** A Resolver's decision on the Possible duplicate in the panel (AC-015.22, AC-015.23). */
public record DuplicateDecisionRequest(
        @NotNull(message = "MSG01") @Pattern(regexp = "CONFIRM|DISMISS", message = "MSG06")
        String decision) {}

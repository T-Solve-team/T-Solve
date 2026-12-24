package vn.tsolve.jiraapp.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Accept only the two wire names, never a numeric enum ordinal. */
public record SuggestionAnswerRequest(
        @NotNull(message = "MSG01") @Pattern(regexp = "SOLVED|NOT_SOLVED", message = "MSG06")
        String answer) {}

package vn.tsolve.jiraapp.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/** The issue ids Jira's Create dialog returns (jira-app AC-010.20); at most 20, digits only. */
public record ConversationIssuesRequest(
        @NotEmpty(message = "MSG06") @Size(max = 20, message = "MSG06")
        List<@Pattern(regexp = "^[0-9]{1,18}$", message = "MSG06") String> issueIds) {}

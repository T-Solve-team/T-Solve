package vn.tsolve.tracker.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The Jira transition the assignee selected (AC-024.6). */
public record ChangeMyTicketStatusRequest(
        @NotBlank @Size(max = 50) String transitionId) {}

package vn.tsolve.jiraapp.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import vn.tsolve.ticket.entity.SolutionScope;
import vn.tsolve.ticket.entity.TicketStatus;

/**
 * What 3.3 Issue Panel shows for the issue and the viewer (jira-app STORY-001, STORY-008, STORY-015). {@code linked}
 * false = the unmatched text and any Reporter question (tracker AC-010.5); {@code ticketStatus} null = no ticket; {@code mayResubmit}
 * shows "Edit and resubmit" (STORY-012); {@code solutionScope} only while Published (AC-008.10); {@code issueAssist}
 * null when AC-015.13 applies.
 */
public record IssuePanelResponse(
        boolean linked,
        TicketStatus ticketStatus,
        boolean hasDraft,
        boolean mayOpenForm,
        boolean mayResubmit,
        SolutionScope solutionScope,
        IssueAssistPart issueAssist,
        @JsonInclude(JsonInclude.Include.NON_NULL) SuggestionQuestion suggestionQuestion) {

    public IssuePanelResponse(
            boolean linked, TicketStatus ticketStatus, boolean hasDraft, boolean mayOpenForm, boolean mayResubmit) {
        this(linked, ticketStatus, hasDraft, mayOpenForm, mayResubmit, null, null, null);
    }

    /** A panel without "Edit and resubmit" (AC-012.1). */
    public IssuePanelResponse(boolean linked, TicketStatus ticketStatus, boolean hasDraft, boolean mayOpenForm) {
        this(linked, ticketStatus, hasDraft, mayOpenForm, false);
    }

    public static IssuePanelResponse notLinked() {
        return notLinked(null);
    }

    public static IssuePanelResponse notLinked(SuggestionQuestion question) {
        return new IssuePanelResponse(false, null, false, false, false, null, null, question);
    }
}

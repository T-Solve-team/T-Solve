package vn.tsolve.jiraapp.dto;

import vn.tsolve.ticket.entity.SolutionScope;
import vn.tsolve.ticket.entity.TicketStatus;

/**
 * What 3.3 Issue Panel shows for the issue and the viewer (jira-app STORY-001, STORY-008, STORY-015). {@code linked}
 * false = the unmatched text only (AC-008.1); {@code ticketStatus} null = the issue has no ticket; {@code mayResubmit}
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
        IssueAssistPart issueAssist) {

    public IssuePanelResponse(
            boolean linked, TicketStatus ticketStatus, boolean hasDraft, boolean mayOpenForm, boolean mayResubmit) {
        this(linked, ticketStatus, hasDraft, mayOpenForm, mayResubmit, null, null);
    }

    /** A panel without "Edit and resubmit" (AC-012.1). */
    public IssuePanelResponse(boolean linked, TicketStatus ticketStatus, boolean hasDraft, boolean mayOpenForm) {
        this(linked, ticketStatus, hasDraft, mayOpenForm, false);
    }

    public static IssuePanelResponse notLinked() {
        return new IssuePanelResponse(false, null, false, false, false);
    }
}

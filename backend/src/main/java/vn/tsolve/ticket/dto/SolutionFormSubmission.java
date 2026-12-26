package vn.tsolve.ticket.dto;

import java.util.UUID;
import vn.tsolve.ticket.entity.SolutionScope;

/**
 * A Solution Form submission (jira-app STORY-004, STORY-006), after the caller checked that the writer is a member of
 * the Project: the issue key becomes the Ticket ID, the issue summary the title. The caller decides the Solution scope
 * from the issue's security level (AC-011.3, D56); COMPANY is only ever set by a reviewer (D52).
 */
public record SolutionFormSubmission(
        UUID projectId,
        String issueKey,
        String title,
        UUID writerId,
        String writerName,
        String writerEmail,
        SolutionSections sections,
        SolutionScope solutionScope) {

    public SolutionFormSubmission {
        if (solutionScope != SolutionScope.PROJECT && solutionScope != SolutionScope.DEPARTMENT) {
            throw new IllegalArgumentException("A submission carries the scope PROJECT or DEPARTMENT");
        }
    }
}

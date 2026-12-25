package vn.tsolve.jiraapp.dto;

import vn.tsolve.ticket.dto.MessageRef;
import vn.tsolve.ticket.dto.SolutionSections;

/**
 * Whether the Solution Form may open and, if so, what it opens with: the user's Draft or the issue text
 * (jira-app AC-001.2, AC-002.1, AC-005.2). Origin and sections are null when it may not. {@code suggested} is the issue's
 * suggested Solution, which a Resolver of the Project may record instead of writing one (AC-004.14), or null.
 */
public record SolutionFormResponse(
        boolean mayOpen, Origin origin, SolutionSections sections, MessageRef message, SourceSolution suggested) {

    public SolutionFormResponse(boolean mayOpen, Origin origin, SolutionSections sections, MessageRef message) {
        this(mayOpen, origin, sections, message, null);
    }

    public enum Origin {
        DRAFT,
        ISSUE,
        /** The current Solution of the ticket being resubmitted (AC-012.2). */
        TICKET
    }

    public static SolutionFormResponse closed() {
        return new SolutionFormResponse(false, null, null, null);
    }
}

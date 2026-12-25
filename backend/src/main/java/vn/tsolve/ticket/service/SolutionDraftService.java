package vn.tsolve.ticket.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import vn.tsolve.ticket.dto.IssueStatusChange;
import vn.tsolve.ticket.dto.OpenDraft;
import vn.tsolve.ticket.dto.SolutionSections;

/** The Solution Form Draft of one user for one Jira issue (jira-app STORY-005). */
public interface SolutionDraftService {

    /** Stores the sections, unvalidated, as the creator's only Draft for the issue (AC-005.1). */
    void save(UUID creatorId, UUID projectId, String issueKey, SolutionSections sections);

    /** The creator's own Draft for the issue; another user's Draft is never returned (AC-005.3). */
    Optional<SolutionSections> find(UUID creatorId, UUID projectId, String issueKey);

    /** Deletes the creator's Draft for the issue, if there is one (jira-app AC-004.14). */
    void delete(UUID creatorId, UUID projectId, String issueKey);

    /** Whether the issue was last recorded in the Done status category; empty when never recorded (AC-005.9). */
    Optional<Boolean> findIssueDone(UUID projectId, String issueKey);

    /**
     * Records the issue's Done state and, when the change names a Draft owner, creates that owner's Draft unless they
     * already have one — both in one transaction (jira-app AC-005.7 to AC-005.10).
     *
     * @return true when the Draft was created
     */
    boolean recordIssueStatus(IssueStatusChange change);

    /**
     * Replaces the creator's Draft with these sections only if nobody has saved it since it was created (jira-app
     * AC-005.11, AC-005.12).
     *
     * @return true when replaced
     */
    boolean replaceUnsavedDraft(UUID creatorId, UUID projectId, String issueKey, SolutionSections sections);

    /**
     * Every Draft of the bound Workspace whose issue has no ticket of any source and is recorded in Done (AC-005.9),
     * newest saved first; whether the creator
     * is still active is the caller's check (jira-app AC-011.2).
     */
    List<OpenDraft> findOpenDrafts();

    /** One creator's open Drafts, newest saved first (jira-app AC-011.3). */
    List<OpenDraft> findOpenDrafts(UUID creatorId);
}

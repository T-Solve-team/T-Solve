package vn.tsolve.tracker.client;

import java.util.List;
import java.util.Optional;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TrackerComment;
import vn.tsolve.tracker.dto.TrackerCreateField;
import vn.tsolve.tracker.dto.TrackerIssueState;
import vn.tsolve.tracker.dto.TrackerProjectPage;
import vn.tsolve.tracker.dto.TrackerRole;
import vn.tsolve.tracker.dto.TrackerRoleActors;
import vn.tsolve.tracker.dto.TrackerStatus;

/**
 * Calls to the ticket tracker as the Workspace's service account. Failures are {@code JiraUnavailableException} (retry
 * may help) or {@code JiraRejectedException} (it will not); neither carries the tracker's body.
 */
public interface TicketTrackerClient {

    /** Adds a comment made of these paragraphs to the issue and returns the new comment's id. */
    String addComment(JiraAccount account, String issueKey, List<String> paragraphs);

    /**
     * The id of the newest comment on the issue written by this account whose text starts with {@code textPrefix},
     * or empty.
     */
    Optional<String> findComment(JiraAccount account, String issueKey, String textPrefix);

    /**
     * The issue's newest 100 comments as plain text, oldest first, without the ones this account wrote (STORY-014).
     */
    List<TrackerComment> comments(JiraAccount account, String issueKey);

    /** Returns the canonical project key, or empty when Jira answers 404. */
    Optional<String> findProject(JiraAccount account, String projectKey);

    /**
     * One page of the projects this account can see, ordered by key, from {@code startAt} with at most 50 projects
     * (STORY-015).
     */
    TrackerProjectPage searchProjects(JiraAccount account, int startAt);

    /** Returns statuses across the project's issue types in encounter order, including duplicates. */
    List<TrackerStatus> projectStatuses(JiraAccount account, String projectKey);

    /** True when the account has every one of these project permissions in the project. */
    boolean hasProjectPermissions(JiraAccount account, String projectKey, List<String> permissions);

    /** The project's roles in the tracker's order (project-integration STORY-011). */
    List<TrackerRole> projectRoles(JiraAccount account, String projectKey);

    /** The user and group actors of one project role (project-integration STORY-011). */
    TrackerRoleActors roleActors(JiraAccount account, String projectKey, long roleId);

    /**
     * The create-screen fields of the project's first non-sub-task issue type with this name (ignoring case), or
     * empty when the project has no such type.
     */
    Optional<List<TrackerCreateField>> createFields(JiraAccount account, String projectKey, String issueTypeName);

    /**
     * Reads the issue's current status category, priority, assignee, reporter and project (STORY-021, STORY-018).
     */
    TrackerIssueState issueState(JiraAccount account, String issueKey);

    /** Sets the issue's assignee to this Jira account id (STORY-021). */
    void assign(JiraAccount account, String issueKey, String jiraAccountId);

    /** The Jira account id of the Workspace's service account itself (STORY-021, STORY-018). */
    String selfAccountId(JiraAccount account);

    /**
     * Returns the canonical name of the Jira issue link type matching {@code name} ignoring case, or empty when the
     * site has no such type (STORY-020).
     */
    Optional<String> issueLinkType(JiraAccount account, String name);

    /**
     * Links {@code issueKey} to {@code otherKey} with the given Jira issue link type name so {@code issueKey} shows
     * the outward relation (for Duplicate: "{@code issueKey} duplicates {@code otherKey}") (STORY-020).
     */
    void linkIssues(JiraAccount account, String typeName, String issueKey, String otherKey);
}

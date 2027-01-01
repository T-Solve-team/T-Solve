package vn.tsolve.tracker.client;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import vn.tsolve.tracker.dto.CommentRun;
import vn.tsolve.tracker.dto.DoneTransition;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TrackerAssignedIssues;
import vn.tsolve.tracker.dto.TrackerAssigneeChange;
import vn.tsolve.tracker.dto.TrackerComment;
import vn.tsolve.tracker.dto.TrackerCommentMeta;
import vn.tsolve.tracker.dto.TrackerCreateField;
import vn.tsolve.tracker.dto.TrackerIssueRecordPage;
import vn.tsolve.tracker.dto.TrackerIssueState;
import vn.tsolve.tracker.dto.TrackerIssueStatus;
import vn.tsolve.tracker.dto.TrackerIssueType;
import vn.tsolve.tracker.dto.TrackerProjectPage;
import vn.tsolve.tracker.dto.TrackerRole;
import vn.tsolve.tracker.dto.TrackerRoleActors;
import vn.tsolve.tracker.dto.TrackerStatus;
import vn.tsolve.tracker.dto.TrackerTransition;
import vn.tsolve.tracker.dto.TrackerUrgencyFields;

/**
 * Calls to the ticket tracker as the Workspace's service account. Failures are {@code JiraUnavailableException} (retry
 * may help) or {@code JiraRejectedException} (it will not); neither carries the tracker's body.
 */
public interface TicketTrackerClient {

    /** Adds a comment made of these paragraphs to the issue and returns the new comment's id. */
    String addComment(JiraAccount account, String issueKey, List<String> paragraphs);

    /**
     * Adds a comment made of these paragraphs to the issue, marking it customer-visible ({@code sd.public.comment})
     * when {@code customerVisible} is true (TR9), and returns the new comment's id.
     */
    String addComment(JiraAccount account, String issueKey, List<String> paragraphs, boolean customerVisible);

    /**
     * Adds a comment whose paragraphs are made of text and link runs (ADF {@code link} marks), customer-visible on a
     * Jira Service Management project when asked (AC-016.1, AC-016.4). Returns the new comment's id.
     */
    String addLinkedComment(
            JiraAccount account, String issueKey, List<List<CommentRun>> paragraphs, boolean customerVisible);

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

    /** The project's issue types in Jira's order (AC-013.14). */
    List<TrackerIssueType> projectIssueTypes(JiraAccount account, String projectKey);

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

    /** Whether Jira links the two issues, in either direction, with this link type name ignoring case (STORY-020). */
    boolean hasIssueLink(JiraAccount account, String typeName, String issueKey, String otherKey);

    /**
     * Author and creation time of comments created after {@code since}, reading newest-first pages until older than
     * {@code since} and at most 10 pages; comment bodies are never mapped (STORY-018, AC-021.7).
     */
    List<TrackerCommentMeta> commentAuthorsSince(JiraAccount account, String issueKey, Instant since);

    /**
     * Author and creation time of {@code assignee} changelog entries created after {@code since}, reading at most 10
     * pages (STORY-018, OD5).
     */
    List<TrackerAssigneeChange> assigneeChangesSince(JiraAccount account, String issueKey, Instant since);

    /**
     * The email of a Jira user ({@code GET /rest/api/3/user}, {@code emailAddress}), or empty when Jira hides it,
     * does not know the user (404) or refuses the read (403) (AC-011.12). Throws {@code JiraUnavailableException}
     * when Jira does not answer.
     */
    Optional<String> userEmail(JiraAccount account, String accountId);

    /** Reads the JSON value of a Jira issue property, or empty when Jira answers 404 (STORY-018, TR2). */
    Optional<JsonNode> issueProperty(JiraAccount account, String issueKey, String propertyKey);

    /** Writes the JSON value of a Jira issue property (STORY-018, TR2). */
    void setIssueProperty(JiraAccount account, String issueKey, String propertyKey, JsonNode value);

    /** The one step to Done T-Solve may make by itself now, or why there is none (TR12, AC-017.7). */
    DoneTransition doneTransition(JiraAccount account, String issueKey);

    /** Transitions the issue in Jira using the given transition id (STORY-018, AC-018.2). */
    void transition(JiraAccount account, String issueKey, String transitionId);

    /**
     * Jira assignee accountId of each given issue, read in one bulk fetch of at most 20 valid keys; unassigned,
     * missing or inaccessible issues and invalid keys are left out. No call is made without valid keys
     * (STORY-023, AC-023.2).
     */
    Map<String, String> assignees(JiraAccount account, Collection<String> issueKeys);

    /** Id of the Jira Service Management SLA field "Time to resolution"; empty when the site has none (AC-023.17). */
    Optional<String> resolutionSlaField(JiraAccount account);

    /** What decides the urgency of one issue; {@code slaFieldId} is null to read no SLA (AC-023.10). */
    TrackerUrgencyFields urgencyFields(JiraAccount account, String issueKey, String slaFieldId);

    /**
     * The open issues (status category not Done) of a Jira project assigned to the given accountIds, read in one paged
     * search of at most five pages; no call is made without a valid project key or accountId (AC-023.2).
     */
    List<TrackerUrgencyFields> openIssues(
            JiraAccount account, String projectKey, Collection<String> accountIds, String slaFieldId);

    /**
     * One page (100 issues) of the project's issues created, resolved or moved to another status category since
     * {@code since}, newest first; {@code pageToken} is null for the first page (AC-022.1). Jira reads a JQL time in the
     * user's own time zone, so the page may also hold issues of up to 28 hours before {@code since}.
     */
    TrackerIssueRecordPage issuesSince(JiraAccount account, String projectKey, Instant since, String pageToken);

    /**
     * The issues of these Jira projects assigned to {@code accountId}, last updated first, in one search of at most 100
     * (AC-024.1, AC-024.2). No call is made without a valid project key and accountId.
     */
    TrackerAssignedIssues assignedIssues(
            JiraAccount account,
            String accountId,
            Collection<String> projectKeys,
            boolean includeDone,
            Collection<String> statusIds,
            String pageToken);

    /** The status, assignee and summary of an issue (AC-024.6). */
    TrackerIssueStatus issueStatus(JiraAccount account, String issueKey);

    /** Every transition Jira offers for the issue now, in Jira's order (AC-024.5). */
    List<TrackerTransition> transitions(JiraAccount account, String issueKey);
}

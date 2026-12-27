package vn.tsolve.jiraapp.service.impl;

import java.util.List;
import org.springframework.stereotype.Component;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.jiraapp.dto.IssueUpdatedPayload;
import vn.tsolve.jiraapp.dto.IssueUpdatedPayload.Assignee;
import vn.tsolve.jiraapp.dto.IssueUpdatedPayload.Changelog;
import vn.tsolve.jiraapp.dto.IssueUpdatedPayload.Fields;
import vn.tsolve.jiraapp.dto.IssueUpdatedPayload.Issue;
import vn.tsolve.jiraapp.dto.IssueUpdatedPayload.Item;
import vn.tsolve.jiraapp.dto.IssueUpdatedPayload.Status;
import vn.tsolve.jiraapp.dto.IssueUpdatedPayload.StatusCategory;
import vn.tsolve.jiraapp.service.IssueUpdatedService;
import vn.tsolve.tracker.dto.OwnStatusChange;
import vn.tsolve.tracker.service.OwnStatusChangeListener;

/**
 * Handles a Done move made on My Tickets as the "issue updated" event Jira would send for the same move by the assignee
 * (tracker AC-024.12): the manifest's {@code ignoreSelf} hides the app's own changes.
 */
@Component
class OwnStatusChangeAdapter implements OwnStatusChangeListener {

    private final IssueUpdatedService issueUpdated;

    OwnStatusChangeAdapter(IssueUpdatedService issueUpdated) {
        this.issueUpdated = issueUpdated;
    }

    @Override
    public void statusChanged(OwnStatusChange change) {
        // No description: the handling reads it from Jira when it creates a Draft (jira-app AC-005.7).
        Fields fields = new Fields(
                change.summary(),
                null,
                new Status(new StatusCategory(change.toStatusCategory())),
                new Assignee(change.assigneeAccountId()));
        IssueUpdatedPayload event = new IssueUpdatedPayload(
                change.assigneeAccountId(),
                new Issue(change.issueKey(), fields),
                new Changelog(List.of(new Item("status", change.fromStatusId(), null))));
        issueUpdated.receive(new JiraAppPrincipal(change.cloudId(), null, null), event);
    }
}

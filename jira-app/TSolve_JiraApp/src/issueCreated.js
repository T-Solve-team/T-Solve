// KAN-478 (BUG-416): the issue-created trigger.
//
// Why a Forge function and not a remote endpoint?
// Forge's `avi:jira:created:issue` event only carries a few issue fields (key, summary, project, ...). It has NO
// description. The AI Solution Suggestion needs the description (tracker AC-011.1, AC-011.3), so this function
// reads the new issue from Jira first and then sends the T-Solve backend the same body it already expects
// (`IssueCreatedPayload`: issue.key, issue.fields.project.key, summary, description as ADF, labels,
// issuetype).
//
// Security: the issue text (summary, description) is never logged. Logs carry only the issue key and HTTP
// statuses (backend AGENTS.md §9).

import api, { route, invokeRemote } from '@forge/api';
import { InvocationError, InvocationErrorCode } from '@forge/events';

// The `remotes` key in manifest.yml and the backend route of the issue-created event.
export const REMOTE_KEY = 'tsolve-backend';
export const BACKEND_PATH = '/api/v1/jira-app/events/issue-created';

// Only the fields the backend reads. Asking for fewer fields keeps the Jira response small.
const ISSUE_FIELDS = 'summary,description,labels,project,issuetype';

// Seconds to wait before Forge sends the event again. Each retry waits a bit longer. Forge itself stops after
// its own retry limit, so this function does not count retries.
const RETRY_BASE_SECONDS = 60;

/**
 * Forge calls this function once for every issue created in Jira (see `trigger` in manifest.yml).
 *
 * @param {object} event the Forge product event; `event.issue.key` and `event.issue.fields.project.key` are used.
 * @returns {Promise<object|undefined>} an InvocationError when Forge should retry later, otherwise nothing.
 */
export async function onIssueCreated(event) {
  const issueKey = event?.issue?.key;
  const eventProjectKey = event?.issue?.fields?.project?.key;
  if (!issueKey || !eventProjectKey) {
    // Without these two values the backend can do nothing with the event, and a retry would not change that.
    console.warn('issue-created: event without an issue key or project key, skipped');
    return undefined;
  }

  // Step 1: read the new issue as the app. `read:jira-work` (already in manifest.yml) allows this.
  // REST API v3 returns the description as Atlassian Document Format (ADF), which the backend turns into text.
  let fields;
  try {
    const response = await api
      .asApp()
      .requestJira(route`/rest/api/3/issue/${issueKey}?fields=${ISSUE_FIELDS}`, {
        headers: { Accept: 'application/json' },
      });
    if (response.status === 404) {
      // The issue was deleted (or moved) before we could read it: there is nothing to suggest for.
      console.warn(`issue-created: ${issueKey} no longer exists, skipped`);
      return undefined;
    }
    if (!response.ok) {
      console.warn(`issue-created: reading ${issueKey} from Jira failed with HTTP ${response.status}, retrying`);
      return retryLater(event);
    }
    const issue = await response.json();
    fields = issue.fields ?? {};
  } catch (error) {
    console.warn(`issue-created: reading ${issueKey} from Jira failed (${error?.name ?? 'Error'}), retrying`);
    return retryLater(event);
  }

  // Step 2: the body the backend expects. Missing values are left out or null, which the backend accepts.
  const body = {
    issue: {
      key: issueKey,
      fields: {
        project: { key: fields.project?.key ?? eventProjectKey },
        summary: fields.summary ?? event.issue.fields.summary ?? '',
        description: fields.description ?? null,
        labels: Array.isArray(fields.labels) ? fields.labels : [],
        issuetype: issueType(fields.issuetype),
      },
    },
  };

  // Step 3: send it to the backend. `invokeRemote` adds the Forge Invocation Token (FIT), so the backend still
  // checks the caller and takes the Workspace from the token's site, as before.
  try {
    const response = await invokeRemote(REMOTE_KEY, {
      path: BACKEND_PATH,
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
    });
    if (response.ok) {
      return undefined;
    }
    if (response.status >= 500) {
      // The backend is down or restarting (for example during a deploy): try again later.
      console.warn(`issue-created: backend answered HTTP ${response.status} for ${issueKey}, retrying`);
      return retryLater(event);
    }
    // 4xx: the backend refused this event (bad body, unknown site, ...). Sending it again would be refused too.
    console.warn(`issue-created: backend refused ${issueKey} with HTTP ${response.status}`);
    return undefined;
  } catch (error) {
    console.warn(`issue-created: calling the backend for ${issueKey} failed (${error?.name ?? 'Error'}), retrying`);
    return retryLater(event);
  }
}

/**
 * The part of the issue type T-Solve needs to know whether the Project supports it (tracker AC-003.12, KAN-730).
 * Without a type the backend handles the issue (AC-003.11).
 */
function issueType(type) {
  if (!type?.id) {
    return null;
  }
  return { id: type.id, subtask: type.subtask === true, hierarchyLevel: type.hierarchyLevel ?? null };
}

/**
 * Asks Forge to send the same event again later. The wait grows with each retry: 60 s, 120 s, 180 s, ...
 */
function retryLater(event) {
  const retryCount = event?.retryContext?.retryCount ?? 0;
  return new InvocationError({
    retryAfter: RETRY_BASE_SECONDS * (retryCount + 1),
    retryReason: InvocationErrorCode.FUNCTION_RETRY_REQUEST,
  });
}

/**
 * Figma "Web/Status Tag": the only place status colours and labels are defined (guideline 07 §3).
 * Keys are the API values; one key per Figma variant (Deferred, Running and Succeeded are retired).
 * A colour is a meaning (KAN-671): blue = waiting or in progress, green = done or working, yellow = needs attention,
 * red = failed or refused, grey = not in use.
 */
export const STATUS_TAGS = {
  // Ticket (Report3 GBR-07 + Issue Assist KAN-503: eight statuses)
  DRAFT: { label: 'Draft', color: 'grey' },
  PENDING_REVIEW: { label: 'Pending review', color: 'blue' },
  CHANGES_REQUESTED: { label: 'Changes requested', color: 'yellow' },
  PUBLISHED: { label: 'Published', color: 'green' },
  NEEDS_UPDATE: { label: 'Needs update', color: 'yellow' },
  REJECTED: { label: 'Rejected', color: 'red' },
  UNPUBLISHED: { label: 'Unpublished', color: 'grey' },
  EXPIRED: { label: 'Expired', color: 'grey' },
  // Last day of a ticket's review (ticket-review AC-001.9).
  DUE_TODAY: { label: 'Due today', color: 'yellow' },
  // User account / Project
  ACTIVE: { label: 'Active', color: 'green' },
  DEACTIVATED: { label: 'Deactivated', color: 'grey' },
  REMOVED: { label: 'Removed', color: 'grey' },
  // Project states of Jira Integration (project-integration AC-013.7, AC-015.6).
  NOT_IN_TSOLVE: { label: 'Not in T-Solve', color: 'grey' },
  NOT_IN_JIRA: { label: 'Not in Jira', color: 'grey' },
  WAITING_TO_COMPLETE: { label: 'Waiting to complete', color: 'yellow' },
  // Department (workspace AC-022.3).
  DELETED: { label: 'Deleted', color: 'grey' },
  // Jira connection
  CONNECTED: { label: 'Connected', color: 'green' },
  NOT_CONNECTED: { label: 'Not connected', color: 'red' },
  // A newer Jira App waits for an admin of the Jira site (workspace AC-024.5).
  UPDATE_AVAILABLE: { label: 'Update available', color: 'yellow' },
  // Import run / CSV row
  COMPLETED: { label: 'Completed', color: 'green' },
  FAILED: { label: 'Failed', color: 'red' },
  VALID: { label: 'Valid', color: 'green' },
  ERROR: { label: 'Error', color: 'red' },
  NEEDS_SOLUTION: { label: 'Needs Solution', color: 'yellow' },
  // AI fill of an import row (import-ticket-list AC-019.5).
  AI_DRAFTING: { label: 'Drafting…', color: 'blue' },
  AI_DRAFTED: { label: 'AI drafted', color: 'blue' },
  AI_DRAFT_FAILED: { label: 'AI could not draft', color: 'red' },
  NOT_OPENED: { label: 'Not opened', color: 'yellow' },
  // Wiki document read from the trash (wiki AC-005.18).
  IN_TRASH: { label: 'In trash', color: 'grey' },
  // Wiki document indexing (WikiIndexStatus).
  INDEXING: { label: 'Indexing', color: 'blue' },
  INDEXED: { label: 'Indexed', color: 'green' },
  INDEX_FAILED: { label: 'Index failed', color: 'red' },
  // Wiki document from a linked Confluence space (wiki AC-009.19).
  CONFLUENCE: { label: 'Confluence', color: 'blue' },
  // Knowledge gap (knowledge-gap AC-010.2)
  OPEN: { label: 'Open', color: 'blue' },
  CLOSED: { label: 'Closed', color: 'green' },
  REOPENED: { label: 'Reopened', color: 'yellow' },
  OVERDUE: { label: 'Overdue', color: 'yellow' },
  // Issue Assist outcome (ai-triage AC-009.9); REOPENED is above.
  WAITING_FOR_REPORTER: { label: 'Waiting for reporter', color: 'blue' },
  SOLVED_AUTOMATICALLY: { label: 'Solved', color: 'green' },
  CLOSED_NO_RESPONSE: { label: 'Closed, no response', color: 'green' },
  HANDED_TO_PERSON: { label: 'Handed to a Resolver', color: 'blue' },
  NO_SUGGESTION: { label: 'No suggestion', color: 'grey' },
  // AI Ticket Triage class (GBR-35).
  SIMPLE: { label: 'Simple', color: 'green' },
  COMPLEX: { label: 'Complex', color: 'yellow' },
} as const;

export type StatusTagStatus = keyof typeof STATUS_TAGS;

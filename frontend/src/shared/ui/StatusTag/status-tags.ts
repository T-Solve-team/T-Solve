/**
 * Figma "Web/Status Tag": the only place status colours and labels are defined (guideline 07 §3).
 * Keys are the API values; one key per Figma variant (Deferred, Running and Succeeded are retired).
 */
export const STATUS_TAGS = {
  // Ticket (Report3 GBR-07 + Issue Assist KAN-503: eight statuses)
  DRAFT: { label: 'Draft', color: 'default' },
  PENDING_REVIEW: { label: 'Pending review', color: 'blue' },
  CHANGES_REQUESTED: { label: 'Changes requested', color: 'orange' },
  PUBLISHED: { label: 'Published', color: 'green' },
  NEEDS_UPDATE: { label: 'Needs update', color: 'orange' },
  REJECTED: { label: 'Rejected', color: 'red' },
  UNPUBLISHED: { label: 'Unpublished', color: 'default' },
  EXPIRED: { label: 'Expired', color: 'purple' },
  // User account / Project
  ACTIVE: { label: 'Active', color: 'green' },
  DEACTIVATED: { label: 'Deactivated', color: 'default' },
  REMOVED: { label: 'Removed', color: 'default' },
  // Department (workspace AC-022.3); colour is a placeholder until the Figma kit sets it.
  DELETED: { label: 'Deleted', color: 'default' },
  // Jira connection
  CONNECTED: { label: 'Connected', color: 'green' },
  NOT_CONNECTED: { label: 'Not connected', color: 'red' },
  // Import run / CSV row
  COMPLETED: { label: 'Completed', color: 'green' },
  FAILED: { label: 'Failed', color: 'red' },
  VALID: { label: 'Valid', color: 'green' },
  ERROR: { label: 'Error', color: 'red' },
  // Colour is a placeholder until the Figma kit sets it, like the triage classes below.
  NEEDS_SOLUTION: { label: 'Needs Solution', color: 'orange' },
  // AI fill of an import row (import-ticket-list AC-019.5); colours are placeholders until the Figma kit sets them.
  AI_DRAFTING: { label: 'Drafting…', color: 'blue' },
  AI_DRAFTED: { label: 'AI drafted', color: 'purple' },
  AI_DRAFT_FAILED: { label: 'AI could not draft', color: 'red' },
  NOT_OPENED: { label: 'Not opened', color: 'orange' },
  // Wiki document read from the trash (wiki AC-005.18); colour is a placeholder until the Figma kit sets it.
  IN_TRASH: { label: 'In trash', color: 'default' },
  // Wiki document indexing (WikiIndexStatus); colours are placeholders until the Figma kit sets them.
  INDEXING: { label: 'Indexing', color: 'blue' },
  INDEXED: { label: 'Indexed', color: 'green' },
  INDEX_FAILED: { label: 'Index failed', color: 'red' },
  // Wiki document from a linked Confluence space (wiki AC-009.19); colours are placeholders until the Figma kit sets them.
  CONFLUENCE: { label: 'Confluence', color: 'blue' },
  NOT_AT_SOURCE: { label: 'No longer at the source', color: 'orange' },
  // Knowledge gap (knowledge-gap AC-010.2)
  OPEN: { label: 'Open', color: 'blue' },
  CLOSED: { label: 'Closed', color: 'green' },
  REOPENED: { label: 'Reopened', color: 'orange' },
  OVERDUE: { label: 'Overdue', color: 'red' },
  // AI Ticket Triage class (GBR-35). Colours are placeholders until the Figma kit sets them (design).
  SIMPLE: { label: 'Simple', color: 'green' },
  COMPLEX: { label: 'Complex', color: 'orange' },
} as const;

export type StatusTagStatus = keyof typeof STATUS_TAGS;

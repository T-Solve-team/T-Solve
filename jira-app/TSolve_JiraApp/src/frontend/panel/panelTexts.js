// The Jira App texts of the panel's Solution status (jira-app STORY-008): user decisions of 2026-11-15 and
// 2026-12-06, not Report3 wording. Kept short (user, 2026-12-14).

export const PANEL_TEXTS = {
  published: 'Solution approved and published.',
  needsUpdate: 'This Solution may be outdated or wrong.',
  newVersion: 'A new version of this Solution is being written.',
  withdrawn: 'Solution withdrawn.',
  expired: 'Review overdue. A Project Manager can send it back to review.',
};

// Worded as on Ticket Detail (ticket-repository AC-011.6).
const SCOPE_WORDS = { DEPARTMENT: 'Department', COMPANY: 'Whole company', PROJECT: 'This Project only' };

/** AC-008.10: "Solution approved and published." followed by its scope. */
export function publishedText(scope) {
  const words = SCOPE_WORDS[scope];
  return words ? `${PANEL_TEXTS.published} Scope: ${words}.` : PANEL_TEXTS.published;
}

/**
 * The text of a ticket in Needs update, Unpublished or Expired (AC-008.12 to AC-008.14), from the review feedback when
 * it has one; without it the status alone (AC-008.15). Null for any other status.
 */
export function statusNotice(status, feedback) {
  const params = feedback?.params ?? {};
  switch (status) {
    case 'NEEDS_UPDATE':
      return feedback?.code === 'NEEDS_UPDATE' && params.reason
        ? `This Solution may be outdated or wrong: "${params.reason}".`
        : PANEL_TEXTS.needsUpdate;
    case 'UNPUBLISHED':
      if (feedback?.code === 'NEW_VERSION_OPEN') {
        return PANEL_TEXTS.newVersion;
      }
      if (feedback?.code === 'UNPUBLISHED' && params.manager_name) {
        return params.reason
          ? `Withdrawn by ${params.manager_name}. "${params.reason}"`
          : `Withdrawn by ${params.manager_name}.`;
      }
      return PANEL_TEXTS.withdrawn;
    case 'EXPIRED':
      return PANEL_TEXTS.expired;
    default:
      return null;
  }
}

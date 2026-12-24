// The Jira App texts of the panel's Solution status (jira-app STORY-008): user decisions of 2026-11-15 and
// 2026-12-06, not Report3 wording. Kept short (user, 2026-12-14).

export const PANEL_TEXTS = {
  published: 'Solution approved and published.',
  needsUpdate: 'This Solution may be outdated or wrong.',
  newVersion: 'A new version of this Solution is being written.',
  withdrawn: 'Solution withdrawn.',
  expired: 'Review overdue. A Project Manager can send it back to review.',
  // A ticket whose feedback the viewer does not get: another writer's, or one that cannot be read (AC-008.17).
  changesRequested: 'Changes requested.',
  rejected: 'Solution rejected.',
  // Nothing else to show (AC-008.17; system audit, 2026-12-24).
  noSolution: 'No Solution for this issue yet.',
  noSolutionOpen: 'No Solution for this issue yet. A Solution can be written when the issue is Done.',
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

// What the AI told the Reporter (jira-app STORY-015): short Jira App texts (user, 2026-12-14).
export const ISSUE_ASSIST_TEXTS = {
  viewComment: 'View comment',
  source: 'Source',
  mayBeOutdated: 'May be outdated',
  askedFirst: 'Asked T-Solve first',
  viewLog: 'View conversation log',
  openInTsolve: 'Open in T-Solve',
  possibleDuplicate: 'Possible duplicate of',
  linkDuplicate: 'Link as duplicate',
  notDuplicate: 'Not a duplicate',
  dismissed: 'Marked as not a duplicate.',
};

/** `dd/MM HH:mm` in the user's Jira time zone, or the browser's without one. */
export function formatTime(iso, timeZone) {
  const parts = Object.fromEntries(
    new Intl.DateTimeFormat('en-GB', {
      timeZone: timeZone || undefined,
      day: '2-digit',
      month: '2-digit',
      hour: '2-digit',
      minute: '2-digit',
      hourCycle: 'h23',
    })
      .formatToParts(new Date(iso))
      .map((part) => [part.type, part.value]),
  );
  return `${parts.day}/${parts.month} ${parts.hour}:${parts.minute}`;
}

/**
 * The text of a panel with no Solution status and no action to show (AC-008.17). `done`: the issue is in the Done
 * status category.
 */
export function emptyText(status, done) {
  if (status === 'CHANGES_REQUESTED') return PANEL_TEXTS.changesRequested;
  if (status === 'REJECTED') return PANEL_TEXTS.rejected;
  return status || done ? PANEL_TEXTS.noSolution : PANEL_TEXTS.noSolutionOpen;
}

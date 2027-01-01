import type { Notification, NotificationType } from '@/shared/api';

/** The sentence of each type (spec table "Notification types", AC-003.4). */
export const NOTIFICATION_SENTENCES: Record<NotificationType, string> = {
  ISSUE_HANDED_OVER: 'Issue handed to you',
  ISSUE_ACTION_FAILED: 'Action failed in Jira',
  SOLUTION_WAITING_REVIEW: 'Solution waiting for your review',
  REVIEW_DEADLINE_NEAR: 'Review deadline is near',
  SOLUTION_CHANGES_REQUESTED: 'Changes requested',
  SOLUTION_REJECTED: 'Solution rejected',
  SOLUTION_APPROVED: 'Solution approved',
  SOLUTION_NEEDS_UPDATE: 'Solution needs update',
  SOLUTION_UPDATE_ASSIGNED: 'Solution update assigned to you',
  KNOWLEDGE_GAP_ASSIGNED: 'Knowledge gap assigned to you',
  KNOWLEDGE_GAP_REOPENED: 'Knowledge gap reopened',
  PROJECT_HANDED_OVER: 'Project handed over',
  DEFAULT_RESOLVER_CLEARED: 'Default Resolver cleared',
  JIRA_APP_REMOVED: 'Jira App removed',
};

/** "<sentence>: <target title>" (N10). */
export function notificationHeadline(notification: Notification): string {
  return `${NOTIFICATION_SENTENCES[notification.type]}: ${notification.targetTitle}`;
}

/**
 * Whether this notification has an in-app screen to open (AC-004.1); a null link is shown without
 * a link (AC-004.4).
 */
export function hasInAppScreen(
  notification: Notification,
): notification is Notification & { link: string } {
  return notification.link !== null && notification.link !== '';
}

const MINUTE = 60_000;
const HOUR = 60 * MINUTE;
const DAY = 24 * HOUR;

function plural(count: number, unit: string): string {
  return `${count} ${unit}${count === 1 ? '' : 's'} ago`;
}

/** "Just now", "5 minutes ago", "3 hours ago", "2 days ago". */
export function formatAge(createdAt: string, now = Date.now()): string {
  const elapsed = Math.max(0, now - Date.parse(createdAt));
  if (Number.isNaN(elapsed) || elapsed < MINUTE) return 'Just now';
  if (elapsed < HOUR) return plural(Math.floor(elapsed / MINUTE), 'minute');
  if (elapsed < DAY) return plural(Math.floor(elapsed / HOUR), 'hour');
  return plural(Math.floor(elapsed / DAY), 'day');
}

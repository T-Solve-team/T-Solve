import type { JiraSyncRunSkippedItemReason, JiraSyncRunStatus } from '@/shared/api';

// Lead decisions of 08/12: the one place that turns Jira sync codes into words.
const STATUS_LABELS: Record<NonNullable<JiraSyncRunStatus>, string> = {
  RUNNING: 'Running',
  SUCCEEDED: 'Succeeded',
  FAILED: 'Failed',
};

const REASON_LABELS: Record<JiraSyncRunSkippedItemReason, string> = {
  NOT_A_PERSON: 'Not a person (app or bot account)',
  INACTIVE: 'Inactive in Jira',
  EMAIL_HIDDEN: 'Email not visible to the app',
  OUTSIDE_DOMAIN: 'Email outside the company domain',
  OTHER_WORKSPACE: 'Email used by another Workspace',
  IDENTITY_CONFLICT: 'Identity conflict: the email or Jira account is claimed twice',
};

const WARNING_LABELS: Record<string, string> = {
  LAST_ADMIN_REMOVED_FROM_JIRA:
    'The last Active Admin was removed from Jira and stays Active until another Admin exists',
};

export const statusLabel = (status: NonNullable<JiraSyncRunStatus>) => STATUS_LABELS[status];
export const reasonLabel = (reason: JiraSyncRunSkippedItemReason) => REASON_LABELS[reason];
export const warningLabel = (code: string) =>
  Object.hasOwn(WARNING_LABELS, code) ? (WARNING_LABELS[code] ?? code) : code;

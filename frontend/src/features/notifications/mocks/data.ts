import {
  NotificationTargetType,
  NotificationType,
  type Notification,
  type NotificationTargetType as TargetType,
  type NotificationType as Type,
} from '@/shared/api';

/** The in-app path of a target, as the backend builds it (spec "Targets and links"). */
export function mockLink(type: Type, targetType: TargetType, targetId: string): string {
  switch (targetType) {
    case NotificationTargetType.ISSUE:
      return `/issue-assist/${targetId}`;
    case NotificationTargetType.SOLUTION:
      return `/tickets/${targetId}`;
    case NotificationTargetType.KNOWLEDGE_GAP:
      return `/knowledge-gaps/${targetId}`;
    case NotificationTargetType.PROJECT:
      return type === NotificationType.PROJECT_HANDED_OVER
        ? '/review?tab=queue'
        : `/jira-integration/projects/${targetId}`;
    case NotificationTargetType.WORKSPACE:
      return '/workspace-settings?tracker=jira';
  }
}

let counter = 0;

/** A notification with fixed defaults; every field can be overridden, `link` follows type and target. */
export function makeNotification(overrides: Partial<Notification> = {}): Notification {
  counter += 1;
  const type = overrides.type ?? NotificationType.SOLUTION_APPROVED;
  const targetType = overrides.targetType ?? NotificationTargetType.SOLUTION;
  const targetId =
    overrides.targetId ?? `00000000-0000-4000-8000-${String(counter).padStart(12, '0')}`;
  return {
    id: `00000000-0000-4000-8000-${String(900000 + counter).padStart(12, '0')}`,
    type,
    targetType,
    targetId,
    targetTitle: 'Reset a locked VPN account',
    text: null,
    createdAt: new Date().toISOString(),
    readAt: null,
    link: mockLink(type, targetType, targetId),
    ...overrides,
  };
}

const MINUTE = 60_000;
const HOUR = 60 * MINUTE;
const DAY = 24 * HOUR;

/** One notification of every type, newest first; the first eight are unread. */
export function seedNotifications(now = Date.now()): Notification[] {
  const rows: [Type, TargetType, string, string, string | null, number, boolean][] = [
    [
      NotificationType.ISSUE_HANDED_OVER,
      NotificationTargetType.ISSUE,
      'ITSUP-142',
      'VPN drops every hour',
      null,
      2 * MINUTE,
      false,
    ],
    [
      NotificationType.SOLUTION_WAITING_REVIEW,
      NotificationTargetType.SOLUTION,
      '00000000-0000-4000-8000-0000000d0001',
      'Replace a failed laptop battery',
      null,
      35 * MINUTE,
      false,
    ],
    [
      NotificationType.SOLUTION_CHANGES_REQUESTED,
      NotificationTargetType.SOLUTION,
      '00000000-0000-4000-8000-0000000d0002',
      'Printer offline on floor 3',
      'Please add the driver version.',
      3 * HOUR,
      false,
    ],
    [
      NotificationType.KNOWLEDGE_GAP_ASSIGNED,
      NotificationTargetType.KNOWLEDGE_GAP,
      '00000000-0000-4000-8000-0000000e0001',
      'How to reset a shared mailbox',
      null,
      5 * HOUR,
      false,
    ],
    [
      NotificationType.PROJECT_HANDED_OVER,
      NotificationTargetType.PROJECT,
      '00000000-0000-4000-8000-000000000101',
      'ITSUP',
      null,
      DAY,
      false,
    ],
    [
      NotificationType.DEFAULT_RESOLVER_CLEARED,
      NotificationTargetType.PROJECT,
      '00000000-0000-4000-8000-000000000102',
      'ITNET',
      null,
      2 * DAY,
      false,
    ],
    [
      NotificationType.REVIEW_DEADLINE_NEAR,
      NotificationTargetType.SOLUTION,
      '00000000-0000-4000-8000-0000000d0003',
      'Configure the guest Wi-Fi',
      null,
      3 * DAY,
      false,
    ],
    [
      NotificationType.ISSUE_ACTION_FAILED,
      NotificationTargetType.ISSUE,
      'ITSUP-150',
      'Mailbox quota exceeded',
      'Jira rejected the transition.',
      4 * DAY,
      false,
    ],
    [
      NotificationType.SOLUTION_REJECTED,
      NotificationTargetType.SOLUTION,
      '00000000-0000-4000-8000-0000000d0004',
      'Disable the legacy proxy',
      'The steps are incomplete.',
      5 * DAY,
      true,
    ],
    [
      NotificationType.SOLUTION_APPROVED,
      NotificationTargetType.SOLUTION,
      '00000000-0000-4000-8000-0000000d0005',
      'Install the VPN client',
      null,
      6 * DAY,
      true,
    ],
    [
      NotificationType.SOLUTION_NEEDS_UPDATE,
      NotificationTargetType.SOLUTION,
      '00000000-0000-4000-8000-0000000d0006',
      'Rotate the SSH keys',
      null,
      7 * DAY,
      true,
    ],
    [
      NotificationType.SOLUTION_UPDATE_ASSIGNED,
      NotificationTargetType.SOLUTION,
      '00000000-0000-4000-8000-0000000d0007',
      'Renew the TLS certificate',
      null,
      8 * DAY,
      true,
    ],
    [
      NotificationType.KNOWLEDGE_GAP_REOPENED,
      NotificationTargetType.KNOWLEDGE_GAP,
      '00000000-0000-4000-8000-0000000e0002',
      'Onboarding checklist',
      null,
      9 * DAY,
      true,
    ],
  ];
  return rows.map(([type, targetType, targetId, targetTitle, text, age, read]) =>
    makeNotification({
      type,
      targetType,
      targetId,
      targetTitle,
      text,
      createdAt: new Date(now - age).toISOString(),
      readAt: read ? new Date(now - age + MINUTE).toISOString() : null,
    }),
  );
}

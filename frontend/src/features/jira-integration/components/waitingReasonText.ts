import type { MembersSource, WaitingReason } from '@/shared/api';
import { msg } from '@/shared/messages';

/** Formats a Waiting to complete reason using MSG_NEW_PI_8..11 (AC-015.6). */
export function waitingReasonText(
  reason: WaitingReason | null | undefined,
  membersSource: MembersSource = 'JIRA',
): string | null {
  if (!reason) return null;
  switch (reason.code) {
    case 'NO_PROJECT_MANAGER':
      return msg(membersSource === 'T_SOLVE' ? 'MSG_NEW_PI_11' : 'MSG_NEW_PI_8');
    case 'PROJECT_MANAGERS_IN_SEVERAL_DEPARTMENTS': {
      const people = reason.people
        .map((person) => {
          const name = person.fullName ?? 'Unknown';
          return person.departmentName ? `${name} (${person.departmentName})` : name;
        })
        .join(', ');
      return msg('MSG_NEW_PI_9', { people });
    }
    case 'PROJECT_MANAGER_WITHOUT_DEPARTMENT': {
      const userName = reason.people[0]?.fullName ?? '';
      return msg('MSG_NEW_PI_10', { user_name: userName });
    }
  }
}

import type { ProjectHandover, SpaceHandover, UserHandoverOptions } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { store, workspaceUser } from './state';

export function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

function assignments(value: unknown, idKey: string): boolean {
  return (
    Array.isArray(value) &&
    value.every(
      (item: unknown) =>
        isRecord(item) && typeof item[idKey] === 'string' && typeof item.recipientId === 'string',
    )
  );
}

export function isProjectHandovers(value: unknown): value is ProjectHandover[] {
  return assignments(value, 'projectId');
}

export function isSpaceHandovers(value: unknown): value is SpaceHandover[] {
  return assignments(value, 'spaceId');
}

/** Only Space hand-overs exist: a Project Manager is changed in Jira, so a Project choice is always refused. */
export function validateHandover(
  options: Pick<UserHandoverOptions, 'spaces'>,
  projects: ProjectHandover[],
  spaces: SpaceHandover[],
) {
  if (options.spaces.some((item) => item.recipients.length === 0)) return problem(409, 'MSG118');
  if (
    projects.length > 0 ||
    spaces.length !== options.spaces.length ||
    new Set(spaces.map((item) => item.spaceId)).size !== spaces.length ||
    options.spaces.some(
      (item) =>
        !spaces.some(
          (choice) =>
            choice.spaceId === item.space.spaceId &&
            item.recipients.some((candidate) => candidate.id === choice.recipientId),
        ),
    )
  )
    return problem(400, 'MSG01', { params: { field_name: 'Hand Over Responsibilities' } });
  return null;
}

/** Call only after validating the whole operation; no await between validation and writes. */
export function applyHandover(id: string, spaces: SpaceHandover[]): void {
  const target = workspaceUser(id);
  if (!target) return;
  for (const choice of spaces) {
    const recipient = workspaceUser(choice.recipientId);
    if (recipient) {
      if (!recipient.spaceIds.includes(choice.spaceId)) recipient.spaceIds.push(choice.spaceId);
      store.spaceHistory.push({
        spaceId: choice.spaceId,
        previousUserId: id,
        recipientId: recipient.id,
      });
      store.changed.add(recipient.id);
    }
  }
  target.spaceIds = target.spaceIds.filter(
    (spaceId) => !spaces.some((choice) => choice.spaceId === spaceId),
  );
}

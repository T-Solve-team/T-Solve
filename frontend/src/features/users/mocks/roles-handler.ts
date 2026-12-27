import { delay, http, HttpResponse } from 'msw';
import { Role, UserAccountStatus, type DepartmentRef } from '@/shared/api';
import { MOCK_DELAY_MS, problem } from '@/shared/api/mocks';
import { isRole } from '@/shared/auth';
import type { MsgCode, MsgParams } from '@/shared/messages';
import { findDepartments, SPACES, WORKSPACE_ID } from './data';
import {
  applyHandover,
  isProjectHandovers,
  isRecord,
  isSpaceHandovers,
  validateHandover,
} from './handover';
import {
  accountAccessError,
  actorAccountId,
  handoverOptions,
  store,
  userDetail,
  workspaceUser,
} from './state';

function fieldError(field: string, code: MsgCode, params?: MsgParams, status = 400) {
  return problem(status, code, { params, fieldErrors: [{ field, code, params }] });
}

function validSpaces(value: unknown): value is string[] {
  return (
    Array.isArray(value) &&
    value.every(
      (id: unknown) => typeof id === 'string' && SPACES.some((space) => space.spaceId === id),
    )
  );
}

function sameDepartments(left: DepartmentRef[], right: DepartmentRef[]) {
  return (
    left.length === right.length &&
    left.every((item) => right.some((other) => other.departmentId === item.departmentId))
  );
}

export const rolesHandler = http.put('*/api/v1/users/:userId', async ({ params, request }) => {
  await delay(MOCK_DELAY_MS);
  const denied = accountAccessError();
  if (denied) return denied;
  const id = String(params.userId);
  const target = workspaceUser(id);
  if (!target) return problem(404, 'MSG04');
  let body: unknown;
  try {
    body = await request.json();
  } catch {
    return problem(400, 'MSG06');
  }
  if (!isRecord(body)) return problem(400, 'MSG06');
  if (
    !Array.isArray(body.roles) ||
    !body.roles.every((role: unknown) => typeof role === 'string' && isRole(role))
  )
    return fieldError('roles', 'MSG01', { field_name: 'Roles' });
  const roles = [...new Set([Role.EMPLOYEE, ...body.roles.filter(isRole)])];
  // AC-007.13: Project Manager and Ticket Resolver come from the Jira sync, never from this request.
  if (
    [Role.PROJECT_MANAGER, Role.TICKET_RESOLVER].some(
      (derived) => roles.includes(derived) !== target.roles.includes(derived),
    )
  )
    return fieldError('roles', 'MSG01', { field_name: 'Roles' });
  const isJira = target.source === 'JIRA';
  const departments =
    isJira && body.departmentIds === undefined
      ? target.departments
      : findDepartments(body.departmentIds);
  if (!departments || (isJira && !sameDepartments(departments, target.departments)))
    return fieldError('departmentIds', 'MSG01', { field_name: 'Department' });
  const spaceIds: unknown = body.spaceIds;
  if (
    !validSpaces(spaceIds) ||
    new Set(spaceIds).size !== spaceIds.length ||
    (roles.includes(Role.KNOWLEDGE_MANAGER) ? spaceIds.length === 0 : spaceIds.length > 0)
  )
    return fieldError('spaceIds', 'MSG01', { field_name: 'Spaces' });
  const selectedSpaces: string[] = spaceIds;
  const occupied = SPACES.find(
    (space) =>
      selectedSpaces.includes(space.spaceId) &&
      !target.spaceIds.includes(space.spaceId) &&
      store.users.filter(
        (user) => user.workspaceId === WORKSPACE_ID && user.spaceIds.includes(space.spaceId),
      ).length >= 3,
  );
  if (occupied) return fieldError('spaceIds', 'MSG117', { space_name: occupied.name }, 409);
  if (target.roles.includes(Role.ADMIN) && !roles.includes(Role.ADMIN)) {
    if (
      target.status === UserAccountStatus.ACTIVE &&
      store.users.filter(
        (user) =>
          user.workspaceId === WORKSPACE_ID &&
          user.status === UserAccountStatus.ACTIVE &&
          user.roles.includes(Role.ADMIN),
      ).length === 1
    )
      return problem(409, 'MSG56');
    if (id === actorAccountId()) return problem(409, 'MSG113');
  }
  const projectHandovers: unknown =
    body.projectHandovers === undefined ? [] : body.projectHandovers;
  const spaceHandovers: unknown = body.spaceHandovers === undefined ? [] : body.spaceHandovers;
  if (!isProjectHandovers(projectHandovers) || !isSpaceHandovers(spaceHandovers))
    return problem(400, 'MSG06');
  const options = handoverOptions(id);
  const invalid = validateHandover(
    {
      // AC-007.17: only Space hand-overs; a Project Manager is changed in Jira.
      spaces: options.spaces.filter((item) => !selectedSpaces.includes(item.space.spaceId)),
    },
    projectHandovers,
    spaceHandovers,
  );
  if (invalid) return invalid;
  // Validate all changes above before committing responsibilities and assignments.
  applyHandover(id, spaceHandovers);
  target.roles = roles;
  target.departments = departments;
  target.spaceIds = selectedSpaces;
  store.changed.add(id);
  store.assignmentChanges.add(id);
  return HttpResponse.json(userDetail(id));
});

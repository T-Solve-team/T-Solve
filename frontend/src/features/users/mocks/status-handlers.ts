import { delay, http, HttpResponse, type HttpHandler } from 'msw';
import { Role, UserAccountDeactivationReason, UserAccountStatus } from '@/shared/api';
import { MOCK_DELAY_MS, problem } from '@/shared/api/mocks';
import {
  accountAccessError,
  actorAccountId,
  handoverOptions,
  store,
  userDetail,
  workspaceUser,
} from './state';
import { WORKSPACE_ID } from './data';
import {
  applyHandover,
  isRecord,
  isProjectHandovers,
  isSpaceHandovers,
  validateHandover,
} from './handover';

export const statusHandlers: HttpHandler[] = [
  http.get('*/api/v1/users/:userId/handover-options', async ({ params }) => {
    await delay(MOCK_DELAY_MS);
    const denied = accountAccessError();
    if (denied) return denied;
    const id = String(params.userId);
    return workspaceUser(id) ? HttpResponse.json(handoverOptions(id)) : problem(404, 'MSG04');
  }),
  http.get('*/api/v1/users/:userId', async ({ params }) => {
    await delay(MOCK_DELAY_MS);
    const denied = accountAccessError();
    if (denied) return denied;
    const detail = userDetail(String(params.userId));
    return detail ? HttpResponse.json(detail) : problem(404, 'MSG04');
  }),
  http.put('*/api/v1/users/:userId/status', async ({ params, request }) => {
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
    if (
      !isRecord(body) ||
      (body.status !== UserAccountStatus.ACTIVE && body.status !== UserAccountStatus.DEACTIVATED)
    )
      return problem(400, 'MSG06');
    const projectHandovers: unknown =
      body.projectHandovers === undefined ? [] : body.projectHandovers;
    const spaceHandovers: unknown = body.spaceHandovers === undefined ? [] : body.spaceHandovers;
    if (!isProjectHandovers(projectHandovers) || !isSpaceHandovers(spaceHandovers))
      return problem(400, 'MSG06');
    if (body.status === UserAccountStatus.DEACTIVATED) {
      if (
        target.status === UserAccountStatus.ACTIVE &&
        target.roles.includes(Role.ADMIN) &&
        store.users.filter(
          (user) =>
            user.workspaceId === WORKSPACE_ID &&
            user.status === UserAccountStatus.ACTIVE &&
            user.roles.includes(Role.ADMIN),
        ).length === 1
      )
        return problem(409, 'MSG56');
      if (id === actorAccountId()) return problem(409, 'MSG112');
      const options = handoverOptions(id);
      // AC-006.14 order as in UserStatusUpdateServiceImpl: MSG56, MSG112, MSG_NEW_IDENTITY_2 (whatever the current
      // status), MSG118, then the hand-over choices (400 MSG01). A sole Project Manager is refused (ID19).
      if (options.projects.length > 0)
        return problem(409, 'MSG_NEW_IDENTITY_2', {
          params: { project_names: options.projects.map((item) => item.project.name).join(', ') },
        });
      const invalid = validateHandover(options, projectHandovers, spaceHandovers);
      if (invalid) return invalid;
      applyHandover(id, spaceHandovers);
      target.spaceIds = [];
      // AC-013.14: the Space hand-over of a Jira removal closes with this request.
      target.handoverOpen = false;
    } else if (projectHandovers.length > 0 || spaceHandovers.length > 0)
      return problem(400, 'MSG06');
    else if (target.deactivationReason === UserAccountDeactivationReason.REMOVED_FROM_JIRA)
      return problem(409, 'MSG_NEW_IDENTITY_1'); // AC-013.16
    target.status = body.status;
    store.changed.add(id);
    return HttpResponse.json(userDetail(id));
  }),
];

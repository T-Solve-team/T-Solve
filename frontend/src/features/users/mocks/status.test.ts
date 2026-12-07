import {
  getMe,
  getUserDetail,
  getUserHandoverOptions,
  getUsers,
  updateUserStatus,
} from '@/shared/api';
import { setDevUser } from '@/shared/auth';
import { HANDBOOK_SPACE_ID } from './data';
import { store } from './state';

const id = (n: number) => `10000000-0000-4000-8000-${String(n).padStart(12, '0')}`;

describe('Workspace account status contract', () => {
  beforeEach(() => setDevUser('admin'));

  it('AC-006.7 retains former-user Space and recipient references only after a successful handover (BUG-030)', async () => {
    const spaceId = '00000000-0000-4000-8000-0000000000a1';
    await expect(
      updateUserStatus(id(3), {
        status: 'DEACTIVATED',
        spaceHandovers: [{ spaceId, recipientId: id(2) }],
      }),
    ).rejects.toMatchObject({ status: 400 });
    expect(store.spaceHistory).toEqual([]);
    expect((await getUserDetail(id(3))).managedSpaces.map((space) => space.spaceId)).toContain(
      spaceId,
    );
    await updateUserStatus(id(3), {
      status: 'DEACTIVATED',
      spaceHandovers: [{ spaceId, recipientId: id(7) }],
    });
    expect(store.spaceHistory).toEqual([{ spaceId, previousUserId: id(3), recipientId: id(7) }]);
    expect((await getUserDetail(id(3))).managedSpaces).toEqual([]);
    expect((await getUserDetail(id(7))).managedSpaces.map((space) => space.spaceId)).toContain(
      spaceId,
    );
    expect((await getUserDetail(id(3))).id).toBe(id(3));
  });

  it('AC-006.1 reactivates an account retaining its UUID and list data', async () => {
    const before = await getUserDetail(id(11));
    expect(before.status).toBe('DEACTIVATED');
    const after = await updateUserStatus(id(11), { status: 'ACTIVE' });
    expect(after).toEqual({ ...before, status: 'ACTIVE' });
    expect((await getUsers({ q: before.email })).content[0]?.status).toBe('ACTIVE');
  });

  it('AC-006.3 protects the last Active Admin before the self-deactivation check', async () => {
    await updateUserStatus(id(8), { status: 'DEACTIVATED' });
    await expect(updateUserStatus(id(1), { status: 'DEACTIVATED' })).rejects.toMatchObject({
      status: 409,
      code: 'MSG56',
    });
    expect((await getUserDetail(id(1))).status).toBe('ACTIVE');
  });

  it('AC-006.4 rejects ordinary self-deactivation and keeps untouched central sessions intact', async () => {
    await expect(updateUserStatus(id(1), { status: 'DEACTIVATED' })).rejects.toMatchObject({
      code: 'MSG112',
    });
    setDevUser('pm');
    expect((await getMe()).roles).toEqual(['EMPLOYEE', 'PROJECT_MANAGER']);
    setDevUser('km');
    expect((await getMe()).managedSpaces).toEqual([
      { spaceId: '00000000-0000-4000-8000-0000000000a1', name: 'IT Space' },
    ]);
  });

  it('AC-006.6 lists the Projects the Account solely manages without recipients and refuses deactivation with MSG_NEW_IDENTITY_2', async () => {
    const before = await getUserDetail(id(5));
    const options = await getUserHandoverOptions(id(5));
    expect(options.projects.map((item) => item.project.name)).toEqual(['IT Support', 'IT Network']);
    for (const item of options.projects) expect(item.recipients).toEqual([]);
    await expect(updateUserStatus(id(5), { status: 'DEACTIVATED' })).rejects.toMatchObject({
      status: 409,
      code: 'MSG_NEW_IDENTITY_2',
      params: { project_names: 'IT Support, IT Network' },
    });
    expect(await getUserDetail(id(5))).toEqual(before);
    expect(store.projects.filter((project) => project.managerId === id(5))).toHaveLength(3);
  });

  it('AC-006.14 checks MSG56, then MSG112, then MSG_NEW_IDENTITY_2, as the backend does', async () => {
    const project = store.projects[0];
    if (!project) throw new Error('Missing fixture');
    // The signed-in Admin (id 1) solely manages a Project; another Active Admin exists, so MSG56 does not fire.
    project.managerId = id(1);
    await expect(updateUserStatus(id(1), { status: 'DEACTIVATED' })).rejects.toMatchObject({
      status: 409,
      code: 'MSG112',
    });
    // The last Active Admin fails on MSG56 before anything else.
    await updateUserStatus(id(8), { status: 'DEACTIVATED' });
    await expect(updateUserStatus(id(1), { status: 'DEACTIVATED' })).rejects.toMatchObject({
      status: 409,
      code: 'MSG56',
    });
  });

  it('AC-006.14 refuses a sole Project Manager with MSG_NEW_IDENTITY_2 whatever the current status', async () => {
    const target = store.users.find((item) => item.id === id(5));
    if (!target) throw new Error('Missing fixture');
    target.status = 'DEACTIVATED';
    await expect(updateUserStatus(id(5), { status: 'DEACTIVATED' })).rejects.toMatchObject({
      status: 409,
      code: 'MSG_NEW_IDENTITY_2',
      params: { project_names: 'IT Support, IT Network' },
    });
  });

  it('AC-006.6 never accepts a Project hand-over on the status route', async () => {
    const before = await getUserDetail(id(3));
    const project = store.projects[0];
    if (!project) throw new Error('Missing fixture');
    await expect(
      updateUserStatus(id(3), {
        status: 'DEACTIVATED',
        projectHandovers: [{ projectId: project.projectId, recipientId: id(9) }],
        spaceHandovers: [{ spaceId: '00000000-0000-4000-8000-0000000000a1', recipientId: id(7) }],
      }),
    ).rejects.toMatchObject({ status: 400 });
    expect(await getUserDetail(id(3))).toEqual(before);
    expect(store.spaceHistory).toEqual([]);
  });

  it('AC-014.6 refuses activation of an Account removed from Jira with MSG_NEW_IDENTITY_1 and changes nothing', async () => {
    const target = store.users.find((item) => item.id === id(11));
    if (!target) throw new Error('Missing fixture');
    target.deactivationReason = 'REMOVED_FROM_JIRA';
    const before = await getUserDetail(id(11));
    await expect(updateUserStatus(id(11), { status: 'ACTIVE' })).rejects.toMatchObject({
      status: 409,
      code: 'MSG_NEW_IDENTITY_1',
    });
    expect(await getUserDetail(id(11))).toEqual(before);
  });

  it('AC-013.14 applies Space handovers to an already Deactivated Account and closes its open hand-over', async () => {
    const target = store.users.find((item) => item.id === id(11));
    if (!target) throw new Error('Missing fixture');
    target.deactivationReason = 'REMOVED_FROM_JIRA';
    target.handoverOpen = true;
    // No other Active Knowledge Manager holds the Handbook Space: it is the unresolved one.
    target.spaceIds = [HANDBOOK_SPACE_ID];
    const options = await getUserHandoverOptions(id(11));
    expect(options.spaces.map((item) => item.space.spaceId)).toEqual([HANDBOOK_SPACE_ID]);
    await expect(updateUserStatus(id(11), { status: 'DEACTIVATED' })).rejects.toMatchObject({
      status: 400,
    });
    expect((await getUserDetail(id(11))).handoverOpen).toBe(true);
    const after = await updateUserStatus(id(11), {
      status: 'DEACTIVATED',
      spaceHandovers: [{ spaceId: HANDBOOK_SPACE_ID, recipientId: id(7) }],
    });
    expect(after).toMatchObject({
      status: 'DEACTIVATED',
      deactivationReason: 'REMOVED_FROM_JIRA',
      handoverOpen: false,
      managedSpaces: [],
    });
    expect(store.spaceHistory).toEqual([
      { spaceId: HANDBOOK_SPACE_ID, previousUserId: id(11), recipientId: id(7) },
    ]);
  });

  it('AC-006.5 transfers Space ownership and updates only changed mock sessions', async () => {
    await updateUserStatus(id(3), {
      status: 'DEACTIVATED',
      spaceHandovers: [{ spaceId: '00000000-0000-4000-8000-0000000000a1', recipientId: id(7) }],
    });
    expect((await getUserDetail(id(7))).managedSpaces.map((space) => space.spaceId)).toEqual([
      '00000000-0000-4000-8000-0000000000a1',
      '00000000-0000-4000-8000-0000000000a2',
    ]);
    setDevUser('pm');
    await expect(getMe()).rejects.toMatchObject({ status: 401 });
    await expect(getUsers()).rejects.toMatchObject({ status: 401 });
    setDevUser('pm-km');
    expect((await getMe()).managedSpaces.map((space) => space.spaceId)).toEqual([
      '00000000-0000-4000-8000-0000000000a1',
      '00000000-0000-4000-8000-0000000000a2',
    ]);
  });

  it('AC-006.5 preserves a recipient session role and Department during a status-only handover (BUG-029)', async () => {
    setDevUser('pm-km');
    const before = await getMe();
    setDevUser('admin');
    await updateUserStatus(id(3), {
      status: 'DEACTIVATED',
      spaceHandovers: [{ spaceId: '00000000-0000-4000-8000-0000000000a1', recipientId: id(7) }],
    });
    setDevUser('pm-km');
    const after = await getMe();
    expect(after.roles).toEqual(before.roles);
    expect(after.department).toEqual(before.department);
    expect(after.user).toEqual(before.user);
  });

  it('AC-006.6 returns MSG118 when no active Knowledge Manager can receive a Space', async () => {
    for (const n of [7, 11, 15, 19, 23]) {
      const options = await getUserHandoverOptions(id(n));
      await updateUserStatus(id(n), {
        status: 'DEACTIVATED',
        spaceHandovers: options.spaces.map((item) => ({
          spaceId: item.space.spaceId,
          recipientId: id(3),
        })),
      });
    }
    await expect(updateUserStatus(id(3), { status: 'DEACTIVATED' })).rejects.toMatchObject({
      code: 'MSG118',
    });
  });

  it('AC-006.7 retains account and Project memberships after a Space handover', async () => {
    const before = await getUserDetail(id(3));
    const options = await getUserHandoverOptions(id(3));
    await updateUserStatus(id(3), {
      status: 'DEACTIVATED',
      spaceHandovers: options.spaces.map((item) => ({
        spaceId: item.space.spaceId,
        recipientId: id(7),
      })),
    });
    const after = await getUserDetail(id(3));
    expect(after.id).toBe(before.id);
    expect(after.email).toBe(before.email);
    expect(after.projects.map((project) => project.projectId)).toEqual(
      before.projects.map((project) => project.projectId),
    );
    expect((await getUsers()).page.totalElements).toBe(24);
  });

  it('AC-006.8 rejects an invalid second recipient without partial ownership or status changes', async () => {
    const target = store.users.find((item) => item.id === id(3));
    if (!target) throw new Error('Missing fixture');
    target.spaceIds.push(HANDBOOK_SPACE_ID);
    const before = await getUserDetail(id(3));
    const options = await getUserHandoverOptions(id(3));
    const first = options.spaces[0];
    const second = options.spaces[1];
    expect(first).toBeDefined();
    expect(second).toBeDefined();
    if (!first || !second) return;
    for (const recipientId of [
      id(2),
      id(3),
      id(11),
      '20000000-0000-4000-8000-000000000099',
      'unknown',
    ]) {
      await expect(
        updateUserStatus(id(3), {
          status: 'DEACTIVATED',
          spaceHandovers: [
            { spaceId: first.space.spaceId, recipientId: id(7) },
            { spaceId: second.space.spaceId, recipientId },
          ],
        }),
      ).rejects.toMatchObject({ status: 400 });
      expect(await getUserDetail(id(3))).toEqual(before);
    }
  });

  it('AC-006.8 rejects unknown status/body, missing/duplicate/extra handovers and foreign targets', async () => {
    const before = await getUserDetail(id(3));
    const options = await getUserHandoverOptions(id(3));
    const space = options.spaces[0]?.space;
    expect(space).toBeDefined();
    if (!space) return;
    for (const body of [
      null,
      {},
      { status: 'REMOVED' },
      { status: 'DEACTIVATED' },
      { status: 'DEACTIVATED', spaceHandovers: 'bad' },
      {
        status: 'DEACTIVATED',
        spaceHandovers: [
          { spaceId: space.spaceId, recipientId: id(7) },
          { spaceId: space.spaceId, recipientId: id(7) },
        ],
      },
      {
        status: 'DEACTIVATED',
        spaceHandovers: [{ spaceId: '00000000-0000-4000-8000-000000000099', recipientId: id(7) }],
      },
    ]) {
      await expect(Reflect.apply(updateUserStatus, undefined, [id(3), body])).rejects.toMatchObject(
        { status: 400 },
      );
      expect(await getUserDetail(id(3))).toEqual(before);
    }
    await expect(getUserDetail('20000000-0000-4000-8000-000000000099')).rejects.toMatchObject({
      status: 404,
    });
    await expect(
      updateUserStatus('20000000-0000-4000-8000-000000000099', { status: 'DEACTIVATED' }),
    ).rejects.toMatchObject({ status: 404 });
  });

  it('AC-006.8 rechecks actor permissions and session status on every request', async () => {
    await updateUserStatus(id(8), { status: 'DEACTIVATED' });
    setDevUser('admin-tr');
    await expect(getMe()).rejects.toMatchObject({ status: 401 });
    await expect(getUserDetail(id(2))).rejects.toMatchObject({ status: 401 });
    await expect(updateUserStatus(id(2), { status: 'DEACTIVATED' })).rejects.toMatchObject({
      status: 401,
    });
    setDevUser('employee');
    await expect(getUserHandoverOptions(id(2))).rejects.toMatchObject({ status: 403 });
  });
});

import {
  getMe,
  getUserDetail,
  getUserHandoverOptions,
  getUsers,
  updateUserRoles,
  updateUserStatus,
  type UpdateUserRolesRequest,
} from '@/shared/api';
import { setDevUser } from '@/shared/auth';
import { store } from './state';

const id = (n: number) => `10000000-0000-4000-8000-${String(n).padStart(12, '0')}`;
const IT = '00000000-0000-4000-8000-0000000000d1';
const HR = '00000000-0000-4000-8000-0000000000d2';
const IT_SPACE = '00000000-0000-4000-8000-0000000000a1';
const HR_SPACE = '00000000-0000-4000-8000-0000000000a2';
const HANDBOOK = '00000000-0000-4000-8000-0000000000a3';
const EMPLOYEE: UpdateUserRolesRequest = { roles: [], departmentIds: [], spaceIds: [] };

describe('Workspace role and assignment contract', () => {
  beforeEach(() => setDevUser('admin'));

  it('AC-007.1 returns role assignments and actual removable Ticket Resolver memberships', async () => {
    const detail = await getUserDetail(id(4));
    expect(detail.roles).toContain('TICKET_RESOLVER');
    expect(detail.ticketResolverProjectIds).toHaveLength(4);
    expect(new Set(detail.ticketResolverProjectIds)).toEqual(
      new Set(detail.projects.map((project) => project.projectId)),
    );
    expect((await getUserDetail(id(5))).ticketResolverProjectIds).toEqual([]);
  });

  it('AC-007.2 retains Employee and immutable identity/status while updating assignments', async () => {
    const before = await getUserDetail(id(2));
    const after = await updateUserRoles(id(2), EMPLOYEE);
    expect(after.roles).toEqual(['EMPLOYEE']);
    expect(after.departments).toEqual([]);
    expect(after.managedSpaces).toEqual([]);
    expect(after).toMatchObject({
      id: before.id,
      email: before.email,
      fullName: before.fullName,
      status: before.status,
    });
  });

  it.each([
    undefined,
    null,
    { roles: 'ADMIN', departmentIds: [], spaceIds: [] },
    { roles: [], departmentIds: [], spaceIds: [], spaceHandovers: 'bad' },
    { roles: ['OWNER'], departmentIds: [], spaceIds: [] },
    { roles: ['PROJECT_MANAGER'], departmentIds: [], spaceIds: [] },
    { roles: [], departmentIds: ['foreign'], spaceIds: [] },
    { roles: ['KNOWLEDGE_MANAGER'], departmentIds: [], spaceIds: [] },
    { roles: [], departmentIds: [], spaceIds: [HANDBOOK] },
    { roles: [], departmentIds: [], spaceIds: null },
    { roles: ['KNOWLEDGE_MANAGER'], departmentIds: [], spaceIds: [42] },
    { roles: ['KNOWLEDGE_MANAGER'], departmentIds: [], spaceIds: ['unknown'] },
    { roles: ['KNOWLEDGE_MANAGER'], departmentIds: [], spaceIds: [HANDBOOK, HANDBOOK] },
  ])('AC-007.2 rejects invalid role or assignment JSON atomically: %j', async (body) => {
    const before = await getUserDetail(id(2));
    await expect(Reflect.apply(updateUserRoles, undefined, [id(2), body])).rejects.toMatchObject({
      status: 400,
    });
    expect(await getUserDetail(id(2))).toEqual(before);
  });

  it('AC-007.13 refuses to add or drop Project Manager or Ticket Resolver with 400 MSG01 on Roles', async () => {
    const before = await getUserDetail(id(4));
    for (const roles of [
      ['PROJECT_MANAGER'],
      ['TICKET_RESOLVER', 'PROJECT_MANAGER'],
      [],
    ] as const) {
      await expect(
        updateUserRoles(id(4), { roles: [...roles], departmentIds: [], spaceIds: [] }),
      ).rejects.toMatchObject({
        status: 400,
        code: 'MSG01',
        params: { field_name: 'Roles' },
        fieldErrors: [{ field: 'roles' }],
      });
    }
    expect(await getUserDetail(id(4))).toEqual(before);
  });

  it('AC-007.13 refuses a changed Department of a JIRA Account and keeps a T_SOLVE one editable', async () => {
    const target = store.users.find((item) => item.id === id(2));
    if (!target) throw new Error('Missing fixture');
    target.source = 'JIRA';
    const before = await getUserDetail(id(2));
    await expect(
      updateUserRoles(id(2), { roles: [], departmentIds: [IT], spaceIds: [] }),
    ).rejects.toMatchObject({ status: 400, code: 'MSG01', params: { field_name: 'Department' } });
    expect(await getUserDetail(id(2))).toEqual(before);
    const same = await updateUserRoles(id(2), {
      roles: ['ADMIN'],
      departmentIds: before.departments.map((item) => item.departmentId),
      spaceIds: [],
    });
    expect(same.departments).toEqual(before.departments);
    expect(same.roles).toContain('ADMIN');
    // No Department on either side is the same value.
    target.departments = [];
    expect(
      (await updateUserRoles(id(2), { roles: [], departmentIds: [], spaceIds: [] })).departments,
    ).toEqual([]);
    target.source = 'T_SOLVE';
    expect(
      (await updateUserRoles(id(2), { roles: [], departmentIds: [IT, HR], spaceIds: [] }))
        .departments,
    ).toMatchObject([{ name: 'HR' }, { name: 'IT' }]);
  });

  it('AC-007.17 refuses Project hand-over choices because Project Managers come from Jira', async () => {
    const options = await getUserHandoverOptions(id(5));
    const before = await getUserDetail(id(5));
    await expect(
      updateUserRoles(id(5), {
        roles: ['PROJECT_MANAGER'],
        departmentIds: [IT],
        spaceIds: [],
        projectHandovers: options.projects.map((item) => ({
          projectId: item.project.projectId,
          recipientId: id(9),
        })),
      }),
    ).rejects.toMatchObject({ status: 400, code: 'MSG01' });
    expect(await getUserDetail(id(5))).toEqual(before);
  });

  it('AC-007.2 allows a manager to retain their own Space and rejects a fourth manager with MSG117', async () => {
    for (const n of [6, 7]) {
      const detail = await getUserDetail(id(n));
      await updateUserRoles(id(n), {
        roles: [...detail.roles, 'KNOWLEDGE_MANAGER'],
        departmentIds: detail.departments.map((item) => item.departmentId),
        spaceIds: [...detail.managedSpaces.map((space) => space.spaceId), IT_SPACE],
      });
    }
    const before = await getUserDetail(id(3));
    await expect(
      updateUserRoles(id(2), {
        roles: ['KNOWLEDGE_MANAGER'],
        departmentIds: [],
        spaceIds: [IT_SPACE],
      }),
    ).rejects.toMatchObject({ code: 'MSG117', params: { space_name: 'IT Knowledge' } });
    const after = await updateUserRoles(id(3), {
      roles: ['KNOWLEDGE_MANAGER'],
      departmentIds: before.departments.map((item) => item.departmentId),
      spaceIds: [IT_SPACE],
    });
    expect(after.managedSpaces).toEqual(before.managedSpaces);
    expect(store.spaceHistory).toEqual([]);
  });

  it('AC-007.13 lets a Project Manager of the manual source move Department without any Project hand-over', async () => {
    const before = await getUserDetail(id(5));
    const after = await updateUserRoles(id(5), {
      roles: ['PROJECT_MANAGER'],
      departmentIds: [HR],
      spaceIds: [],
    });
    expect(after.departments.map((item) => item.departmentId)).toEqual([HR]);
    expect(after.projects.map((project) => project.managerId)).toEqual(
      before.projects.map((project) => project.managerId),
    );
  });

  it('AC-007.3 hands over only removed Spaces while retaining and adding selected Spaces', async () => {
    const after = await updateUserRoles(id(7), {
      roles: ['KNOWLEDGE_MANAGER'],
      departmentIds: [],
      spaceIds: [HANDBOOK],
      spaceHandovers: [{ spaceId: HR_SPACE, recipientId: id(3) }],
    });
    expect(after.managedSpaces.map((space) => space.spaceId)).toEqual([HANDBOOK]);
    expect((await getUserDetail(id(3))).managedSpaces.map((space) => space.spaceId)).toEqual([
      IT_SPACE,
      HR_SPACE,
    ]);
    expect(store.spaceHistory).toContainEqual({
      spaceId: HR_SPACE,
      previousUserId: id(7),
      recipientId: id(3),
    });
  });

  it('AC-007.3 rejects missing, duplicate and extra responsibility choices without role or ownership changes', async () => {
    const before = await getUserDetail(id(7));
    const owned = { spaceId: HR_SPACE, recipientId: id(3) };
    for (const spaceHandovers of [
      [],
      [owned, owned],
      [owned, { spaceId: 'unknown', recipientId: id(3) }],
    ]) {
      await expect(updateUserRoles(id(7), { ...EMPLOYEE, spaceHandovers })).rejects.toMatchObject({
        status: 400,
      });
      expect(await getUserDetail(id(7))).toEqual(before);
    }
    expect(store.spaceHistory).toEqual([]);
  });

  it('AC-007.4 rejects removing own Admin with MSG113 and the last Active Admin with MSG56', async () => {
    await expect(updateUserRoles(id(1), EMPLOYEE)).rejects.toMatchObject({ code: 'MSG113' });
    await updateUserStatus(id(8), { status: 'DEACTIVATED' });
    await expect(updateUserRoles(id(1), EMPLOYEE)).rejects.toMatchObject({ code: 'MSG56' });
    expect((await getUserDetail(id(1))).roles).toContain('ADMIN');
  });

  it('AC-007.13 keeps Ticket Resolver memberships and Project history when an update leaves the derived roles as they are', async () => {
    const before = await getUserDetail(id(4));
    const after = await updateUserRoles(id(4), {
      roles: ['TICKET_RESOLVER', 'ADMIN'],
      departmentIds: [],
      spaceIds: [],
    });
    expect(after.ticketResolverProjectIds).toEqual(before.ticketResolverProjectIds);
    expect(after.projects.map((project) => project.projectId)).toEqual(
      before.projects.map((project) => project.projectId),
    );
  });

  it('AC-007.6 updates /me and next-request API authorization after role grants and removals', async () => {
    await updateUserRoles(id(2), { roles: ['ADMIN'], departmentIds: [], spaceIds: [] });
    setDevUser('employee');
    expect((await getMe()).roles).toEqual(['EMPLOYEE', 'ADMIN']);
    expect((await getUsers()).page.totalElements).toBe(24);
    setDevUser('admin');
    await updateUserRoles(id(2), EMPLOYEE);
    setDevUser('employee');
    expect((await getMe()).roles).toEqual(['EMPLOYEE']);
    await expect(getUsers()).rejects.toMatchObject({ status: 403 });
  });

  it('AC-007.6 keeps explicit assignments authoritative when changed back to initial list values', async () => {
    await updateUserRoles(id(7), {
      roles: ['KNOWLEDGE_MANAGER', 'ADMIN'],
      departmentIds: [],
      spaceIds: [HR_SPACE],
    });
    const original = await getUserDetail(id(7));
    await updateUserRoles(id(7), {
      roles: ['KNOWLEDGE_MANAGER'],
      departmentIds: [IT],
      spaceIds: [HR_SPACE],
    });
    setDevUser('pm-km');
    const session = await getMe();
    expect(session.roles).toEqual(['EMPLOYEE', 'KNOWLEDGE_MANAGER']);
    expect(session.department).toBeNull();
    expect(session.departments).toEqual([]);
    expect(session.managedSpaces.map((space) => space.spaceId)).toEqual(
      original.managedSpaces.map((space) => space.spaceId),
    );
  });

  it('AC-007.6 projects session Departments from current roles and retained memberships (BUG-032)', async () => {
    await updateUserRoles(id(4), { roles: ['TICKET_RESOLVER'], departmentIds: [HR], spaceIds: [] });
    setDevUser('tr');
    const resolver = await getMe();
    expect(resolver.department).toBeNull();
    expect(resolver.departments).toEqual([{ departmentId: IT, name: 'IT' }]);
    setDevUser('admin');
    // The Jira sync, not this request, grants Project Manager and changes Project assignments: the fixtures
    // change directly.
    const lead = store.users.find((item) => item.id === id(4));
    const [managed, member, , archived] = store.projects;
    if (!lead || !managed || !member || !archived) throw new Error('Missing fixture');
    lead.roles = ['EMPLOYEE', 'TICKET_RESOLVER', 'PROJECT_MANAGER'];
    managed.managerId = id(4);
    member.managerId = id(9);
    archived.memberIds = [id(5)];
    await updateUserRoles(id(4), {
      roles: ['TICKET_RESOLVER', 'PROJECT_MANAGER'],
      departmentIds: [IT],
      spaceIds: [],
    });
    setDevUser('tr');
    const leadSession = await getMe();
    expect(leadSession.department).toEqual({ departmentId: IT, name: 'IT' });
    const roleIn = (projectId: string) =>
      leadSession.projects.find((project) => project.projectId === projectId)?.roleInProject;
    expect(roleIn(managed.projectId)).toBe('PROJECT_MANAGER');
    expect(roleIn(member.projectId)).toBe('MEMBER');
    expect(roleIn(archived.projectId)).toBeUndefined();
    setDevUser('admin');
    // The Jira sync, not this request, grants Project Manager: the fixture gets the role directly.
    const manager = store.users.find((item) => item.id === id(2));
    if (!manager) throw new Error('Missing fixture');
    manager.roles = ['EMPLOYEE', 'PROJECT_MANAGER'];
    await updateUserRoles(id(2), { roles: ['PROJECT_MANAGER'], departmentIds: [HR], spaceIds: [] });
    setDevUser('employee');
    const managerSession = await getMe();
    expect(managerSession.department).toEqual({ departmentId: HR, name: 'HR' });
    expect(managerSession.departments).toEqual([{ departmentId: HR, name: 'HR' }]);
    setDevUser('admin');
    const resolver4 = store.users.find((item) => item.id === id(4));
    if (!resolver4) throw new Error('Missing fixture');
    resolver4.roles = ['EMPLOYEE'];
    await updateUserRoles(id(4), { roles: [], departmentIds: [HR], spaceIds: [] });
    setDevUser('tr');
    const employee = await getMe();
    expect(employee.department).toBeNull();
    expect(employee.departments).toEqual([]);
  });

  it('AC-007.7 validates Space hand-overs before committing any role, assignment or history writes', async () => {
    await updateUserRoles(id(5), {
      roles: ['PROJECT_MANAGER', 'KNOWLEDGE_MANAGER'],
      departmentIds: [IT],
      spaceIds: [HANDBOOK],
    });
    const before = await getUserDetail(id(5));
    const body: UpdateUserRolesRequest = {
      roles: ['PROJECT_MANAGER'],
      departmentIds: [IT],
      spaceIds: [],
      spaceHandovers: [{ spaceId: HANDBOOK, recipientId: id(2) }],
    };
    await expect(updateUserRoles(id(5), body)).rejects.toMatchObject({ status: 400 });
    expect(await getUserDetail(id(5))).toEqual(before);
    expect(store.spaceHistory).toEqual([]);
    await updateUserRoles(id(5), {
      ...body,
      spaceHandovers: [{ spaceId: HANDBOOK, recipientId: id(3) }],
    });
    expect((await getUserDetail(id(5))).roles).toEqual(['EMPLOYEE', 'PROJECT_MANAGER']);
    expect(store.spaceHistory).toContainEqual({
      spaceId: HANDBOOK,
      previousUserId: id(5),
      recipientId: id(3),
    });
  });

  it('AC-007.7 rechecks replacement eligibility rather than trusting earlier option responses', async () => {
    const options = await getUserHandoverOptions(id(7));
    expect(options.spaces[0]?.recipients.map((item) => item.id)).toContain(id(15));
    await updateUserStatus(id(15), { status: 'DEACTIVATED' });
    const before = await getUserDetail(id(7));
    await expect(
      updateUserRoles(id(7), {
        ...EMPLOYEE,
        spaceHandovers: [{ spaceId: HR_SPACE, recipientId: id(15) }],
      }),
    ).rejects.toMatchObject({ status: 400 });
    expect(await getUserDetail(id(7))).toEqual(before);
  });

  it('AC-007.7 rejects foreign targets and non-Admin or signed-out actors', async () => {
    await expect(
      updateUserRoles('20000000-0000-4000-8000-000000000099', EMPLOYEE),
    ).rejects.toMatchObject({ status: 404 });
    setDevUser('employee');
    await expect(updateUserRoles(id(4), EMPLOYEE)).rejects.toMatchObject({ status: 403 });
    setDevUser(null);
    await expect(updateUserRoles(id(4), EMPLOYEE)).rejects.toMatchObject({ status: 401 });
  });
});

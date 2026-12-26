import { createUser, getUserCreationOptions, getUserDepartments, getUsers } from '@/shared/api';
import { setDevUser } from '@/shared/auth';
import { HANDBOOK_SPACE_ID, IT_SPACE_ID } from './data';
import { applyHandover } from './handover';
import { actorAccountId, store } from './state';

describe('Workspace user mock contracts', () => {
  beforeEach(() => setDevUser('admin'));

  it('AC-005.2 rejects unknown JSON, invalid roles and invalid Space identifiers without mutation', async () => {
    const invalid: unknown[] = [
      undefined,
      null,
      [],
      { email: 42, roles: [] },
      { email: 'new@company.example', roles: ['OWNER'] },
      { email: 'new@company.example', roles: 'ADMIN' },
      { email: 'new@company.example', roles: ['KNOWLEDGE_MANAGER'], spaceIds: ['3'] },
      { email: 'new@company.example', roles: ['KNOWLEDGE_MANAGER'], spaceIds: [-1] },
      { email: 'new@company.example', roles: ['KNOWLEDGE_MANAGER'], spaceIds: [1.5] },
    ];
    for (const body of invalid) {
      // Exercise untyped JavaScript callers at the JSON boundary without asserting a request type.
      await expect(Reflect.apply(createUser, undefined, [body])).rejects.toMatchObject({
        status: 400,
      });
    }
    expect((await getUsers()).page.totalElements).toBe(24);
  });

  it('AC-005.4 creates an Active account with Employee retained and a nullable full name (BUG-020)', async () => {
    const created = await createUser({ email: 'new@company.example', roles: ['ADMIN'] });
    expect(created.id).toMatch(
      /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i,
    );
    expect(created).toMatchObject({
      email: 'new@company.example',
      fullName: null,
      status: 'ACTIVE',
      roles: ['EMPLOYEE', 'ADMIN'],
      lastSignInAt: null,
      source: 'T_SOLVE',
      deactivationReason: null,
      handoverOpen: false,
    });
    expect((await getUsers({ q: created.email })).content).toEqual([created]);
  });

  it.each([
    ['', 'MSG01'],
    ['malformed', 'MSG03'],
    [`${'a'.repeat(90)}@company.example`, 'MSG02'],
    ['outside@example.org', 'MSG03'],
    ['USER1@company.example', 'MSG11'],
    ['user11@company.example', 'MSG111'],
  ])('AC-005.3 AC-005.8 rejects email %s with %s atomically', async (email, code) => {
    await expect(createUser({ email, roles: [] })).rejects.toMatchObject({
      code,
      fieldErrors: [{ field: 'email', code }],
    });
    expect((await getUsers()).page.totalElements).toBe(24);
  });

  it('AC-005.5 AC-005.12 rejects a foreign Department and the Project Manager and Ticket Resolver roles, accepts a missing Department', async () => {
    await expect(
      createUser({
        email: 'foreign.dept@company.example',
        roles: [],
        departmentIds: ['00000000-0000-4000-8000-000000000999'],
      }),
    ).rejects.toMatchObject({ code: 'MSG01', fieldErrors: [{ field: 'departmentIds' }] });
    for (const role of ['PROJECT_MANAGER', 'TICKET_RESOLVER'] as const) {
      await expect(
        createUser({ email: 'pm@company.example', roles: [role], departmentIds: [] }),
      ).rejects.toMatchObject({ code: 'MSG01', fieldErrors: [{ field: 'roles' }] });
    }
    expect((await getUsers()).page.totalElements).toBe(24);
    expect((await createUser({ email: 'no.dept@company.example', roles: [] })).departments).toEqual(
      [],
    );
  });

  it('AC-005.6 uses Workspace options and enforces three Knowledge Managers per Space atomically', async () => {
    const options = await getUserCreationOptions();
    expect(options.companyDomain).toBe('company.example');
    expect(options.spaces.map((space) => space.name)).toEqual([
      'IT Knowledge',
      'HR Knowledge',
      'Engineering Handbook',
    ]);
    await expect(
      createUser({ email: 'km@company.example', roles: ['KNOWLEDGE_MANAGER'], spaceIds: [] }),
    ).rejects.toMatchObject({ code: 'MSG01', fieldErrors: [{ field: 'spaceIds' }] });
    await expect(
      createUser({
        email: 'km@company.example',
        roles: ['KNOWLEDGE_MANAGER'],
        spaceIds: ['00000000-0000-4000-8000-000000000999'],
      }),
    ).rejects.toMatchObject({ code: 'MSG01' });
    for (const email of ['km1', 'km2']) {
      await createUser({
        email: `${email}@company.example`,
        roles: ['KNOWLEDGE_MANAGER'],
        spaceIds: [IT_SPACE_ID],
      });
    }
    await expect(
      createUser({
        email: 'fourth@company.example',
        roles: ['KNOWLEDGE_MANAGER'],
        spaceIds: [HANDBOOK_SPACE_ID, IT_SPACE_ID],
      }),
    ).rejects.toMatchObject({
      status: 409,
      code: 'MSG117',
      params: { space_name: 'IT Knowledge' },
      fieldErrors: [{ field: 'spaceIds', code: 'MSG117' }],
    });
    expect((await getUsers()).page.totalElements).toBe(26);
  });

  it('AC-005.7 rejects duplicate pending submissions without creating two accounts', async () => {
    const results = await Promise.allSettled([
      createUser({ email: 'once@company.example', roles: [] }),
      createUser({ email: 'once@company.example', roles: [] }),
    ]);
    expect(results.filter((result) => result.status === 'fulfilled')).toHaveLength(1);
    expect((await getUsers({ q: 'once@company.example' })).page.totalElements).toBe(1);
  });

  it('AC-004.7 AC-005.1 denies listing, account creation and options to non-Admins and signed-out callers', async () => {
    setDevUser('employee');
    await expect(createUser({ email: 'blocked@company.example', roles: [] })).rejects.toMatchObject(
      { status: 403 },
    );
    await expect(getUserCreationOptions()).rejects.toMatchObject({ status: 403 });
    await expect(getUsers()).rejects.toMatchObject({ status: 403, code: 'MSG08' });
    await expect(getUserDepartments()).rejects.toMatchObject({ status: 403, code: 'MSG08' });
    setDevUser(null);
    await expect(createUser({ email: 'blocked@company.example', roles: [] })).rejects.toMatchObject(
      { status: 401 },
    );
    await expect(getUserCreationOptions()).rejects.toMatchObject({ status: 401 });
    await expect(getUsers()).rejects.toMatchObject({ status: 401, code: 'MSG07' });
  });

  it('AC-004.1 AC-004.2 excludes the foreign Workspace, applies every filter before pagination and rejects an overlong search', async () => {
    const foreign = await getUsers({ q: 'foreign' });
    expect(foreign.content).toEqual([]);
    expect(foreign.page.totalElements).toBe(0);
    const departments = await getUserDepartments();
    expect(departments.map((department) => department.name)).toEqual(['IT', 'HR']);
    const page = await getUsers({
      q: 'USER',
      role: 'PROJECT_MANAGER',
      status: 'ACTIVE',
      departmentId: '00000000-0000-4000-8000-0000000000d1',
    });
    expect(page.content.length).toBeGreaterThan(0);
    for (const user of page.content) {
      expect(user.roles).toContain('PROJECT_MANAGER');
      expect(user.departments.map((item) => item.departmentId)).toContain(
        '00000000-0000-4000-8000-0000000000d1',
      );
      expect(user.status).toBe('ACTIVE');
    }
    const employees = await getUsers({ role: 'EMPLOYEE' });
    expect(employees.page.totalElements).toBe(6);
    for (const user of employees.content) expect(user.roles).toEqual(['EMPLOYEE']);
    await expect(getUsers({ q: 'x'.repeat(101) })).rejects.toMatchObject({
      status: 400,
      code: 'MSG02',
      params: { field_name: 'Search', max_length: 100 },
    });
  });

  it('AC-004.3 provides stable pages, totals, descending sign-in sorting, an empty overflow page and a safe fallback for inherited sort keys (BUG-011)', async () => {
    const first = await getUsers();
    const last = await getUsers({ page: 1 });
    expect(first.content).toHaveLength(20);
    expect(last.content).toHaveLength(4);
    expect(new Set([...first.content, ...last.content].map((user) => user.id)).size).toBe(24);
    expect(first.page).toEqual({ size: 20, number: 0, totalElements: 24, totalPages: 2 });
    const signedIn = await getUsers({ sort: ['lastSignInAt,desc'] });
    expect(signedIn.content[0]?.id).toBe('10000000-0000-4000-8000-000000000024');
    expect((await getUsers({ page: 2 })).content).toEqual([]);
    for (const key of ['constructor', 'toString', '__proto__', 'unknown']) {
      expect((await getUsers({ sort: [`${key},asc`] })).content).toEqual(first.content);
    }
  });

  // Mock-internal, kept for coverage: no request reaches these guards (every handler checks the actor and the
  // target first), so they are called directly.
  it('keeps the mock helpers safe without a signed-in actor, an existing target or an existing recipient', () => {
    setDevUser(null);
    expect(actorAccountId()).toBeUndefined();
    applyHandover('missing', [{ spaceId: IT_SPACE_ID, recipientId: 'missing' }]);
    expect(store.spaceHistory).toEqual([]);
    // A recipient who already holds the Space keeps a single entry (the options never offer such a Space).
    const target = store.users[2];
    const recipient = store.users[6];
    if (!target || !recipient) throw new Error('Missing fixture');
    applyHandover(target.id, [{ spaceId: HANDBOOK_SPACE_ID, recipientId: 'missing' }]);
    expect(store.spaceHistory).toEqual([]);
    recipient.spaceIds = [IT_SPACE_ID];
    applyHandover(target.id, [{ spaceId: IT_SPACE_ID, recipientId: recipient.id }]);
    expect(recipient.spaceIds).toEqual([IT_SPACE_ID]);
    expect(target.spaceIds).toEqual([]);
  });
});

import { delay, http, HttpResponse, type HttpHandler } from 'msw';
import {
  getMe,
  isApiError,
  type CurrentUser,
  type DepartmentRef,
  type JiraProject,
  type JiraProjectList,
  type Project,
  type ProjectConnectionTest,
  type ProjectList,
  type ProjectManagerRef,
  type ProjectRow,
  type TrackerStatus,
  type JiraProjectRoleResponse,
  type JiraRolePeopleResponse,
  type JiraRolePersonResponse,
  type MemberCandidateResponse,
  type ProjectMemberResponse,
  type ProjectSummaryResponse,
} from '@/shared/api';
import { MOCK_DELAY_MS, problem } from '@/shared/api/mocks';
import { initialMembers, JIRA_ROLE_PEOPLE, JIRA_ROLES, PROJECTS, TICKET_RESOLVERS } from './data';

/**
 * MSW mock handlers of the "jira-integration" feature (guideline 10 §5): the Projects of screen 3.1 and the
 * Add project popup's connection test and Save, with the backend's checks in its order (spec STORY-004–007).
 */

/** Public ids of the seeded Projects. */
export const MOCK_PROJECT_IDS = {
  OPS: '00000000-0000-4000-8000-0000000003a1',
  OLD: '00000000-0000-4000-8000-0000000003a2',
  SUP: '00000000-0000-4000-8000-0000000003a3',
} as const;

/** Every mock Project Manager belongs to this Department. */
const OWN: DepartmentRef = {
  departmentId: '00000000-0000-4000-8000-0000000003d1',
  name: 'IT Operations',
};
const SUPPORT: DepartmentRef = {
  departmentId: '00000000-0000-4000-8000-0000000003d2',
  name: 'Customer Support',
};
/** The "pm" fixture user (src/mocks/session.ts), so the default mock user reconnects OLD as its previous PM. */
const QUAN: ProjectManagerRef = {
  userId: '00000000-0000-4000-8000-000000000003',
  fullName: 'Đỗ Minh Quân',
};

/** Every mock Jira project has these statuses: two Done-category and two other choices. */
const JIRA_STATUSES: TrackerStatus[] = [
  { id: '10000', name: 'To Do', done: false },
  { id: '10001', name: 'In Progress', done: false },
  { id: '10002', name: 'Done', done: true },
  { id: '10003', name: 'Closed', done: true },
];
/** The key mock Jira does not find, or the service account cannot browse (MSG48). */
const MISSING_KEY = 'MISSING';
/** The Jira site's projects the Jira App can see, by key (STORY-012); MISSING fails its connection test. */
export const MOCK_JIRA_PROJECTS: readonly { key: string; name: string }[] = [
  { key: 'HR', name: 'People requests' },
  { key: MISSING_KEY, name: 'Archived board' },
  { key: 'NEW', name: 'New intake' },
  { key: 'OLD', name: 'Legacy support' },
  { key: 'OPS', name: 'Operations' },
  { key: 'SUP', name: 'Customer support' },
];
const KEY_FORMAT = /^[A-Z][A-Z0-9_]*$/;
const MAX_KEY_LENGTH = 20;
const MAX_REVIEW_RANGE = 2_147_483_647;

type MockProject = Omit<ProjectRow, 'projectManager'> & {
  department: DepartmentRef;
  projectManager: ProjectManagerRef | null;
  doneStatusIds: string[];
  reviewRange: number | null;
};

/** Fresh objects on every call, so a reset never shares state with an earlier test. */
function seedProjects(): MockProject[] {
  return [
    {
      projectId: MOCK_PROJECT_IDS.OPS,
      jiraProjectKey: 'OPS',
      department: OWN,
      projectManager: QUAN,
      memberCount: 3,
      status: 'ACTIVE',
      doneStatusIds: ['10002'],
      reviewRange: 3,
    },
    {
      // Removed: its stored '99999' is no longer in Jira, so the prefill keeps only '10003'.
      projectId: MOCK_PROJECT_IDS.OLD,
      jiraProjectKey: 'OLD',
      department: OWN,
      projectManager: QUAN,
      memberCount: 2,
      status: 'REMOVED',
      doneStatusIds: ['10003', '99999'],
      reviewRange: 7,
    },
    {
      projectId: MOCK_PROJECT_IDS.SUP,
      jiraProjectKey: 'SUP',
      department: SUPPORT,
      projectManager: { userId: '00000000-0000-4000-8000-0000000003f1', fullName: 'Lê Văn Hùng' },
      memberCount: 4,
      status: 'ACTIVE',
      doneStatusIds: ['10002'],
      reviewRange: 5,
    },
  ];
}

let members = initialMembers();

/** Full name ascending ignoring case, without a full name last (spec AC-001.2, AC-002.1). */
function byName(a: { fullName: string | null }, b: { fullName: string | null }): number {
  if (a.fullName === null || b.fullName === null) return a.fullName === null ? 1 : -1;
  return a.fullName.localeCompare(b.fullName, 'en', { sensitivity: 'base' });
}

function sorted(list: ProjectMemberResponse[]): ProjectMemberResponse[] {
  const manager = list.filter((member) => member.role === 'PROJECT_MANAGER');
  return [...manager, ...list.filter((member) => member.role === 'MEMBER').sort(byName)];
}

/** Unknown Project → 404 MSG04, like the backend (AC-001.4). */
const notFound = () => problem(404, 'MSG04');

const store = { projects: seedProjects(), created: 0 };

/** Restores this feature's mock data to its starting state — called after every test (src/test/setup.ts). */
export function resetMockData(): void {
  store.projects = seedProjects();
  store.created = 0;
  members = initialMembers();
}

type Refusal = ReturnType<typeof problem>;

async function projectManager(): Promise<CurrentUser | Refusal> {
  try {
    const user = await getMe();
    return user.roles.includes('PROJECT_MANAGER') ? user : problem(403, 'MSG08');
  } catch (error) {
    return isApiError(error) ? problem(error.status, error.code) : problem(401, 'MSG07');
  }
}

async function readBody(request: Request): Promise<Record<string, unknown> | null> {
  try {
    const body: unknown = await request.json();
    return body !== null && typeof body === 'object' && !Array.isArray(body)
      ? (body as Record<string, unknown>)
      : null;
  } catch {
    return null;
  }
}

function fieldError(
  status: number,
  field: string,
  code: 'MSG01' | 'MSG02' | 'MSG44' | 'MSG49',
  params = {},
) {
  return problem(status, code, { params, fieldErrors: [{ field, code, params }] });
}

/** Checks the key like the backend (AC-004.2–AC-004.7) and answers the normalised key or a refusal. */
function checkKey(raw: unknown, user: CurrentUser): { key: string; held?: MockProject } | Refusal {
  const params = { field_name: 'jiraProjectKey' };
  if (typeof raw !== 'string' || raw.trim() === '')
    return fieldError(400, 'jiraProjectKey', 'MSG01', params);
  if (raw.length > MAX_KEY_LENGTH) {
    return fieldError(400, 'jiraProjectKey', 'MSG02', { ...params, max_length: MAX_KEY_LENGTH });
  }
  const key = raw.trim().toUpperCase();
  if (!KEY_FORMAT.test(key)) return problem(409, 'MSG48', { params: { tracker_name: 'Jira' } });
  const held = store.projects.find((p) => p.jiraProjectKey === key);
  if (!held) return { key };
  const otherManager = held.projectManager !== null && held.projectManager.userId !== user.user.id;
  if (
    held.status === 'ACTIVE' ||
    held.department.departmentId !== OWN.departmentId ||
    otherManager
  ) {
    return fieldError(409, 'jiraProjectKey', 'MSG49', {
      tracker_name: 'Jira',
      department_name: held.department.name,
    });
  }
  return { key, held };
}

const doneDefaults = () => JIRA_STATUSES.filter((s) => s.done).map((s) => s.id);
const inJira = (id: string) => JIRA_STATUSES.some((s) => s.id === id);

function toRow({
  projectId,
  jiraProjectKey,
  projectManager,
  memberCount,
  status,
}: MockProject): ProjectRow {
  return { projectId, jiraProjectKey, projectManager, memberCount, status };
}

/** Checks the Save settings (AC-005.4–AC-005.7, AC-005.16) and answers the unique ids and the range. */
function checkSettings(body: Record<string, unknown>): { ids: string[]; range: number } | Refusal {
  const { doneStatusIds: ids, reviewRange: range } = body;
  if (ids !== undefined && ids !== null && !Array.isArray(ids)) return problem(400, 'MSG06');
  if (range !== undefined && range !== null && typeof range !== 'number')
    return problem(400, 'MSG06');
  const statusesParams = { field_name: 'doneStatusIds' };
  if (!Array.isArray(ids) || ids.length === 0)
    return fieldError(400, 'doneStatusIds', 'MSG01', statusesParams);
  if (typeof range !== 'number')
    return fieldError(400, 'reviewRange', 'MSG01', { field_name: 'reviewRange' });
  if (!Number.isInteger(range) || range < 1 || range > MAX_REVIEW_RANGE) {
    return fieldError(400, 'reviewRange', 'MSG44');
  }
  if (!ids.every((id): id is string => typeof id === 'string' && id.trim() !== '')) {
    return fieldError(400, 'doneStatusIds', 'MSG01', statusesParams);
  }
  return { ids: [...new Set(ids)], range };
}

const projectHandlers: HttpHandler[] = [
  // Before '/api/v1/projects/:projectId', which would also match this path.
  http.get('*/api/v1/projects/jira-projects', async () => {
    await delay(MOCK_DELAY_MS);
    const user = await projectManager();
    if (user instanceof Response) return user;
    // AC-012.2: own Active → THIS_DEPARTMENT, own Removed → REMOVED, any other holder → LINKED.
    const projects = MOCK_JIRA_PROJECTS.map(({ key, name }): JiraProject => {
      const held = store.projects.find((p) => p.jiraProjectKey === key);
      const own = held?.department.departmentId === OWN.departmentId;
      const link = !held
        ? 'AVAILABLE'
        : own && held.status === 'ACTIVE'
          ? 'THIS_DEPARTMENT'
          : own
            ? 'REMOVED'
            : 'LINKED';
      return { jiraProjectKey: key, name, link };
    });
    return HttpResponse.json<JiraProjectList>({ projects });
  }),

  http.get('*/api/v1/projects', async () => {
    await delay(MOCK_DELAY_MS);
    const user = await projectManager();
    if (user instanceof Response) return user;
    const own = store.projects
      .filter((p) => p.department.departmentId === OWN.departmentId)
      .sort((a, b) => (a.jiraProjectKey < b.jiraProjectKey ? -1 : 1));
    return HttpResponse.json<ProjectList>({ department: OWN, projects: own.map(toRow) });
  }),

  http.post('*/api/v1/projects/connection-test', async ({ request }) => {
    await delay(MOCK_DELAY_MS);
    const user = await projectManager();
    if (user instanceof Response) return user;
    const body = await readBody(request);
    if (!body) return problem(400, 'MSG06');
    const checked = checkKey(body.jiraProjectKey, user);
    if (checked instanceof Response) return checked;
    if (checked.key === MISSING_KEY)
      return problem(409, 'MSG48', { params: { tracker_name: 'Jira' } });
    const { key, held } = checked;
    const kept = held?.doneStatusIds.filter(inJira) ?? [];
    return HttpResponse.json<ProjectConnectionTest>({
      jiraProjectKey: key,
      statuses: JIRA_STATUSES,
      reconnect: held !== undefined,
      ...(held && { projectId: held.projectId }),
      doneStatusIds: kept.length > 0 ? kept : doneDefaults(),
      reviewRange: held?.reviewRange ?? 3,
    });
  }),

  http.post('*/api/v1/projects', async ({ request }) => {
    await delay(MOCK_DELAY_MS);
    const user = await projectManager();
    if (user instanceof Response) return user;
    const body = await readBody(request);
    if (!body) return problem(400, 'MSG06');
    const settings = checkSettings(body);
    if (settings instanceof Response) return settings;
    const checked = checkKey(body.jiraProjectKey, user);
    if (checked instanceof Response) return checked;
    if (checked.key === MISSING_KEY)
      return problem(409, 'MSG48', { params: { tracker_name: 'Jira' } });
    if (!settings.ids.every(inJira)) {
      return fieldError(400, 'doneStatusIds', 'MSG01', { field_name: 'doneStatusIds' });
    }
    const { key, held } = checked;
    const saved = {
      jiraProjectKey: key,
      status: 'ACTIVE' as const,
      doneStatusIds: settings.ids,
      reviewRange: settings.range,
    };
    const caller = { userId: user.user.id, fullName: user.user.fullName };
    let projectId: string;
    if (held) {
      // Reconnect (AC-006.1–AC-006.4): same id and members; a Project without a manager gets the caller.
      projectId = held.projectId;
      if (held.projectManager === null) held.memberCount += 1;
      Object.assign(held, saved, { projectManager: caller });
    } else {
      projectId = `00000000-0000-4000-8000-${String(0x400 + store.created).padStart(12, '0')}`;
      store.created += 1;
      store.projects.push({
        projectId,
        department: OWN,
        projectManager: caller,
        memberCount: 1,
        ...saved,
      });
    }
    return HttpResponse.json<Project>(
      { projectId, departmentId: OWN.departmentId, ...saved },
      { status: held ? 200 : 201 },
    );
  }),
];

const memberHandlers: HttpHandler[] = [
  http.get<{ projectId: string }>('*/api/v1/projects/:projectId', async ({ params }) => {
    await delay(MOCK_DELAY_MS);
    const project = PROJECTS.find((item) => item.id === params.projectId);
    if (!project) return notFound();
    return HttpResponse.json<ProjectSummaryResponse>(project);
  }),
  http.get<{ projectId: string }>('*/api/v1/projects/:projectId/members', async ({ params }) => {
    await delay(MOCK_DELAY_MS);
    const list = members[params.projectId];
    if (!list) return notFound();
    return HttpResponse.json<ProjectMemberResponse[]>(sorted(list));
  }),
  http.get<{ projectId: string }>('*/api/v1/projects/:projectId/jira-roles', async ({ params }) => {
    await delay(MOCK_DELAY_MS);
    if (!members[params.projectId]) return notFound();
    return HttpResponse.json<JiraProjectRoleResponse[]>(JIRA_ROLES);
  }),
  http.get<{ projectId: string; roleId: string }>(
    '*/api/v1/projects/:projectId/jira-roles/:roleId/people',
    async ({ params }) => {
      await delay(MOCK_DELAY_MS);
      const list = members[params.projectId];
      if (!list) return notFound();
      const role = JIRA_ROLE_PEOPLE[Number(params.roleId)];
      if (!role) return problem(503, 'MSG06');
      // Same status order as the backend (design KAN-367): not linked, member, not Active, not a Ticket Resolver.
      const people = role.people.map((person): JiraRolePersonResponse => {
        const base = { jiraAccountId: person.jiraAccountId, displayName: person.displayName };
        if (person.userId === null) return { ...base, status: 'NOT_LINKED' };
        if (list.some((member) => member.userId === person.userId))
          return { ...base, status: 'ALREADY_MEMBER' };
        const account = TICKET_RESOLVERS.find((candidate) => candidate.userId === person.userId);
        if (!account) return { ...base, status: 'NOT_TICKET_RESOLVER' };
        return { ...base, status: 'ADDABLE', ...account };
      });
      people.sort((a, b) =>
        a.displayName.localeCompare(b.displayName, 'en', { sensitivity: 'base' }),
      );
      return HttpResponse.json<JiraRolePeopleResponse>({ people, groups: role.groups });
    },
  ),
  http.get<{ projectId: string }>(
    '*/api/v1/projects/:projectId/member-candidates',
    async ({ params, request }) => {
      await delay(MOCK_DELAY_MS);
      const list = members[params.projectId];
      if (!list) return notFound();
      const q = (new URL(request.url).searchParams.get('q') ?? '').trim().toLowerCase();
      if (q.length > 100) return problem(400, 'MSG06');
      const candidates = TICKET_RESOLVERS.filter(
        (account) =>
          !list.some((member) => member.userId === account.userId) &&
          [account.fullName ?? '', account.email].some((text) => text.toLowerCase().includes(q)),
      );
      return HttpResponse.json<MemberCandidateResponse[]>(candidates.sort(byName).slice(0, 20));
    },
  ),
  http.post<{ projectId: string }>(
    '*/api/v1/projects/:projectId/members',
    async ({ params, request }) => {
      await delay(MOCK_DELAY_MS);
      const list = members[params.projectId];
      const project = PROJECTS.find((item) => item.id === params.projectId);
      if (!list || !project) return notFound();
      const input: unknown = await request.json().catch(() => null);
      const userIds =
        typeof input === 'object' && input !== null && 'userIds' in input ? input.userIds : null;
      if (
        !Array.isArray(userIds) ||
        userIds.length < 1 ||
        userIds.length > 50 ||
        new Set(userIds).size !== userIds.length
      )
        return problem(400, 'MSG06');
      if (project.status === 'REMOVED') return problem(409, 'MSG06');
      const accounts = userIds.map((id) =>
        TICKET_RESOLVERS.find(
          (account) =>
            account.userId === id && !list.some((member) => member.userId === account.userId),
        ),
      );
      if (accounts.some((account) => account === undefined)) return problem(409, 'MSG06');
      const dateAdded = new Date().toISOString();
      const added = accounts.flatMap((account) =>
        account ? [{ ...account, role: 'MEMBER' as const, dateAdded }] : [],
      );
      const updated = sorted([...list, ...added]);
      members = { ...members, [params.projectId]: updated };
      return HttpResponse.json<ProjectMemberResponse[]>(updated, { status: 201 });
    },
  ),
  http.delete<{ projectId: string; userId: string }>(
    '*/api/v1/projects/:projectId/members/:userId',
    async ({ params }) => {
      await delay(MOCK_DELAY_MS);
      const list = members[params.projectId];
      const project = PROJECTS.find((item) => item.id === params.projectId);
      if (!list || !project) return notFound();
      // Removed Project, the Project Manager's row or not a member → 409, like the backend (AC-003.3, AC-003.4).
      const isMember = list.some(
        (member) => member.userId === params.userId && member.role === 'MEMBER',
      );
      if (project.status === 'REMOVED' || !isMember) return problem(409, 'MSG06');
      const updated = sorted(list.filter((member) => member.userId !== params.userId));
      members = { ...members, [params.projectId]: updated };
      return HttpResponse.json<ProjectMemberResponse[]>(updated);
    },
  ),
];

export const handlers: HttpHandler[] = [...projectHandlers, ...memberHandlers];

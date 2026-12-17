import { delay, http, HttpResponse, type HttpHandler } from 'msw';
import {
  getMe,
  isApiError,
  type CurrentUser,
  type DepartmentRef,
  type JiraProject,
  type JiraProjectList,
  type JiraProjectRoleResponse,
  type JiraRolePeopleResponse,
  type JiraRolePersonResponse,
  type MemberCandidateResponse,
  type MyProjectRow,
  type Project,
  type ProjectConnectionTest,
  type ProjectManagerRef,
  type ProjectMemberResponse,
  type ProjectRow,
  type ProjectSettings,
  type ProjectSummaryResponse,
  type SiteProjectList,
  type SiteProjectRow,
  type SuggestionAccuracy,
  type TrackerStatus,
} from '@/shared/api';
import { MOCK_DELAY_MS, problem } from '@/shared/api/mocks';
import type { MsgCode, MsgParams } from '@/shared/messages';
import {
  DEFAULT_PROJECT_SETTINGS_DEFAULTS,
  initialMembers,
  initialMyProjects,
  initialProjectSettings,
  initialSiteProjects,
  JIRA_ROLE_PEOPLE,
  JIRA_ROLES,
  MOCK_SUGGESTION_ACCURACY,
  PROJECTS,
  TICKET_RESOLVERS,
} from './data';

/**
 * MSW mock handlers of the "jira-integration" feature (guideline 10 §5):
 * Admin site list / activate / deactivate, PM My Projects, Project Detail, members and settings,
 * plus the retired Add projects / member write mocks kept until Task 26 removes them.
 */

/** Public ids of the seeded Projects. */
export const MOCK_PROJECT_IDS = {
  OPS: '00000000-0000-4000-8000-0000000003a1',
  OLD: '00000000-0000-4000-8000-0000000003a2',
  SUP: '00000000-0000-4000-8000-0000000003a3',
} as const;

const OWN: DepartmentRef = {
  departmentId: '00000000-0000-4000-8000-0000000003d1',
  name: 'IT Operations',
};
const SUPPORT: DepartmentRef = {
  departmentId: '00000000-0000-4000-8000-0000000003d2',
  name: 'Customer Support',
};
const QUAN: ProjectManagerRef = {
  userId: '00000000-0000-4000-8000-000000000003',
  fullName: 'Đỗ Minh Quân',
};

const JIRA_STATUSES: TrackerStatus[] = [
  { id: '10000', name: 'To Do', done: false },
  { id: '10001', name: 'In Progress', done: false },
  { id: '10002', name: 'Done', done: true },
  { id: '10003', name: 'Closed', done: true },
];
const MISSING_KEY = 'MISSING';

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
const ALLOWED_THRESHOLDS = [0.5, 0.55, 0.6, 0.65, 0.7, 0.75, 0.8, 0.85, 0.9, 0.95];

type MockProject = Omit<ProjectRow, 'projectManager'> & {
  department: DepartmentRef;
  projectManager: ProjectManagerRef | null;
  doneStatusIds: string[];
  reviewRange: number | null;
};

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
let siteProjects = initialSiteProjects();
let myProjects = initialMyProjects();
let projectSettings = initialProjectSettings();

function byName(a: { fullName: string | null }, b: { fullName: string | null }): number {
  if (a.fullName === null || b.fullName === null) return a.fullName === null ? 1 : -1;
  return a.fullName.localeCompare(b.fullName, 'en', { sensitivity: 'base' });
}

function sorted(list: ProjectMemberResponse[]): ProjectMemberResponse[] {
  const manager = list.filter((member) => member.role === 'PROJECT_MANAGER');
  return [...manager, ...list.filter((member) => member.role === 'MEMBER').sort(byName)];
}

const notFound = () => problem(404, 'MSG04');

const store = { projects: seedProjects(), created: 0, activated: 0 };

/** Restores this feature's mock data to its starting state — called after every test (src/test/setup.ts). */
export function resetMockData(): void {
  store.projects = seedProjects();
  store.created = 0;
  store.activated = 0;
  members = initialMembers();
  siteProjects = initialSiteProjects();
  myProjects = initialMyProjects();
  projectSettings = initialProjectSettings();
}

type Refusal = ReturnType<typeof problem>;

async function currentUser(): Promise<CurrentUser | Refusal> {
  try {
    return await getMe();
  } catch (error) {
    return isApiError(error) ? problem(error.status, error.code) : problem(401, 'MSG07');
  }
}

async function adminUser(): Promise<CurrentUser | Refusal> {
  const user = await currentUser();
  if (user instanceof Response) return user;
  return user.roles.includes('ADMIN') ? user : problem(403, 'MSG08');
}

async function projectManager(): Promise<CurrentUser | Refusal> {
  const user = await currentUser();
  if (user instanceof Response) return user;
  return user.roles.includes('PROJECT_MANAGER') ? user : problem(403, 'MSG08');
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

function fieldError(status: number, field: string, code: MsgCode, params: MsgParams = {}) {
  return problem(status, code, { params, fieldErrors: [{ field, code, params }] });
}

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

function isRecord(value: unknown): value is Record<string, unknown> {
  return value !== null && typeof value === 'object' && !Array.isArray(value);
}

function hasAtMostTwoDecimals(value: number): boolean {
  return Math.abs(Math.round(value * 100) - value * 100) < 1e-9;
}

function validateProjectSettingsBody(
  projectId: string,
  body: Record<string, unknown>,
): ProjectSettings | Refusal {
  const fieldErrors: { field: string; code: MsgCode; params?: MsgParams }[] = [];
  if (typeof body.assistEnabled !== 'boolean' || !isRecord(body.autoClose)) {
    return problem(400, 'MSG06');
  }
  const autoClose = body.autoClose;
  if (typeof autoClose.enabled !== 'boolean') return problem(400, 'MSG06');

  const rawThreshold = body.confidenceThreshold ?? null;
  let confidenceThreshold: number | null = null;
  if (rawThreshold !== null) {
    if (
      typeof rawThreshold !== 'number' ||
      !ALLOWED_THRESHOLDS.some((t) => Math.abs(t - rawThreshold) < 1e-9)
    ) {
      fieldErrors.push({ field: 'confidenceThreshold', code: 'MSG_NEW_PI_1', params: {} });
    } else {
      confidenceThreshold = Number(rawThreshold.toFixed(2));
    }
  }

  const reminderHours = autoClose.reminderHours;
  const closeHours = autoClose.closeHours;
  const validReminder =
    typeof reminderHours === 'number' &&
    Number.isInteger(reminderHours) &&
    reminderHours >= 2 &&
    reminderHours <= 40;
  const validClose =
    typeof closeHours === 'number' &&
    Number.isInteger(closeHours) &&
    closeHours >= 1 &&
    closeHours <= 40;
  if (!validReminder) {
    fieldErrors.push({ field: 'autoClose.reminderHours', code: 'MSG_NEW_PI_2', params: {} });
  }
  if (!validClose) {
    fieldErrors.push({ field: 'autoClose.closeHours', code: 'MSG_NEW_PI_2', params: {} });
  }
  if (validReminder && validClose && reminderHours + closeHours > 40) {
    fieldErrors.push({ field: 'autoClose.closeHours', code: 'MSG_NEW_PI_2', params: {} });
  }

  const rawResolver = body.defaultResolverId ?? null;
  let defaultResolverId: string | null = null;
  if (rawResolver !== null) {
    const resolverIds = new Set(
      (members[projectId] ?? []).filter((m) => m.role === 'MEMBER').map((m) => m.userId),
    );
    if (typeof rawResolver !== 'string' || !resolverIds.has(rawResolver)) {
      fieldErrors.push({ field: 'defaultResolverId', code: 'MSG_NEW_PI_4', params: {} });
    } else {
      defaultResolverId = rawResolver;
    }
  }

  const rawNeeds = isRecord(body.needsUpdate) ? body.needsUpdate : {};
  const rawHelpful = rawNeeds.helpfulRate ?? null;
  let helpfulRate: number | null = null;
  if (rawHelpful !== null) {
    if (
      typeof rawHelpful !== 'number' ||
      rawHelpful < 0 ||
      rawHelpful > 1 ||
      !hasAtMostTwoDecimals(rawHelpful)
    ) {
      fieldErrors.push({
        field: 'needsUpdate.helpfulRate',
        code: 'MSG_NEW_PI_3',
        params: { field_name: 'helpfulRate', min: '0.00', max: '1.00' },
      });
    } else {
      helpfulRate = Number(rawHelpful.toFixed(2));
    }
  }

  const checkOptInt = (
    raw: unknown,
    field: string,
    fieldName: string,
    min: number,
    max: number,
  ): number | null => {
    if (raw === null || raw === undefined) return null;
    if (typeof raw !== 'number' || !Number.isInteger(raw) || raw < min || raw > max) {
      fieldErrors.push({
        field,
        code: 'MSG_NEW_PI_3',
        params: { field_name: fieldName, min, max },
      });
      return null;
    }
    return raw;
  };

  const minRatings = checkOptInt(
    rawNeeds.minRatings,
    'needsUpdate.minRatings',
    'minRatings',
    1,
    100,
  );
  const wrongMarks = checkOptInt(
    rawNeeds.wrongMarks,
    'needsUpdate.wrongMarks',
    'wrongMarks',
    1,
    100,
  );
  const wrongDays = checkOptInt(rawNeeds.wrongDays, 'needsUpdate.wrongDays', 'wrongDays', 1, 365);

  const rawRange = body.reviewRange;
  let reviewRange = 3;
  if (rawRange === null || rawRange === undefined) {
    fieldErrors.push({
      field: 'reviewRange',
      code: 'MSG01',
      params: { field_name: 'reviewRange' },
    });
  } else if (
    typeof rawRange !== 'number' ||
    !Number.isInteger(rawRange) ||
    rawRange < 1 ||
    rawRange > MAX_REVIEW_RANGE
  ) {
    fieldErrors.push({ field: 'reviewRange', code: 'MSG44', params: {} });
  } else {
    reviewRange = rawRange;
  }

  if (fieldErrors.length > 0) {
    const first = fieldErrors[0];
    return problem(400, first ? first.code : 'MSG06', {
      params: first?.params,
      fieldErrors,
    });
  }

  return {
    assistEnabled: body.assistEnabled,
    confidenceThreshold,
    autoClose: {
      enabled: autoClose.enabled,
      reminderHours: reminderHours as number,
      closeHours: closeHours as number,
    },
    defaultResolverId,
    needsUpdate: { helpfulRate, minRatings, wrongMarks, wrongDays },
    reviewRange,
    defaults: { ...DEFAULT_PROJECT_SETTINGS_DEFAULTS },
  };
}

const siteHandlers: HttpHandler[] = [
  http.get('*/api/v1/projects/site', async () => {
    await delay(MOCK_DELAY_MS);
    const admin = await adminUser();
    if (admin instanceof Response) return admin;
    const ordered = [...siteProjects].sort((a, b) =>
      a.jiraProjectKey < b.jiraProjectKey ? -1 : a.jiraProjectKey > b.jiraProjectKey ? 1 : 0,
    );
    return HttpResponse.json<SiteProjectList>({ projects: ordered });
  }),

  http.post('*/api/v1/projects/activations', async ({ request }) => {
    await delay(MOCK_DELAY_MS);
    const admin = await adminUser();
    if (admin instanceof Response) return admin;
    const body = await readBody(request);
    if (!body) return problem(400, 'MSG06');
    const raw = body.jiraProjectKey;
    if (typeof raw !== 'string' || raw.trim() === '') {
      return fieldError(400, 'jiraProjectKey', 'MSG01', { field_name: 'jiraProjectKey' });
    }
    if (raw.length > MAX_KEY_LENGTH) {
      return fieldError(400, 'jiraProjectKey', 'MSG02', {
        field_name: 'jiraProjectKey',
        max_length: MAX_KEY_LENGTH,
      });
    }
    const key = raw.trim().toUpperCase();
    const row = siteProjects.find((item) => item.jiraProjectKey === key);
    if (!row) return problem(409, 'MSG48', { params: { tracker_name: 'Jira' } });
    if (row.state === 'ACTIVE' || row.state === 'WAITING_TO_COMPLETE') {
      return problem(409, 'MSG_NEW_PI_7');
    }
    if (row.state === 'REMOVED') {
      row.state = 'ACTIVE';
      row.waitingReason = null;
      return HttpResponse.json<SiteProjectRow>(row, { status: 200 });
    }
    const projectId = `00000000-0000-4000-8000-${String(0x500 + store.activated).padStart(12, '0')}`;
    store.activated += 1;
    row.projectId = projectId;
    row.state = 'WAITING_TO_COMPLETE';
    row.waitingReason = { code: 'NO_PROJECT_MANAGER', people: [] };
    return HttpResponse.json<SiteProjectRow>(row, { status: 201 });
  }),

  http.post<{ projectId: string }>(
    '*/api/v1/projects/:projectId/deactivation',
    async ({ params }) => {
      await delay(MOCK_DELAY_MS);
      const admin = await adminUser();
      if (admin instanceof Response) return admin;
      const row = siteProjects.find((item) => item.projectId === params.projectId);
      if (!row) return notFound();
      if (row.state === 'REMOVED') return problem(409, 'MSG06');
      row.state = 'REMOVED';
      row.waitingReason = null;
      return HttpResponse.json<SiteProjectRow>(row, { status: 200 });
    },
  ),
];

const projectHandlers: HttpHandler[] = [
  // Before '/api/v1/projects/:projectId', which would also match these paths.
  http.get('*/api/v1/projects/jira-projects', async () => {
    await delay(MOCK_DELAY_MS);
    const user = await projectManager();
    if (user instanceof Response) return user;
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
    const ordered = [...myProjects].sort((a, b) =>
      a.jiraProjectKey < b.jiraProjectKey ? -1 : a.jiraProjectKey > b.jiraProjectKey ? 1 : 0,
    );
    return HttpResponse.json<MyProjectRow[]>(ordered);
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
      myProjects.push({
        projectId,
        jiraProjectKey: key,
        departmentName: OWN.name,
        projectManagers: [caller.fullName],
        resolverCount: 0,
        status: 'ACTIVE',
        state: 'ACTIVE',
        waitingReason: null,
      });
    }
    return HttpResponse.json<Project>(
      { projectId, departmentId: OWN.departmentId, ...saved },
      { status: held ? 200 : 201 },
    );
  }),
];

const memberHandlers: HttpHandler[] = [
  http.get<{ projectId: string }>('*/api/v1/projects/:projectId/settings', async ({ params }) => {
    await delay(MOCK_DELAY_MS);
    const settings = projectSettings[params.projectId];
    if (!settings) return notFound();
    return HttpResponse.json<ProjectSettings>(settings);
  }),

  http.put<{ projectId: string }>(
    '*/api/v1/projects/:projectId/settings',
    async ({ params, request }) => {
      await delay(MOCK_DELAY_MS);
      const project = PROJECTS.find((item) => item.id === params.projectId);
      if (!project || !projectSettings[params.projectId]) return notFound();
      if (project.status === 'REMOVED') return problem(409, 'MSG06');
      const body = await readBody(request);
      if (!body) return problem(400, 'MSG06');
      const validated = validateProjectSettingsBody(params.projectId, body);
      if (validated instanceof Response) return validated;
      projectSettings = { ...projectSettings, [params.projectId]: validated };
      return HttpResponse.json<ProjectSettings>(validated);
    },
  ),

  http.get<{ projectId: string }>(
    '*/api/v1/projects/:projectId/suggestion-accuracy',
    async ({ params }) => {
      await delay(MOCK_DELAY_MS);
      const accuracy = MOCK_SUGGESTION_ACCURACY[params.projectId] ?? {
        enoughData: false,
        points: [],
      };
      return HttpResponse.json<SuggestionAccuracy>(accuracy);
    },
  ),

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

export const handlers: HttpHandler[] = [...siteHandlers, ...projectHandlers, ...memberHandlers];

import { delay, http, HttpResponse, type HttpHandler } from 'msw';
import {
  getMe,
  isApiError,
  type CurrentUser,
  type MemberCandidateResponse,
  type MembersSource,
  type MyProjectRow,
  type ProjectMemberResponse,
  type ProjectRole,
  type ProjectIssueType,
  type ProjectSettings,
  type ProjectSummaryResponse,
  type SiteProjectList,
  type SiteProjectRow,
  type SuggestionAccuracy,
} from '@/shared/api';
import { MOCK_DELAY_MS, problem } from '@/shared/api/mocks';
import type { MsgCode, MsgParams } from '@/shared/messages';
import {
  CANDIDATES,
  DEFAULT_PROJECT_SETTINGS_DEFAULTS,
  initialMembers,
  initialMyProjects,
  initialProjectSettings,
  MOCK_ISSUE_TYPES,
  initialSiteProjects,
  MOCK_SUGGESTION_ACCURACY,
  PROJECTS,
} from './data';

/**
 * MSW mock handlers of the "jira-integration" feature (guideline 10 §5):
 * Admin site list / activate / deactivate, PM My Projects, Project Detail, members and settings.
 */

const MAX_KEY_LENGTH = 20;
const MAX_REVIEW_RANGE = 2_147_483_647;
const ALLOWED_THRESHOLDS = [0.5, 0.55, 0.6, 0.65, 0.7, 0.75, 0.8, 0.85, 0.9, 0.95];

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

const store: { activated: number; membersSource: MembersSource } = {
  activated: 0,
  membersSource: 'JIRA',
};

/** Who writes the members of every Project (STORY-023); JIRA until a test changes it. */
export function setMembersSource(source: MembersSource): void {
  store.membersSource = source;
}

/** Restores this feature's mock data to its starting state — called after every test (src/test/setup.ts). */
export function resetMockData(): void {
  store.activated = 0;
  store.membersSource = 'JIRA';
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

  const issueTypeIds = Array.isArray(body.issueTypeIds) ? body.issueTypeIds.map(String) : null;
  if (issueTypeIds?.length === 0) {
    fieldErrors.push({
      field: 'issueTypeIds',
      code: 'MSG01',
      params: { field_name: 'issueTypeIds' },
    });
  } else if (issueTypeIds?.some((id) => !MOCK_ISSUE_TYPES.some((type) => type.id === id))) {
    fieldErrors.push({ field: 'issueTypeIds', code: 'MSG_NEW_PI_15', params: {} });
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
    issueTypeIds,
    defaults: { ...DEFAULT_PROJECT_SETTINGS_DEFAULTS },
  };
}

function isProjectRole(value: unknown): value is ProjectRole {
  return value === 'PROJECT_MANAGER' || value === 'MEMBER';
}

/** Not a member yet; a Resolver needs a linked Jira account (AC-023.1, AC-023.2). */
function candidatesOf(projectId: string, role: unknown): MemberCandidateResponse[] {
  const memberIds = new Set((members[projectId] ?? []).map((member) => member.userId));
  return CANDIDATES.filter(
    ({ person, isLinked }) => !memberIds.has(person.userId) && (role !== 'MEMBER' || isLinked),
  ).map(({ person }) => person);
}

/** Who may read candidates or change members of this role (AC-023.3, AC-023.10). */
async function memberChangeRefusal(projectId: string, role: unknown): Promise<Refusal | null> {
  const user = await currentUser();
  if (user instanceof Response) return user;
  if (!PROJECTS.some((item) => item.id === projectId)) return notFound();
  if (!isProjectRole(role)) return problem(400, 'MSG06');
  const mayChange =
    user.roles.includes('ADMIN') || (role === 'MEMBER' && user.roles.includes('PROJECT_MANAGER'));
  return mayChange ? null : problem(403, 'MSG08');
}

/** A Removed Project, or members that come from Jira (AC-023.11, AC-023.12). */
function writeRefusal(projectId: string): Refusal | null {
  if (PROJECTS.find((item) => item.id === projectId)?.status === 'REMOVED') {
    return problem(409, 'MSG06');
  }
  return store.membersSource === 'JIRA' ? problem(409, 'MSG_NEW_PI_13') : null;
}

const siteHandlers: HttpHandler[] = [
  http.get('*/api/v1/projects/site', async () => {
    await delay(MOCK_DELAY_MS);
    const admin = await adminUser();
    if (admin instanceof Response) return admin;
    const ordered = [...siteProjects].sort((a, b) =>
      a.jiraProjectKey < b.jiraProjectKey ? -1 : a.jiraProjectKey > b.jiraProjectKey ? 1 : 0,
    );
    return HttpResponse.json<SiteProjectList>({
      membersSource: store.membersSource,
      projects: ordered,
    });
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
  http.get('*/api/v1/projects', async () => {
    await delay(MOCK_DELAY_MS);
    const user = await projectManager();
    if (user instanceof Response) return user;
    const ordered = [...myProjects].sort((a, b) =>
      a.jiraProjectKey < b.jiraProjectKey ? -1 : a.jiraProjectKey > b.jiraProjectKey ? 1 : 0,
    );
    return HttpResponse.json<MyProjectRow[]>(ordered);
  }),
];

const memberHandlers: HttpHandler[] = [
  http.get<{ projectId: string }>(
    '*/api/v1/projects/:projectId/issue-types',
    async ({ params }) => {
      await delay(MOCK_DELAY_MS);
      if (!projectSettings[params.projectId]) return notFound();
      return HttpResponse.json<ProjectIssueType[]>(MOCK_ISSUE_TYPES);
    },
  ),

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
    return HttpResponse.json<ProjectSummaryResponse>({
      ...project,
      membersSource: store.membersSource,
    });
  }),

  http.get<{ projectId: string }>('*/api/v1/projects/:projectId/members', async ({ params }) => {
    await delay(MOCK_DELAY_MS);
    const list = members[params.projectId];
    if (!list) return notFound();
    return HttpResponse.json<ProjectMemberResponse[]>(sorted(list));
  }),

  http.get<{ projectId: string }>(
    '*/api/v1/projects/:projectId/member-candidates',
    async ({ params, request }) => {
      await delay(MOCK_DELAY_MS);
      const search = new URL(request.url).searchParams;
      const refusal = await memberChangeRefusal(params.projectId, search.get('role'));
      if (refusal) return refusal;
      const q = (search.get('q') ?? '').trim().toLowerCase();
      return HttpResponse.json<MemberCandidateResponse[]>(
        candidatesOf(params.projectId, search.get('role')).filter((person) =>
          `${person.fullName ?? ''}\n${person.email}`.toLowerCase().includes(q),
        ),
      );
    },
  ),

  http.post<{ projectId: string }>(
    '*/api/v1/projects/:projectId/members',
    async ({ params, request }) => {
      await delay(MOCK_DELAY_MS);
      const body = await readBody(request);
      const { role, userIds } = body ?? {};
      if (!isProjectRole(role) || !Array.isArray(userIds) || userIds.length === 0) {
        return problem(400, 'MSG06');
      }
      const refusal =
        (await memberChangeRefusal(params.projectId, role)) ?? writeRefusal(params.projectId);
      if (refusal) return refusal;
      const added = candidatesOf(params.projectId, role).filter((person) =>
        userIds.includes(person.userId),
      );
      if (added.length !== userIds.length) return problem(409, 'MSG06');
      const list = [
        ...(members[params.projectId] ?? []),
        ...added.map((person) => ({ ...person, role, dateAdded: new Date().toISOString() })),
      ];
      members = { ...members, [params.projectId]: list };
      return HttpResponse.json<ProjectMemberResponse[]>(sorted(list), { status: 201 });
    },
  ),

  http.delete<{ projectId: string; userId: string }>(
    '*/api/v1/projects/:projectId/members/:userId',
    async ({ params }) => {
      await delay(MOCK_DELAY_MS);
      const list = members[params.projectId] ?? [];
      const member = list.find((item) => item.userId === params.userId);
      const refusal =
        (await memberChangeRefusal(params.projectId, member?.role ?? 'MEMBER')) ??
        writeRefusal(params.projectId);
      if (refusal) return refusal;
      if (!member) return problem(409, 'MSG06');
      const managers = list.filter((item) => item.role === 'PROJECT_MANAGER');
      if (member.role === 'PROJECT_MANAGER' && managers.length === 1) {
        const project = PROJECTS.find((item) => item.id === params.projectId);
        return problem(409, 'MSG_NEW_PI_12', {
          params: { project_key: project?.jiraProjectKey ?? '' },
        });
      }
      const rest = list.filter((item) => item !== member);
      members = { ...members, [params.projectId]: rest };
      return HttpResponse.json<ProjectMemberResponse[]>(sorted(rest));
    },
  ),
];

export const handlers: HttpHandler[] = [...siteHandlers, ...projectHandlers, ...memberHandlers];

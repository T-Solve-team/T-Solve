import { delay, http, HttpResponse, type HttpHandler } from 'msw';
import {
  getMe,
  IssueAssistClassification,
  IssueAssistDecisionDecision,
  IssueAssistOutcome,
  WrongMarkRequestReason,
  isApiError,
  type CurrentUser,
  type IssueAssistDecision,
  type IssueAssistDetail,
  type IssueAssistPage,
  type IssueAssistTimelineEntry,
  type IssueAssistWrongMark,
  type SuggestionResultDetail,
  type SuggestionResultPage,
  type SuggestionResultProject,
  type SuggestionResultSummary,
  type WrongMarkRequest,
  type ReassignRequest,
} from '@/shared/api';
import { MOCK_DELAY_MS, problem } from '@/shared/api/mocks';
import { getDevUser } from '@/shared/auth';
import { historyDateRange } from '../hooks/history-filters';
import { issueAssistProjects } from '../hooks/issue-assist-filters';
import {
  MOCK_ISSUE_ASSIST,
  MOCK_SUGGESTION_RESULTS,
  MOCK_WORKSPACE,
  PROJECTS,
  type MockSuggestionResult,
} from './data';

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const ANSWERS = new Set(['YES', 'NO', 'NONE']);

/** Use the live /me seam so role and Project changes made in mock mode apply immediately. */
async function projectManager(isDetail = false): Promise<CurrentUser | ReturnType<typeof problem>> {
  const user = await signedInUser();
  if (!isUser(user)) return user;
  if (user.roles.includes('PROJECT_MANAGER')) return user;
  return isDetail ? problem(404, 'MSG04') : problem(403, 'MSG08');
}

async function signedInUser(): Promise<CurrentUser | ReturnType<typeof problem>> {
  if (!getDevUser()) return problem(401, 'MSG07');
  try {
    return await getMe();
  } catch (error) {
    return isApiError(error) ? problem(error.status, error.code) : problem(401, 'MSG07');
  }
}

function isUser(value: CurrentUser | ReturnType<typeof problem>): value is CurrentUser {
  return 'projects' in value;
}

function managedIds(user: CurrentUser): Set<string> {
  return new Set(
    user.projects
      .filter((project) => project.roleInProject === 'PROJECT_MANAGER')
      .map((project) => project.projectId),
  );
}

function summary({
  workspaceId: _workspaceId,
  suggestedSolution: _suggestedSolution,
  wikiSources: _wikiSources,
  ...row
}: MockSuggestionResult): SuggestionResultSummary {
  return row;
}

function detail({
  workspaceId: _workspaceId,
  ...row
}: MockSuggestionResult): SuggestionResultDetail {
  return row;
}

function integer(
  value: string | null,
  fallback: number,
  minimum: number,
  maximum: number,
): number | null {
  if (value === null) return fallback;
  const parsed = Number(value);
  return value.trim() !== '' &&
    Number.isSafeInteger(parsed) &&
    parsed >= minimum &&
    parsed <= maximum
    ? parsed
    : null;
}

type MockIssue = (typeof MOCK_ISSUE_ASSIST)[number];
const duplicatesDecided = new Map<string, IssueAssistTimelineEntry>();
const wrongMarksByIssue = new Map<string, Map<string, IssueAssistWrongMark>>();

function projectIds(user: CurrentUser) {
  return new Set(issueAssistProjects(user.projects, user.roles).map(({ projectId }) => projectId));
}

function visibleIssue(row: MockIssue, user: CurrentUser, projects: Set<string>): boolean {
  return (
    row.workspaceId === MOCK_WORKSPACE &&
    (projects.has(row.summary.project.projectId) ||
      row.reporterEmail.toLowerCase() === user.user.email.toLowerCase())
  );
}

function findIssue(issueKey: unknown) {
  return MOCK_ISSUE_ASSIST.find(
    (row) => row.workspaceId === MOCK_WORKSPACE && row.summary.issueKey === issueKey,
  );
}

function isResolver(user: CurrentUser, row: MockIssue) {
  return (
    user.roles.includes('TICKET_RESOLVER') &&
    user.projects.some(
      ({ projectId, roleInProject }) =>
        projectId === row.summary.project.projectId && roleInProject === 'MEMBER',
    )
  );
}

function issueMarks(row: MockIssue) {
  const { issueKey } = row.summary;
  const marks = wrongMarksByIssue.get(issueKey) ?? new Map(row.wrongMarks);
  wrongMarksByIssue.set(issueKey, marks);
  return marks;
}

/** Stateful Issue Assist and read-only Triage History mocks. */
export const handlers: HttpHandler[] = [
  http.get('*/api/v1/suggestion-results', async ({ request }) => {
    await delay(MOCK_DELAY_MS);
    const user = await projectManager();
    if (!isUser(user)) return user;
    const query = new URL(request.url).searchParams;
    const range = historyDateRange(query.get('from'), query.get('to'));
    if (!range.valid) return problem(400, 'MSG39');
    const start = range.from ? Date.parse(`${range.from}T00:00:00+07:00`) : undefined;
    const end = range.to
      ? Date.parse(`${range.to}T00:00:00+07:00`) + 24 * 60 * 60 * 1000
      : undefined;
    const projectId = query.get('projectId');
    if (projectId !== null && !UUID.test(projectId)) return problem(400, 'MSG06');
    const answer = query.get('answer');
    if (answer !== null && !ANSWERS.has(answer)) return problem(400, 'MSG06');
    const page = integer(query.get('page'), 0, 0, Number.MAX_SAFE_INTEGER);
    const size = integer(query.get('size'), 20, 1, 100);
    if (page === null || size === null) return problem(400, 'MSG06');
    const sort = query.get('sort');
    if (sort !== null && sort !== 'createdAt,desc') return problem(400, 'MSG06');
    const managed = managedIds(user);
    if (projectId !== null && !managed.has(projectId)) return problem(403, 'MSG08');
    const rows = MOCK_SUGGESTION_RESULTS.filter((row) => {
      const timestamp = Date.parse(row.createdAt);
      return (
        row.workspaceId === MOCK_WORKSPACE &&
        managed.has(row.project.projectId) &&
        (projectId === null || row.project.projectId === projectId) &&
        (answer === null ||
          (answer === 'NONE' ? row.reporterAnswer === null : row.reporterAnswer === answer)) &&
        (start === undefined || timestamp >= start) &&
        (end === undefined || timestamp < end)
      );
    }).sort(
      (a, b) =>
        Date.parse(b.createdAt) - Date.parse(a.createdAt) || a.issueKey.localeCompare(b.issueKey),
    );
    return HttpResponse.json<SuggestionResultPage>({
      content: rows.slice(page * size, (page + 1) * size).map(summary),
      page: {
        size,
        number: page,
        totalElements: rows.length,
        totalPages: Math.ceil(rows.length / size),
      },
    });
  }),
  http.get('*/api/v1/suggestion-results/projects', async () => {
    await delay(MOCK_DELAY_MS);
    const user = await projectManager();
    if (!isUser(user)) return user;
    const managed = managedIds(user);
    // The Jira fixture marks ITNET Removed, but /me still includes its membership (BUG-321).
    const projects = user.projects
      .filter(({ projectId }) => managed.has(projectId) && projectId !== PROJECTS.ITNET.projectId)
      .map(({ projectId, jiraProjectKey }) => ({ projectId, key: jiraProjectKey }))
      .sort((a, b) => a.key.localeCompare(b.key));
    return HttpResponse.json<SuggestionResultProject[]>(projects);
  }),
  http.get('*/api/v1/suggestion-results/:issueKey', async ({ params }) => {
    await delay(MOCK_DELAY_MS);
    const user = await projectManager(true);
    if (!isUser(user)) return user;
    const issueKey = params.issueKey;
    const managed = managedIds(user);
    const row = MOCK_SUGGESTION_RESULTS.find(
      (entry) =>
        entry.workspaceId === MOCK_WORKSPACE &&
        entry.issueKey === issueKey &&
        managed.has(entry.project.projectId),
    );
    return row ? HttpResponse.json<SuggestionResultDetail>(detail(row)) : problem(404, 'MSG04');
  }),
  http.get('*/api/v1/issue-assist', async ({ request }) => {
    await delay(MOCK_DELAY_MS);
    const user = await signedInUser();
    if (!isUser(user)) return user;
    const query = new URL(request.url).searchParams;
    const range = historyDateRange(query.get('from'), query.get('to'));
    if (!range.valid) return problem(400, 'MSG39');
    const page = integer(query.get('page'), 0, 0, Number.MAX_SAFE_INTEGER);
    const size = integer(query.get('size'), 20, 1, 100);
    const projectId = query.get('projectId');
    const outcome = query.get('outcome');
    const classification = query.get('classification');
    if (
      page === null ||
      size === null ||
      (projectId !== null && !UUID.test(projectId)) ||
      (outcome !== null && !Object.hasOwn(IssueAssistOutcome, outcome)) ||
      (classification !== null && !Object.hasOwn(IssueAssistClassification, classification))
    )
      return problem(400, 'MSG06');
    const projects = projectIds(user);
    if (projectId !== null && !projects.has(projectId)) return problem(403, 'MSG08');
    const start = range.from ? Date.parse(`${range.from}T00:00:00+07:00`) : -Infinity;
    const end = range.to ? Date.parse(`${range.to}T00:00:00+07:00`) + 86_400_000 : Infinity;
    const results = MOCK_ISSUE_ASSIST.filter((row) => {
      const timestamp = Date.parse(row.summary.createdAt);
      return (
        visibleIssue(row, user, projects) &&
        (projectId === null || row.summary.project.projectId === projectId) &&
        (outcome === null || row.summary.outcome === outcome) &&
        (classification === null || row.summary.classification === classification) &&
        timestamp >= start &&
        timestamp < end
      );
    }).sort(
      (a, b) =>
        Date.parse(b.summary.createdAt) - Date.parse(a.summary.createdAt) ||
        a.summary.issueKey.localeCompare(b.summary.issueKey),
    );
    return HttpResponse.json<IssueAssistPage>({
      content: results.slice(page * size, (page + 1) * size).map((row) => row.summary),
      page: {
        size,
        number: page,
        totalElements: results.length,
        totalPages: Math.ceil(results.length / size),
      },
    });
  }),
  http.get('*/api/v1/issue-assist/:issueKey', async ({ params }) => {
    await delay(MOCK_DELAY_MS);
    const user = await signedInUser();
    if (!isUser(user)) return user;
    const row = findIssue(params.issueKey);
    if (!row || !visibleIssue(row, user, projectIds(user))) return problem(404, 'MSG04');
    const { issueKey } = row.summary;
    const canResolve = isResolver(user, row);
    const decision = duplicatesDecided.get(issueKey);
    const marks = issueMarks(row);
    return HttpResponse.json<IssueAssistDetail>({
      ...row.summary,
      ...row.detail,
      wrongMarks: [...marks.values()],
      timeline: decision ? [...row.detail.timeline, decision] : row.detail.timeline,
      actions: {
        canMarkWrong:
          canResolve &&
          Boolean(row.detail.suggestedSolution) &&
          row.detail.sources.some((source) => source.type === 'TICKET') &&
          !marks.has(user.user.id),
        canDecideDuplicate: canResolve && Boolean(row.detail.possibleDuplicate) && !decision,
      },
    });
  }),
  http.post('*/api/v1/issue-assist/:issueKey/duplicate', async ({ params, request }) => {
    await delay(MOCK_DELAY_MS);
    const user = await signedInUser();
    if (!isUser(user)) return user;
    const data = (await request.json().catch(() => null)) as Partial<IssueAssistDecision> | null;
    if (
      typeof data?.decision !== 'string' ||
      !Object.hasOwn(IssueAssistDecisionDecision, data.decision)
    )
      return problem(400, 'MSG06');
    const row = findIssue(params.issueKey);
    if (!row) return problem(404, 'MSG04');
    if (!isResolver(user, row)) return problem(403, 'MSG08');
    if (!row.detail.possibleDuplicate) return problem(409, 'MSG06');
    const { issueKey } = row.summary;
    if (!duplicatesDecided.has(issueKey)) {
      duplicatesDecided.set(issueKey, {
        type: data.decision === 'CONFIRM' ? 'DUPLICATE_LINKED' : 'DUPLICATE_DISMISSED',
        at: new Date().toISOString(),
        actorName: user.user.fullName,
        reason: null,
        previousResolverName: null,
        resolverName: null,
      });
    }
    return new HttpResponse(null, { status: 204 });
  }),
  // Reassign the Resolver (tracker AC-021.3, AC-021.4): a Project Manager of the issue's Project only.
  http.put('*/api/v1/issue-assist/:issueKey/resolver', async ({ params, request }) => {
    await delay(MOCK_DELAY_MS);
    const user = await signedInUser();
    if (!isUser(user)) return user;
    const data = (await request.json().catch(() => null)) as Partial<ReassignRequest> | null;
    if (!data?.resolverId)
      return problem(400, 'MSG01', {
        fieldErrors: [{ field: 'resolverId', code: 'MSG01', params: { field_name: 'Resolver' } }],
      });
    const row = findIssue(params.issueKey);
    if (!row) return problem(404, 'MSG04');
    const managed = user.projects.some(
      (project) =>
        project.projectId === row.summary.project.projectId &&
        project.roleInProject === 'PROJECT_MANAGER',
    );
    if (!managed) return problem(403, 'MSG08');
    return new HttpResponse(null, { status: 204 });
  }),
  http.post('*/api/v1/issue-assist/:issueKey/wrong-mark', async ({ params, request }) => {
    await delay(MOCK_DELAY_MS);
    const user = await signedInUser();
    if (!isUser(user)) return user;
    const data = (await request.json().catch(() => null)) as Partial<WrongMarkRequest> | null;
    if (typeof data?.reason !== 'string' || !Object.hasOwn(WrongMarkRequestReason, data.reason)) {
      return problem(400, 'MSG01', { params: { field_name: 'Reason' } });
    }
    const text = typeof data.text === 'string' ? data.text.trim() : null;
    if (data.reason === 'OTHER' && !text)
      return problem(400, 'MSG01', { params: { field_name: 'Details' } });
    if (text && text.length > 500)
      return problem(400, 'MSG02', { params: { field_name: 'Details', max_length: 500 } });
    const row = findIssue(params.issueKey);
    if (!row) return problem(404, 'MSG04');
    if (!isResolver(user, row)) return problem(403, 'MSG08');
    const marks = issueMarks(row);
    if (
      !row.detail.suggestedSolution ||
      !row.detail.sources.some((source) => source.type === 'TICKET') ||
      marks.has(user.user.id)
    )
      return problem(409, 'MSG06');
    marks.set(user.user.id, {
      resolverName: user.user.fullName,
      reason: data.reason,
      text,
      markedAt: new Date().toISOString(),
    });
    return new HttpResponse(null, { status: 201 });
  }),
];

export function resetMockData(): void {
  duplicatesDecided.clear();
  wrongMarksByIssue.clear();
}

import { delay, getResponse, http, HttpResponse, type HttpHandler } from 'msw';
import {
  getMe,
  isApiError,
  type CurrentUser,
  type KnowledgeGap,
  type KnowledgeGapDepartment,
  type KnowledgeGapDetail,
  type KnowledgeGapPage,
} from '@/shared/api';
import {
  getAssignKnowledgeGapMockHandler,
  getCloseKnowledgeGapMockHandler,
  getGetKnowledgeGapMockHandler,
  getListKnowledgeGapDepartmentsMockHandler,
  getListKnowledgeGapsMockHandler,
  getRenameKnowledgeGapMockHandler,
  getSearchKnowledgeGapAssigneesMockHandler,
} from '@/shared/api/generated/knowledge-gap/knowledge-gap.msw';
import { MOCK_DELAY_MS, problem } from '@/shared/api/mocks';
import {
  MOCK_ASSIGNEES,
  MOCK_DEPARTMENTS,
  MOCK_LINK_TARGETS,
  todayInWorkspaceZone,
  type MockLinkTarget,
} from './data';
import { knowledgeGapStore, resetKnowledgeGapState } from './state';

export const resetMockData = resetKnowledgeGapState;

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;
const ALLOWED_ROLES = ['PROJECT_MANAGER', 'TICKET_RESOLVER', 'KNOWLEDGE_MANAGER'] as const;

async function actor(): Promise<CurrentUser | ReturnType<typeof problem>> {
  try {
    const user = await getMe();
    if (!ALLOWED_ROLES.some((role) => user.roles.includes(role))) return problem(403, 'MSG08');
    return user;
  } catch (error) {
    return isApiError(error) ? problem(error.status, error.code) : problem(401, 'MSG07');
  }
}

function managedDepartmentIds(user: CurrentUser): Set<string> {
  return new Set(
    user.projects
      .filter((project) => project.roleInProject === 'PROJECT_MANAGER')
      .map((project) => project.departmentId),
  );
}

function canSee(user: CurrentUser, gap: KnowledgeGapDetail): boolean {
  if (user.roles.includes('KNOWLEDGE_MANAGER')) return true;
  if (gap.assignee?.id === user.user.id) return true;
  return gap.department?.id !== null && gap.department?.id !== undefined
    ? managedDepartmentIds(user).has(gap.department.id)
    : false;
}

function canManage(user: CurrentUser, gap: KnowledgeGapDetail): boolean {
  if (user.roles.includes('KNOWLEDGE_MANAGER')) return true;
  if (!user.roles.includes('PROJECT_MANAGER')) return false;
  return gap.department?.id !== null && gap.department?.id !== undefined
    ? managedDepartmentIds(user).has(gap.department.id)
    : false;
}

function canClose(user: CurrentUser, gap: KnowledgeGapDetail): boolean {
  return gap.assignee?.id === user.user.id || canManage(user, gap);
}

function canOpenLink(user: CurrentUser, target: MockLinkTarget): boolean {
  if (target.departmentId === null) return true;
  if (user.roles.includes('KNOWLEDGE_MANAGER')) return true;
  return user.departments.some((department) => department.departmentId === target.departmentId);
}

function isOverdue(gap: KnowledgeGapDetail): boolean {
  return gap.status === 'OPEN' && gap.dueDate !== null && gap.dueDate < todayInWorkspaceZone();
}

function toSummary(gap: KnowledgeGapDetail): KnowledgeGap {
  return {
    id: gap.id,
    title: gap.title,
    department: gap.department ? { ...gap.department } : null,
    status: gap.status,
    reopened: gap.reopened,
    signalCount: gap.signalCount,
    signalCountLast30Days: gap.signalCountLast30Days,
    lastSignalAt: gap.lastSignalAt,
    assignee: gap.assignee ? { ...gap.assignee } : null,
    dueDate: gap.dueDate,
    overdue: isOverdue(gap),
  };
}

function toDetail(gap: KnowledgeGapDetail): KnowledgeGapDetail {
  return {
    ...toSummary(gap),
    createdAt: gap.createdAt,
    examples: gap.examples.slice(0, 5).map((example) => ({ ...example })),
    closedAt: gap.closedAt,
    closedBy: gap.closedBy,
    link: gap.link ? { ...gap.link } : null,
    reopenedAt: gap.reopenedAt,
    previousLink: gap.previousLink ? { ...gap.previousLink } : null,
  };
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return value !== null && typeof value === 'object' && !Array.isArray(value);
}

function isValidIsoDate(value: string): boolean {
  if (!ISO_DATE.test(value)) return false;
  const [year, month, day] = value.split('-').map(Number);
  if (!year || !month || !day) return false;
  const date = new Date(Date.UTC(year, month - 1, day));
  return (
    date.getUTCFullYear() === year && date.getUTCMonth() === month - 1 && date.getUTCDate() === day
  );
}

function parseNonNegativeInt(value: string | null, fallback: number): number | null {
  if (value === null) return fallback;
  if (!/^\d+$/.test(value)) return null;
  const parsed = Number(value);
  return Number.isSafeInteger(parsed) ? parsed : null;
}

function visibleTopic(user: CurrentUser, gapId: string): KnowledgeGapDetail | null {
  if (!UUID.test(gapId)) return null;
  const gap = knowledgeGapStore.gaps.find((item) => item.id === gapId);
  return gap && canSee(user, gap) ? gap : null;
}

async function readJsonBody(request: Request): Promise<Record<string, unknown> | null> {
  try {
    const body: unknown = await request.json();
    return isRecord(body) ? body : null;
  } catch {
    return null;
  }
}

/**
 * MSW mock handlers of the "knowledge-gap" feature (AC-010.10, STORY-003 to STORY-007).
 * Generated factories serialize every successful response; guards supply the contract's error codes.
 */
export const handlers: HttpHandler[] = [
  http.get('*/api/v1/knowledge-gaps', async ({ request }) => {
    await delay(MOCK_DELAY_MS);
    const user = await actor();
    if (user instanceof HttpResponse) return user;

    const params = new URL(request.url).searchParams;
    const status = params.get('status') ?? 'OPEN';
    if (status !== 'OPEN' && status !== 'CLOSED' && status !== 'ALL') {
      return problem(400, 'MSG06');
    }
    const assignedParam = params.get('assignedToMe');
    if (assignedParam !== null && assignedParam !== 'true' && assignedParam !== 'false') {
      return problem(400, 'MSG06');
    }
    const assignedToMe = assignedParam === 'true';

    const departmentId = params.get('departmentId');
    if (departmentId !== null && departmentId !== 'none' && !UUID.test(departmentId)) {
      return problem(400, 'MSG06');
    }

    const page = parseNonNegativeInt(params.get('page'), 0);
    const rawSize = parseNonNegativeInt(params.get('size'), 20);
    if (page === null || rawSize === null || rawSize < 1) {
      return problem(400, 'MSG06');
    }
    const size = Math.min(rawSize, 100);

    const filtered = knowledgeGapStore.gaps
      .filter((gap) => {
        if (!canSee(user, gap)) return false;
        if (status !== 'ALL' && gap.status !== status) return false;
        if (assignedToMe && gap.assignee?.id !== user.user.id) return false;
        if (departmentId === 'none') return gap.department === null;
        if (departmentId !== null) return gap.department?.id === departmentId;
        return true;
      })
      .sort(
        (a, b) =>
          b.signalCountLast30Days - a.signalCountLast30Days ||
          b.lastSignalAt.localeCompare(a.lastSignalAt) ||
          a.id.localeCompare(b.id),
      );

    const body: KnowledgeGapPage = {
      content: filtered.slice(page * size, (page + 1) * size).map(toSummary),
      page: {
        size,
        number: page,
        totalElements: filtered.length,
        totalPages: Math.ceil(filtered.length / size),
      },
    };
    return getResponse([getListKnowledgeGapsMockHandler(body)], request);
  }),

  http.get('*/api/v1/knowledge-gaps/departments', async ({ request }) => {
    await delay(MOCK_DELAY_MS);
    const user = await actor();
    if (user instanceof HttpResponse) return user;

    const byId = new Map<string, KnowledgeGapDepartment>();
    const isKm = user.roles.includes('KNOWLEDGE_MANAGER');
    if (isKm) {
      for (const department of MOCK_DEPARTMENTS) {
        if (department.id) byId.set(department.id, { ...department });
      }
    }
    for (const project of user.projects) {
      if (project.roleInProject === 'PROJECT_MANAGER') {
        byId.set(project.departmentId, { id: project.departmentId, name: project.departmentName });
      }
    }
    for (const gap of knowledgeGapStore.gaps) {
      if (gap.assignee?.id === user.user.id && gap.department?.id) {
        byId.set(gap.department.id, { ...gap.department });
      }
    }

    const result = [...byId.values()].sort((a, b) => a.name.localeCompare(b.name));
    if (isKm) result.push({ id: null, name: 'No Department' });
    return getResponse([getListKnowledgeGapDepartmentsMockHandler(result)], request);
  }),

  http.get('*/api/v1/knowledge-gaps/assignees', async ({ request }) => {
    await delay(MOCK_DELAY_MS);
    const user = await actor();
    if (user instanceof HttpResponse) return user;

    const q = (new URL(request.url).searchParams.get('q') ?? '').trim().toLowerCase();
    const matches = MOCK_ASSIGNEES.filter(
      (assignee) =>
        !q ||
        (assignee.fullName ?? '').toLowerCase().includes(q) ||
        assignee.email.toLowerCase().includes(q),
    )
      .sort((a, b) => (a.fullName ?? a.email).localeCompare(b.fullName ?? b.email))
      .slice(0, 20)
      .map((assignee) => ({ ...assignee }));
    return getResponse([getSearchKnowledgeGapAssigneesMockHandler(matches)], request);
  }),

  http.get<{ gapId: string }>('*/api/v1/knowledge-gaps/:gapId', async ({ params, request }) => {
    await delay(MOCK_DELAY_MS);
    const user = await actor();
    if (user instanceof HttpResponse) return user;

    const gap = visibleTopic(user, params.gapId);
    if (!gap) return problem(404, 'MSG04');
    return getResponse([getGetKnowledgeGapMockHandler(toDetail(gap))], request);
  }),

  http.put<{ gapId: string }>(
    '*/api/v1/knowledge-gaps/:gapId/assignment',
    async ({ params, request }) => {
      await delay(MOCK_DELAY_MS);
      const user = await actor();
      if (user instanceof HttpResponse) return user;

      const body = await readJsonBody(request);
      if (!body) return problem(400, 'MSG06');

      const assigneeId = typeof body.assigneeId === 'string' ? body.assigneeId.trim() : '';
      const dueDate = typeof body.dueDate === 'string' ? body.dueDate.trim() : '';
      if (!assigneeId) {
        return problem(400, 'MSG01', {
          fieldErrors: [{ field: 'assigneeId', code: 'MSG01', params: { field_name: 'Assignee' } }],
        });
      }
      if (!dueDate) {
        return problem(400, 'MSG01', {
          fieldErrors: [{ field: 'dueDate', code: 'MSG01', params: { field_name: 'Due date' } }],
        });
      }
      if (!isValidIsoDate(dueDate)) return problem(400, 'MSG06');

      const gap = visibleTopic(user, params.gapId);
      if (!gap) return problem(404, 'MSG04');
      if (!canManage(user, gap)) return problem(403, 'MSG08');
      if (gap.status === 'CLOSED') return problem(409, 'MSG_NEW_KG_2');
      if (dueDate < todayInWorkspaceZone()) {
        return problem(400, 'MSG_NEW_KG_1', {
          fieldErrors: [{ field: 'dueDate', code: 'MSG_NEW_KG_1' }],
        });
      }

      const assignee = MOCK_ASSIGNEES.find((item) => item.id === assigneeId);
      if (!assignee) return problem(400, 'MSG06');

      gap.assignee = { id: assignee.id, name: assignee.fullName ?? assignee.email };
      gap.dueDate = dueDate;
      gap.overdue = isOverdue(gap);
      return getResponse([getAssignKnowledgeGapMockHandler(toDetail(gap))], request);
    },
  ),

  http.put<{ gapId: string }>(
    '*/api/v1/knowledge-gaps/:gapId/title',
    async ({ params, request }) => {
      await delay(MOCK_DELAY_MS);
      const user = await actor();
      if (user instanceof HttpResponse) return user;

      const body = await readJsonBody(request);
      if (!body) return problem(400, 'MSG06');

      const title = typeof body.title === 'string' ? body.title.trim() : '';
      if (!title) {
        return problem(400, 'MSG01', {
          fieldErrors: [{ field: 'title', code: 'MSG01', params: { field_name: 'Title' } }],
        });
      }
      if ([...title].length > 120) {
        return problem(400, 'MSG02', {
          fieldErrors: [
            { field: 'title', code: 'MSG02', params: { field_name: 'Title', max_length: 120 } },
          ],
        });
      }

      const gap = visibleTopic(user, params.gapId);
      if (!gap) return problem(404, 'MSG04');
      if (!canManage(user, gap)) return problem(403, 'MSG08');

      gap.title = title;
      return getResponse([getRenameKnowledgeGapMockHandler(toDetail(gap))], request);
    },
  ),

  http.post<{ gapId: string }>(
    '*/api/v1/knowledge-gaps/:gapId/close',
    async ({ params, request }) => {
      await delay(MOCK_DELAY_MS);
      const user = await actor();
      if (user instanceof HttpResponse) return user;

      const body = await readJsonBody(request);
      if (!body) return problem(400, 'MSG06');

      const linkType = typeof body.linkType === 'string' ? body.linkType.trim() : '';
      const linkId = typeof body.linkId === 'string' ? body.linkId.trim() : '';
      if (!linkType) {
        return problem(400, 'MSG01', {
          fieldErrors: [{ field: 'linkType', code: 'MSG01', params: { field_name: 'Link type' } }],
        });
      }
      if (linkType !== 'SOLUTION' && linkType !== 'WIKI_PAGE') {
        return problem(400, 'MSG06');
      }
      if (!linkId) {
        return problem(400, 'MSG01', {
          fieldErrors: [{ field: 'linkId', code: 'MSG01', params: { field_name: 'Link' } }],
        });
      }

      const gap = visibleTopic(user, params.gapId);
      if (!gap) return problem(404, 'MSG04');
      if (!canClose(user, gap)) return problem(403, 'MSG08');
      if (gap.status === 'CLOSED') return problem(409, 'MSG_NEW_KG_2');

      const target = MOCK_LINK_TARGETS.find(
        (item) => item.type === linkType && item.id === linkId && canOpenLink(user, item),
      );
      if (!target) return problem(400, 'MSG_NEW_KG_3');

      gap.status = 'CLOSED';
      gap.overdue = false;
      gap.closedAt = new Date().toISOString();
      gap.closedBy = user.user.fullName || user.user.email;
      gap.link = { type: target.type, id: target.id, title: target.title };
      return getResponse([getCloseKnowledgeGapMockHandler(toDetail(gap))], request);
    },
  ),
];

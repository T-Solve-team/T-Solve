import { delay, http, HttpResponse } from 'msw';
import {
  getMe,
  isApiError,
  type CurrentUser,
  type NeedsUpdateAssignee,
  type NeedsUpdateTicketItem,
} from '@/shared/api';
import { MOCK_DELAY_MS, problem } from '@/shared/api/mocks';
import { parseSort } from '@/shared/lib';
import { MAX_REVIEW_SELECTION } from '../review-limits';
import {
  MOCK_DEPARTMENTS,
  MOCK_NEEDS_UPDATE_ASSIGNEES,
  MOCK_PROJECTS,
  REVIEW_WORKSPACE_ID,
  type MockReviewTicket,
} from './data';
import { reviewStore } from './state';

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const VALID_SORT_FIELDS = new Set(['enteredAt', 'sourceTicketId', 'title', 'project']);

async function actor(): Promise<CurrentUser | ReturnType<typeof problem>> {
  try {
    const user = await getMe();
    return user.roles.includes('PROJECT_MANAGER') ? user : problem(403, 'MSG08');
  } catch (error) {
    return isApiError(error) ? problem(error.status, error.code) : problem(401, 'MSG07');
  }
}

function manages(user: CurrentUser, ticket: MockReviewTicket): boolean {
  return (
    ticket.workspaceId === REVIEW_WORKSPACE_ID &&
    user.projects.some(
      (project) =>
        project.projectId === ticket.project.projectId &&
        project.roleInProject === 'PROJECT_MANAGER',
    )
  );
}

function departmentIdOf(projectId: string): string {
  return (
    MOCK_PROJECTS.find((p) => p.projectId === projectId)?.departmentId ??
    MOCK_PROJECTS[0].departmentId
  );
}

function departmentRefOf(projectId: string) {
  const id = departmentIdOf(projectId);
  return MOCK_DEPARTMENTS[id as keyof typeof MOCK_DEPARTMENTS] ?? { departmentId: id, name: 'IT' };
}

function eligibleAssignees(ticket: MockReviewTicket): NeedsUpdateAssignee[] {
  const deptId = departmentIdOf(ticket.project.projectId);
  return MOCK_NEEDS_UPDATE_ASSIGNEES.filter((a) => a.departmentIds.includes(deptId))
    .map(({ id, fullName, email }) => ({ id, fullName, email }))
    .sort((a, b) => (a.fullName ?? a.email).localeCompare(b.fullName ?? b.email));
}

function toNeedsUpdateItem(ticket: MockReviewTicket): NeedsUpdateTicketItem {
  return {
    ticketId: ticket.ticketId,
    sourceTicketId: ticket.sourceTicketId,
    version: ticket.version ?? 1,
    title: ticket.title,
    project: ticket.project,
    department: departmentRefOf(ticket.project.projectId),
    writerName: ticket.authorName,
    enteredNeedsUpdateAt: ticket.enteredNeedsUpdateAt ?? ticket.enteredQueueAt ?? '',
    reportCount: ticket.reportCount ?? 0,
    helpfulRate: ticket.helpfulRate ?? null,
    ratingCount: ticket.ratingCount ?? 0,
    wrongMarkCount: ticket.wrongMarkCount ?? 0,
    assigneeId: ticket.assigneeId ?? null,
    assigneeName: ticket.assigneeName ?? null,
    openVersionStatus: ticket.openVersionStatus ?? null,
  };
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return value !== null && typeof value === 'object' && !Array.isArray(value);
}

function validIds(value: unknown): value is string[] {
  return (
    Array.isArray(value) &&
    value.length > 0 &&
    value.length <= MAX_REVIEW_SELECTION &&
    value.every((id) => typeof id === 'string' && UUID.test(id)) &&
    new Set(value).size === value.length
  );
}

export const needsUpdateHandlers = [
  http.get('*/api/v1/needs-update-tickets', async ({ request }) => {
    await delay(MOCK_DELAY_MS);
    const user = await actor();
    if (user instanceof HttpResponse) return user;

    const url = new URL(request.url);
    const departmentId = url.searchParams.get('departmentId');
    if (departmentId !== null && !UUID.test(departmentId)) return problem(400, 'MSG06');

    const rawPage = url.searchParams.get('page');
    const rawSize = url.searchParams.get('size');
    const page = rawPage === null ? 0 : Number(rawPage);
    const size = rawSize === null ? 20 : Number(rawSize);
    if (
      !Number.isSafeInteger(page) ||
      page < 0 ||
      !Number.isSafeInteger(size) ||
      size < 1 ||
      size > 100
    ) {
      return problem(400, 'MSG06');
    }

    const rawSort = url.searchParams.get('sort');
    const sort = rawSort ? parseSort(rawSort) : { field: 'enteredAt', order: 'asc' as const };
    if (!sort || !VALID_SORT_FIELDS.has(sort.field)) return problem(400, 'MSG06');

    const rows = reviewStore.tickets
      .filter(
        (ticket) =>
          ticket.status === 'NEEDS_UPDATE' &&
          manages(user, ticket) &&
          (!departmentId || departmentIdOf(ticket.project.projectId) === departmentId),
      )
      .map(toNeedsUpdateItem);

    const direction = sort.order === 'asc' ? 1 : -1;
    rows.sort((a, b) => {
      let cmp = 0;
      if (sort.field === 'enteredAt') {
        cmp = Date.parse(a.enteredNeedsUpdateAt) - Date.parse(b.enteredNeedsUpdateAt);
      } else if (sort.field === 'sourceTicketId') {
        cmp = a.sourceTicketId.localeCompare(b.sourceTicketId);
      } else if (sort.field === 'title') {
        cmp = a.title.localeCompare(b.title);
      } else if (sort.field === 'project') {
        cmp = a.project.name.localeCompare(b.project.name);
      }
      return cmp * direction || a.ticketId.localeCompare(b.ticketId);
    });

    return HttpResponse.json({
      content: rows.slice(page * size, (page + 1) * size),
      page: {
        size,
        number: page,
        totalElements: rows.length,
        totalPages: Math.ceil(rows.length / size),
      },
    });
  }),

  http.get('*/api/v1/needs-update-tickets/:ticketId/assignees', async ({ params }) => {
    await delay(MOCK_DELAY_MS);
    const user = await actor();
    if (user instanceof HttpResponse) return user;

    const id = params.ticketId;
    if (typeof id !== 'string' || !UUID.test(id)) return problem(400, 'MSG06');

    const ticket = reviewStore.tickets.find(
      (item) => item.ticketId === id && item.workspaceId === REVIEW_WORKSPACE_ID,
    );
    if (!ticket) return problem(404, 'MSG04');
    if (!manages(user, ticket)) return problem(403, 'MSG08');
    if (ticket.status !== 'NEEDS_UPDATE') return problem(409, 'MSG06');

    return HttpResponse.json<NeedsUpdateAssignee[]>(eligibleAssignees(ticket));
  }),

  http.post('*/api/v1/reviews/assign-update', async ({ request }) => {
    await delay(MOCK_DELAY_MS);
    const user = await actor();
    if (user instanceof HttpResponse) return user;

    let body: unknown;
    try {
      body = await request.json();
    } catch {
      return problem(400, 'MSG06');
    }
    if (
      !isRecord(body) ||
      typeof body.ticketId !== 'string' ||
      !UUID.test(body.ticketId) ||
      typeof body.assigneeId !== 'string' ||
      !UUID.test(body.assigneeId)
    ) {
      return problem(400, 'MSG06');
    }

    const ticket = reviewStore.tickets.find(
      (item) => item.ticketId === body.ticketId && item.workspaceId === REVIEW_WORKSPACE_ID,
    );
    if (!ticket) return problem(404, 'MSG04');
    if (!manages(user, ticket)) return problem(403, 'MSG08');
    if (ticket.status !== 'NEEDS_UPDATE') return problem(409, 'MSG06');

    const assignee = eligibleAssignees(ticket).find((a) => a.id === body.assigneeId);
    if (!assignee) return problem(400, 'MSG06');

    ticket.assigneeId = assignee.id;
    ticket.assigneeName = assignee.fullName || assignee.email;
    return new HttpResponse(null, { status: 204 });
  }),

  http.post('*/api/v1/reviews/still-right', async ({ request }) => {
    await delay(MOCK_DELAY_MS);
    const user = await actor();
    if (user instanceof HttpResponse) return user;

    let body: unknown;
    try {
      body = await request.json();
    } catch {
      return problem(400, 'MSG06');
    }
    if (!isRecord(body) || !validIds(body.ticketIds)) return problem(400, 'MSG06');

    const reason = body.reason;
    const params = { field_name: 'Reason', max_length: 1000 };
    if (typeof reason !== 'string' || reason.trim() === '') {
      return problem(400, 'MSG01', { fieldErrors: [{ field: 'reason', code: 'MSG01', params }] });
    }
    if (reason.length > 1000) {
      return problem(400, 'MSG02', { fieldErrors: [{ field: 'reason', code: 'MSG02', params }] });
    }

    const tickets: MockReviewTicket[] = [];
    for (const id of body.ticketIds) {
      const ticket = reviewStore.tickets.find(
        (item) => item.ticketId === id && item.workspaceId === REVIEW_WORKSPACE_ID,
      );
      if (!ticket) return problem(404, 'MSG04');
      if (!manages(user, ticket)) return problem(403, 'MSG08');
      if (
        ticket.status !== 'NEEDS_UPDATE' ||
        (ticket.openVersionStatus !== null && ticket.openVersionStatus !== undefined)
      ) {
        return problem(409, 'MSG06');
      }
      tickets.push(ticket);
    }

    const timestamp = new Date().toISOString();
    for (const ticket of tickets) {
      reviewStore.history.push({
        decisionId: crypto.randomUUID(),
        ticketId: ticket.ticketId,
        actorId: user.user.id,
        actorName: user.user.fullName || user.user.email,
        action: 'STILL_RIGHT',
        timestamp,
        beforeStatus: 'NEEDS_UPDATE',
        afterStatus: 'PUBLISHED',
        reason,
        comment: null,
      });
      ticket.status = 'PUBLISHED';
    }
    return HttpResponse.json({ count: tickets.length });
  }),

  http.post('*/api/v1/reviews/unpublish', async ({ request }) => {
    await delay(MOCK_DELAY_MS);
    const user = await actor();
    if (user instanceof HttpResponse) return user;

    let body: unknown;
    try {
      body = await request.json();
    } catch {
      return problem(400, 'MSG06');
    }
    if (!isRecord(body) || !validIds(body.ticketIds)) return problem(400, 'MSG06');

    const tickets: MockReviewTicket[] = [];
    for (const id of body.ticketIds) {
      const ticket = reviewStore.tickets.find(
        (item) => item.ticketId === id && item.workspaceId === REVIEW_WORKSPACE_ID,
      );
      if (!ticket) return problem(404, 'MSG04');
      if (!manages(user, ticket)) return problem(403, 'MSG08');
      if (ticket.status !== 'PUBLISHED' && ticket.status !== 'NEEDS_UPDATE') {
        return problem(409, 'MSG06');
      }
      tickets.push(ticket);
    }

    const timestamp = new Date().toISOString();
    for (const ticket of tickets) {
      reviewStore.history.push({
        decisionId: crypto.randomUUID(),
        ticketId: ticket.ticketId,
        actorId: user.user.id,
        actorName: user.user.fullName || user.user.email,
        action: 'UNPUBLISH',
        timestamp,
        beforeStatus: ticket.status,
        afterStatus: 'UNPUBLISHED',
        reason: null,
        comment: null,
      });
      ticket.status = 'UNPUBLISHED';
    }
    return HttpResponse.json({ count: tickets.length });
  }),
];

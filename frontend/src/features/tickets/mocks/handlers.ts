import { delay, http, HttpResponse, type HttpHandler } from 'msw';
import type {
  ReviewTicketDetail,
  TicketDraftRequest,
  TicketStatus,
  TicketVersionSummary,
} from '@/shared/api';
import { MOCK_DELAY_MS, problem } from '@/shared/api/mocks';
import type { MsgCode, MsgParams } from '@/shared/messages';
import { createInitialMockTicketDetails } from './ticket-data';

/** Most characters the five Solution sections may hold together (spec AC-013.x, MSG02). */
const SOLUTION_MAX_LENGTH = 10000;

const OPEN_VERSION_STATUSES: ReadonlySet<TicketStatus> = new Set([
  'DRAFT',
  'PENDING_REVIEW',
  'CHANGES_REQUESTED',
  'EXPIRED',
]);

let mockDetails = buildDetailStore();

function buildDetailStore(): Map<string, ReviewTicketDetail> {
  return new Map(
    createInitialMockTicketDetails().map((detail) => [detail.ticketId, structuredClone(detail)]),
  );
}

function versionsOf(ticket: ReviewTicketDetail): TicketVersionSummary[] {
  return [...mockDetails.values()]
    .filter(
      (item) =>
        item.sourceTicketId === ticket.sourceTicketId &&
        item.project.projectId === ticket.project.projectId,
    )
    .sort((a, b) => (a.version ?? 1) - (b.version ?? 1))
    .map((item) => ({
      ticketId: item.ticketId,
      version: item.version ?? 1,
      status: item.status,
      writer: item.authorName,
      createdAt: '2026-10-01T08:00:00Z',
    }));
}

function withVersions(ticket: ReviewTicketDetail): ReviewTicketDetail {
  return { ...ticket, versions: versionsOf(ticket) };
}

/**
 * MSW mock handlers of the "tickets" feature (guideline 10 §5): Ticket Detail with its versions, and the Update
 * Solution draft flow. The Solutions list and filter-options mocks live in features/search/mocks/ (KAN-503).
 */
export const handlers: HttpHandler[] = [
  http.get('*/api/v1/tickets/:ticketId', async ({ params }) => {
    const id = typeof params.ticketId === 'string' ? params.ticketId : '';
    const detail = mockDetails.get(id);
    if (!detail) return undefined;
    await delay(MOCK_DELAY_MS);
    return HttpResponse.json<ReviewTicketDetail>(withVersions(detail));
  }),
  http.post('*/api/v1/tickets/:ticketId/versions', async ({ params }) => {
    const id = typeof params.ticketId === 'string' ? params.ticketId : '';
    const oldTicket = mockDetails.get(id);
    if (!oldTicket) return undefined;
    await delay(MOCK_DELAY_MS);
    const currentVersion = oldTicket.version ?? 1;
    const hasOpen = versionsOf(oldTicket).some(
      (item) => item.version > currentVersion && OPEN_VERSION_STATUSES.has(item.status),
    );
    if (oldTicket.status !== 'NEEDS_UPDATE' || hasOpen) {
      return problem(409, 'MSG06');
    }
    const draftId = crypto.randomUUID();
    const draft: ReviewTicketDetail = {
      ...structuredClone(oldTicket),
      ticketId: draftId,
      source: 'UPDATE',
      status: 'DRAFT',
      version: currentVersion + 1,
      replacesTicketId: oldTicket.ticketId,
      replacedByTicketId: null,
      reviewDueDate: null,
      lastReviewComment: null,
      useCount: 0,
      canDecide: false,
      evidence: [],
      reports: [],
    };
    oldTicket.status = 'UNPUBLISHED';
    mockDetails.set(draftId, draft);
    return HttpResponse.json({ ticketId: draftId }, { status: 201 });
  }),
  http.put('*/api/v1/tickets/:ticketId/draft', async ({ params, request }) => {
    const id = typeof params.ticketId === 'string' ? params.ticketId : '';
    const draft = mockDetails.get(id);
    if (!draft) return undefined;
    await delay(MOCK_DELAY_MS);
    if (draft.status !== 'DRAFT') return problem(409, 'MSG06');
    const body = (await request.json()) as TicketDraftRequest;
    draft.title = body.title ?? draft.title;
    draft.description = body.description ?? draft.description;
    draft.resolvedDate = body.resolvedDate ?? null;
    draft.solution = {
      symptoms: body.symptoms ?? null,
      rootCause: body.rootCause ?? '',
      resolutionSteps: body.resolutionSteps ?? '',
      workaround: body.workaround ?? null,
      scope: body.scope ?? null,
    };
    return new HttpResponse(null, { status: 204 });
  }),
  http.post('*/api/v1/tickets/:ticketId/submit', async ({ params }) => {
    const id = typeof params.ticketId === 'string' ? params.ticketId : '';
    const draft = mockDetails.get(id);
    if (!draft) return undefined;
    await delay(MOCK_DELAY_MS);
    if (draft.status !== 'DRAFT') return problem(409, 'MSG06');
    const fieldErrors: { field: string; code: MsgCode; params?: MsgParams }[] = [];
    if (!draft.solution.rootCause?.trim()) {
      fieldErrors.push({
        field: 'rootCause',
        code: 'MSG01',
        params: { field_name: 'rootCause' },
      });
    }
    if (!draft.solution.resolutionSteps?.trim()) {
      fieldErrors.push({
        field: 'resolutionSteps',
        code: 'MSG01',
        params: { field_name: 'resolutionSteps' },
      });
    }
    const solutionLength = [
      draft.solution.symptoms,
      draft.solution.rootCause,
      draft.solution.resolutionSteps,
      draft.solution.workaround,
      draft.solution.scope,
    ].reduce((sum, text) => sum + [...(text ?? '')].length, 0);
    if (solutionLength > SOLUTION_MAX_LENGTH) {
      fieldErrors.push({
        field: 'solution',
        code: 'MSG02',
        params: { field_name: 'Solution', max_length: SOLUTION_MAX_LENGTH },
      });
    }
    if (fieldErrors.length > 0) {
      return problem(400, 'MSG01', { fieldErrors });
    }
    draft.status = 'PENDING_REVIEW';
    draft.reviewDueDate = '2026-12-11T00:00:00+07:00';
    return new HttpResponse(null, { status: 204 });
  }),
  http.delete('*/api/v1/tickets/:ticketId/draft', async ({ params }) => {
    const id = typeof params.ticketId === 'string' ? params.ticketId : '';
    const draft = mockDetails.get(id);
    if (!draft) return undefined;
    await delay(MOCK_DELAY_MS);
    if (draft.status !== 'DRAFT') return problem(409, 'MSG06');
    mockDetails.delete(id);
    if (draft.replacesTicketId) {
      const oldTicket = mockDetails.get(draft.replacesTicketId);
      if (oldTicket) oldTicket.status = 'NEEDS_UPDATE';
    }
    return new HttpResponse(null, { status: 204 });
  }),
];

/** Restores this feature's mock data to its starting state — called after every test (src/test/setup.ts). */
export function resetMockData(): void {
  mockDetails = buildDetailStore();
}

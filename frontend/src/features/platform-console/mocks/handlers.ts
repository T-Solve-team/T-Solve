import { delay, http, HttpResponse, type HttpHandler } from 'msw';
import type { OperatorAuditEntryPage } from '@/shared/api';
import { MOCK_DELAY_MS, problem } from '@/shared/api/mocks';
import { OPERATOR_AUDIT } from './data';

function integer(value: string | null, fallback: number): number {
  const number = Number(value);
  return value !== null && Number.isSafeInteger(number) ? number : fallback;
}

/**
 * MSW mock handlers of the "platform-console" feature (guideline 10 §5): the Operator Audit with the backend's
 * filters and refusals (AC-010.4, AC-010.7). Other Console endpoints fall back to orval's generated handlers.
 */
export const handlers: HttpHandler[] = [
  http.get('*/api/v1/console/audit', async ({ request }) => {
    await delay(MOCK_DELAY_MS);
    const params = new URL(request.url).searchParams;
    const page = integer(params.get('page'), 0);
    const size = integer(params.get('size'), 50);
    if (size < 1 || size > 50 || page < 0) return problem(400, 'MSG06');
    const from = params.get('from');
    const to = params.get('to');
    if (from && to && Date.parse(to) < Date.parse(from)) return problem(400, 'MSG39');
    const workspaceId = params.get('workspaceId');
    const signupId = params.get('signupId');
    if (workspaceId && signupId) return problem(400, 'MSG06');
    const action = params.get('action');
    const actor = params.get('actor');
    const filtered = OPERATOR_AUDIT.filter((entry) => {
      const at = Date.parse(entry.at);
      return (
        (!action || entry.action === action) &&
        (!actor || entry.actor === actor) &&
        (!workspaceId || (entry.targetType === 'WORKSPACE' && entry.targetId === workspaceId)) &&
        (!signupId || (entry.targetType === 'SIGNUP' && entry.targetId === signupId)) &&
        (!from || at >= Date.parse(from)) &&
        (!to || at < Date.parse(to))
      );
    });
    return HttpResponse.json<OperatorAuditEntryPage>({
      content: filtered.slice(page * size, (page + 1) * size),
      page: {
        size,
        number: page,
        totalElements: filtered.length,
        totalPages: Math.ceil(filtered.length / size),
      },
    });
  }),
];

/** Restores this feature's mock data to its starting state — called after every test (src/test/setup.ts). */
export function resetMockData(): void {
  // The Operator Audit mock is read-only.
}

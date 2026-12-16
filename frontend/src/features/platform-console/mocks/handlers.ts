import { delay, http, HttpResponse, type HttpHandler } from 'msw';
import type {
  ConsoleOverview,
  InvitationResent,
  OperatorAuditEntryPage,
  WorkspaceActionRequest,
  WorkspaceActionResult,
  WorkspaceLoadList,
} from '@/shared/api';
import { MOCK_DELAY_MS, problem } from '@/shared/api/mocks';
import { OPERATOR_AUDIT, WORKSPACE_LOAD } from './data';

function integer(value: string | null, fallback: number): number {
  const number = Number(value);
  return value !== null && Number.isSafeInteger(number) ? number : fallback;
}

/**
 * MSW mock handlers of the "platform-console" feature (guideline 10 §5): the Operator Audit with the backend's
 * filters and refusals (AC-010.4, AC-010.7). Other Console endpoints fall back to orval's generated handlers.
 */
export const handlers: HttpHandler[] = [
  http.get('*/api/v1/console/overview', async () => {
    await delay(MOCK_DELAY_MS);
    return HttpResponse.json<ConsoleOverview>({
      active: WORKSPACE_LOAD.filter((row) => row.status === 'ACTIVE').length,
      suspended: WORKSPACE_LOAD.filter((row) => row.status === 'SUSPENDED').length,
      failing: WORKSPACE_LOAD.filter((row) => row.flags.some((flag) => flag.kind === 'FAILING'))
        .length,
      pendingSignups: 2,
    });
  }),
  // Filter and search like the backend; a sort param orders by that field, nulls last (AC-007.5, AC-007.6).
  http.get('*/api/v1/console/workspaces', async ({ request }) => {
    await delay(MOCK_DELAY_MS);
    const params = new URL(request.url).searchParams;
    const status = params.getAll('status');
    const health = params.getAll('health');
    const q = params.get('q')?.toLowerCase() ?? '';
    const [field, order] = (params.get('sort') ?? '').split(',');
    const rows = WORKSPACE_LOAD.filter(
      (row) =>
        (status.length === 0 || status.includes(row.status)) &&
        (health.length === 0 ||
          health.some((value) =>
            value === 'NONE'
              ? row.flags.length === 0
              : row.flags.some((flag) => flag.kind === value),
          )) &&
        (row.companyName.toLowerCase().includes(q) || row.siteName.includes(q)),
    );
    if (field) {
      const value = (row: (typeof rows)[number]) => row[field as keyof typeof row];
      rows.sort((a, b) => {
        const [x, y] = [value(a), value(b)];
        if (x === null) return 1;
        if (y === null) return -1;
        return (x < y ? -1 : x > y ? 1 : 0) * (order === 'desc' ? -1 : 1);
      });
    }
    return HttpResponse.json<WorkspaceLoadList>({
      loadAvailable: true,
      updatedAt: '2026-12-15T09:30:00Z',
      refreshSeconds: 30,
      rows,
    });
  }),
  // Suspend / reactivate: the note is required for Other, a stale version or the same status is a 409 (STORY-008).
  ...(['suspend', 'reactivate'] as const).map((action) =>
    http.post<{ workspaceId: string }>(
      `*/api/v1/console/workspaces/:workspaceId/${action}`,
      async ({ params, request }) => {
        await delay(MOCK_DELAY_MS);
        const row = WORKSPACE_LOAD.find((item) => item.workspaceId === params.workspaceId);
        if (!row) return problem(404, 'MSG06');
        const body = (await request.json()) as WorkspaceActionRequest;
        if (body.reasonCode === 'OTHER' && !body.note?.trim()) {
          return problem(400, 'MSG01', {
            fieldErrors: [{ field: 'note', code: 'MSG01', params: { field_name: 'Note' } }],
          });
        }
        const target = action === 'suspend' ? 'SUSPENDED' : 'ACTIVE';
        if (row.status === target || row.version !== body.version) {
          return problem(409, undefined, {
            params: {
              status: row.status,
              operator: 'lan.operator@tsolve.io.vn',
              at: '2026-12-14T09:30:00Z',
            },
          });
        }
        return HttpResponse.json<WorkspaceActionResult>({
          status: target,
          version: row.version + 1,
          emailQueued: true,
        });
      },
    ),
  ),
  http.post<{ workspaceId: string }>(
    '*/api/v1/console/workspaces/:workspaceId/invitation',
    async ({ params }) => {
      await delay(MOCK_DELAY_MS);
      const row = WORKSPACE_LOAD.find((item) => item.workspaceId === params.workspaceId);
      if (!row) return problem(404, 'MSG06');
      if (row.adminSignedIn) return problem(409, 'MSG140');
      return HttpResponse.json<InvitationResent>({ email: `admin@${row.googleDomain}` });
    },
  ),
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

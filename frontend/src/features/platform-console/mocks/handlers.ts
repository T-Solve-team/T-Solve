import { delay, http, HttpResponse, type HttpHandler } from 'msw';
import type {
  ConsoleOverview,
  InvitationResent,
  OperatorAuditEntryPage,
  SignupApproved,
  SignupApproveRequest,
  SignupAttempt,
  SignupProgress,
  SignupRejected,
  SignupRejectRequest,
  SignupReview,
  SignupReviewPage,
  WorkspaceActionRequest,
  WorkspaceActionResult,
  WorkspaceLoadList,
} from '@/shared/api';
import { MOCK_DELAY_MS, problem } from '@/shared/api/mocks';
import { SETUP_STAGES } from '../hooks/workspace-load';
import { OPERATOR_AUDIT, seedSignups, WORKSPACE_LOAD } from './data';

let signups: SignupReview[] = seedSignups();
const OPERATOR = 'lan.operator@tsolve.io.vn';
/** Creation attempts by Sign-up id, newest first (AC-013.6). */
let attempts = new Map<string, SignupAttempt[]>();

/** Records an approve: every step done, or a refused site name at step 0. */
function record(signupId: string, refused: boolean) {
  const now = new Date().toISOString();
  const earlier = attempts.get(signupId) ?? [];
  const referenceId = crypto.randomUUID();
  const logUrl = `https://grafana.tsolve.io.vn/d/tsolve-provisioning-log?var-ref=${referenceId}`;
  const attempt: SignupAttempt = {
    referenceId,
    logUrl,
    logsExpired: false,
    operator: OPERATOR,
    startedAt: now,
    endedAt: now,
    result: refused ? 'FAILED' : 'SUCCEEDED',
    failedStep: refused ? 0 : null,
    reasonCode: refused ? 'REFUSED' : null,
    refusedField: refused ? 'siteName' : null,
    refusedCode: refused ? 'MSG125' : null,
    refusedRule: null,
    cleanupNeeded: false,
    steps: (refused ? [0] : [0, 1, 2, 3, 4, 5, 6, 7]).map((step) => ({
      step,
      result: refused ? 'FAILED' : 'DONE',
      startedAt: now,
      endedAt: now,
      logUrl,
    })),
  };
  attempts.set(signupId, [attempt, ...earlier]);
}

/** 409 of a Sign-up decided or claimed meanwhile (AC-004.4). */
function decided(row: SignupReview) {
  return problem(409, undefined, {
    params: { status: row.status, operator: String(row.actedBy), at: String(row.actedAt) },
  });
}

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
      pendingSignups: signups.filter((row) => row.status === 'PENDING_APPROVAL').length,
      // Approve and reject clear the mark, so a marked row is always open.
      signupsNeedAction: signups.filter((row) => row.needsAction !== null).length,
      platformStatusUrl: 'https://grafana.tsolve.io.vn/d/tsolve-platform',
      alertsUrl: 'https://grafana.tsolve.io.vn/alerting/list',
      progressPollSeconds: 3,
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
              ? row.status === 'ACTIVE' && row.flags.length === 0
              : row.flags.some((flag) => flag.kind === value),
          )) &&
        (row.companyName.toLowerCase().includes(q) || row.siteName.includes(q)),
    );
    if (field) {
      // The setup stage sorts in step order, not by name (AC-007.13).
      const steps = Object.keys(SETUP_STAGES);
      const value = (row: (typeof rows)[number]) =>
        field === 'setupStage' && row.setupStage !== null
          ? steps.indexOf(row.setupStage)
          : row[field as keyof typeof row];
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
  // Sign-up review: OPEN marked first then oldest, HISTORY newest first; approve and reject check status and version.
  http.get('*/api/v1/console/signups', async ({ request }) => {
    await delay(MOCK_DELAY_MS);
    const params = new URL(request.url).searchParams;
    const open = params.get('view') !== 'HISTORY';
    const page = integer(params.get('page'), 0);
    const size = integer(params.get('size'), 20);
    const rows = signups
      .filter((row) =>
        open
          ? row.status === 'PENDING_APPROVAL' || row.status === 'PROVISIONING'
          : row.status === 'APPROVED' || row.status === 'REJECTED',
      )
      .sort((a, b) =>
        open
          ? Number(a.needsAction === null) - Number(b.needsAction === null) ||
            a.createdAt.localeCompare(b.createdAt)
          : b.createdAt.localeCompare(a.createdAt),
      );
    return HttpResponse.json<SignupReviewPage>({
      content: rows.slice(page * size, (page + 1) * size),
      page: {
        size,
        number: page,
        totalElements: rows.length,
        totalPages: Math.ceil(rows.length / size),
      },
    });
  }),
  http.get<{ signupId: string }>(
    '*/api/v1/console/signups/:signupId/progress',
    async ({ params }) => {
      await delay(MOCK_DELAY_MS);
      const row = signups.find((item) => item.signupId === params.signupId);
      if (!row) return problem(404, 'MSG04');
      return HttpResponse.json<SignupProgress>({
        attempts: attempts.get(row.signupId) ?? [],
        siteUrl: row.status === 'APPROVED' ? `https://${row.siteName}.tsolve.io.vn` : null,
        logRetentionDays: 15,
      });
    },
  ),
  http.post<{ signupId: string }>(
    '*/api/v1/console/signups/:signupId/approve',
    async ({ params, request }) => {
      await delay(MOCK_DELAY_MS);
      const row = signups.find((item) => item.signupId === params.signupId);
      if (!row) return problem(404, 'MSG04');
      const { version } = (await request.json()) as SignupApproveRequest;
      if (row.status !== 'PENDING_APPROVAL' || row.version !== version) return decided(row);
      // The site name of an existing Workspace: create fails and is undone (AC-004.5, AC-004.6).
      if (WORKSPACE_LOAD.some((workspace) => workspace.siteName === row.siteName)) {
        row.version += 2; // Claim for provisioning, then restore to PENDING_APPROVAL.
        Object.assign(row, { needsAction: 'APPROVAL_FAILED', failureStep: '0' });
        record(row.signupId, true);
        return problem(502, undefined, {
          params: { step: '0', taken: 'SITE_NAME', field: 'siteName', code: 'MSG125' },
        });
      }
      Object.assign(row, {
        status: 'APPROVED',
        needsAction: null,
        failureStep: null,
        version: row.version + 1,
        actedBy: OPERATOR,
        actedAt: new Date().toISOString(),
      });
      record(row.signupId, false);
      return HttpResponse.json<SignupApproved>({ siteName: row.siteName });
    },
  ),
  http.post<{ signupId: string }>(
    '*/api/v1/console/signups/:signupId/reject',
    async ({ params, request }) => {
      await delay(MOCK_DELAY_MS);
      const row = signups.find((item) => item.signupId === params.signupId);
      if (!row) return problem(404, 'MSG04');
      const { reason, version } = (await request.json()) as SignupRejectRequest;
      if (!reason.trim()) {
        return problem(400, 'MSG01', {
          fieldErrors: [{ field: 'reason', code: 'MSG01', params: { field_name: 'Reason' } }],
        });
      }
      if (row.status !== 'PENDING_APPROVAL' || row.version !== version) return decided(row);
      Object.assign(row, {
        status: 'REJECTED',
        needsAction: null,
        failureStep: null,
        version: row.version + 1,
        actedBy: OPERATOR,
        actedAt: new Date().toISOString(),
        rejectReason: reason,
      });
      return HttpResponse.json<SignupRejected>({ emailQueued: true });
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
  signups = seedSignups();
  attempts = new Map();
}

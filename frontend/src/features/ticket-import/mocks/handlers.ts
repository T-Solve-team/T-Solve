import { delay, http, HttpResponse, type HttpHandler } from 'msw';
import type {
  DraftSavedResponse,
  FillSolutionRequest,
  ImportDraftSummary,
  ImportPreviewResponse,
  ImportPreviewRowPage,
  ImportPreviewRowResponse,
  ImportResultResponse,
  ImportType,
  JiraPullRequest,
  ManualEvidence,
  ManualTicketDraft,
  ManualTicketRequest,
  RemoveRowsRequest,
} from '@/shared/api';
import { getMe, isApiError, TicketSource } from '@/shared/api';
import { getDownloadCsvTemplateMockHandler } from '@/shared/api/generated/import/import.msw';
import { MOCK_DELAY_MS, problem } from '@/shared/api/mocks';
import { APP_TIME_ZONE, PAGE_SIZE } from '@/shared/lib';
import dayjs from 'dayjs';
import {
  AI_FILL_MAX_ROWS,
  CSV_TEMPLATE,
  CSV_TEMPLATE_WITHOUT_SOLUTION,
  IMPORT_HISTORY,
  isAiFillEligible,
  previewResponse,
  rowPage,
  seedImport,
  seedJiraImport,
  type MockPreview,
} from './data';

const ITSUP_ID = '00000000-0000-4000-8000-000000000101';
const ITNET_ID = '00000000-0000-4000-8000-000000000102';

/** The PM's Drafts (AC-004.2): kept by a new upload or pull (AC-004.6). */
function seedDrafts(): MockPreview[] {
  return [
    {
      ...seedJiraImport(900, ITSUP_ID, '2026-10-01', '2026-10-15'),
      draftSavedAt: '2026-10-16T02:30:00Z',
    },
  ];
}

/** The PM's unconfirmed preview of the mock backend. An upload replaces it, like the real one (spec D9). */
let preview: MockPreview = seedImport();
/** A confirmed preview is gone: every later read answers 404 (AC-004.12). */
let isConfirmed = false;
let lastBatchId = 0;
let drafts: MockPreview[] = seedDrafts();
/** The PM's Manual Drafts (AC-006.9), listed with the other Drafts. */
let manualDrafts: ManualTicketDraft[] = [];
let lastManualDraftId = 800;

/** Back to the starting preview — called after every test (src/test/setup.ts). */
export function resetMockData(): void {
  preview = seedImport();
  isConfirmed = false;
  lastBatchId = 0;
  drafts = seedDrafts();
  manualDrafts = [];
  lastManualDraftId = 800;
}

/** A Ticket ID the mock repository already holds: MSG31 on a manual save (AC-006.7). */
const TAKEN_TICKET_ID = 'ITSUP-0871';

/** The manual entry fields Save requires (AC-006.3; Symptoms and Scope optional since KAN-474), with their labels. */
const MANUAL_REQUIRED = [
  ['projectId', 'Project'],
  ['ticketId', 'Ticket ID'],
  ['title', 'Title'],
  ['description', 'Description'],
  ['rootCause', 'Root cause'],
  ['resolutionSteps', 'Resolution steps'],
] as const;

/** Evidence rules run before changing a Ticket or Draft (AC-006.16–AC-006.19). */
function manualEvidence(body: ManualTicketRequest, form: FormData) {
  const kept =
    manualDrafts
      .find((draft) => draft.previewId === body.draftId)
      ?.evidence.filter((file) => body.keepEvidenceIds?.includes(file.evidenceId)) ?? [];
  const files = form.getAll('files').filter((file): file is File => typeof file !== 'string');
  const invalid = files.find(
    (file) =>
      !/\.(png|jpe?g|pdf|docx|xlsx|txt|log)$/i.test(file.name) || file.size > 10 * 1024 * 1024,
  );
  if (invalid) {
    return {
      error: problem(400, 'MSG34', {
        fieldErrors: [{ field: 'files', code: 'MSG34', params: { file_name: invalid.name } }],
      }),
    };
  }
  if (kept.length + files.length > 5) {
    return {
      error: problem(400, 'MSG72', {
        fieldErrors: [{ field: 'files', code: 'MSG72', params: {} }],
      }),
    };
  }
  const evidence: ManualEvidence[] = [
    ...kept,
    ...files.map((file) => ({
      evidenceId: crypto.randomUUID(),
      fileName: file.name,
      fileSize: file.size,
    })),
  ];
  return { evidence };
}

/** The open preview or one of the Drafts, for the read endpoints (a reopened Draft, AC-004.3). */
function findPreview(previewId: string | readonly string[] | undefined): MockPreview | undefined {
  if (isCurrent(previewId)) return preview;
  return drafts.find((draft) => String(draft.previewId) === previewId);
}

/** Saves a changed preview where it lives: the open preview or one of the Drafts. */
function savePreview(next: MockPreview): void {
  if (next.previewId === preview.previewId) preview = next;
  else drafts = drafts.map((draft) => (draft.previewId === next.previewId ? next : draft));
}

/** A new upload or pull replaces the open preview but keeps it when it is a Draft (AC-004.6). */
function replacePreview(next: MockPreview): void {
  if (!isConfirmed && preview.draftSavedAt) drafts = [preview, ...drafts];
  preview = next;
  isConfirmed = false;
}

/** Tests: the starting preview becomes a Jira pull of three Needs Solution issues, 2026-10-01 to 2026-10-15. */
export function seedJiraPreview(): void {
  preview = seedJiraImport(1, ITSUP_ID, '2026-10-01', '2026-10-15');
}

/** Tests: the starting preview becomes a file without Solutions (its Valid rows need a Solution). */
export function seedFileWithoutSolutions(): void {
  preview = seedImport(undefined, undefined, undefined, 'WITHOUT_SOLUTION');
}

/** Another user's, a confirmed or a deleted preview: 404 with MSG04, like the backend (AC-007.2). */
function isCurrent(previewId: string | readonly string[] | undefined): boolean {
  return !isConfirmed && previewId === String(preview.previewId);
}

/**
 * MSW mock handlers of the "ticket-import" feature (guideline 10 §5). In mock mode the uploaded file name picks
 * the business errors: "missing-columns" → MSG29 and "empty" → MSG04 on upload; "inactive-project" → MSG40 and
 * "import-fails" → MSG33 on Confirm. Any other file gets the seed rows.
 */
/** The mock AI drafts one Drafting row per read of the preview, so the screen sees the progress (AC-018.5). */
function advanceAiFill(found: MockPreview): MockPreview {
  if (found.aiFill?.status !== 'RUNNING') return found;
  const next = found.rows.find((row) => row.aiFillStatus === 'DRAFTING');
  if (!next) return { ...found, aiFill: { ...found.aiFill, status: 'DONE' } };
  const done = found.aiFill.done + 1;
  const advanced: MockPreview = {
    ...found,
    aiFill: { ...found.aiFill, done, status: done >= found.aiFill.total ? 'DONE' : 'RUNNING' },
    rows: found.rows.map((row) =>
      row === next
        ? {
            ...row,
            aiFillStatus: null,
            aiDrafted: true,
            opened: false,
            rootCause: 'The access point firmware dropped clients after 30 minutes.',
            resolutionSteps: '1. Update the access point firmware.\n2. Restart the access point.',
            status: 'VALID',
            findings: [
              { kind: 'INTERNAL_IP', section: 'RESOLUTION_STEPS', maskedExcerpt: '10.0.•••.•••' },
            ],
            findingCount: 1,
            aiChecked: true,
          }
        : row,
    ),
  };
  savePreview(advanced);
  return advanced;
}

export const handlers: HttpHandler[] = [
  http.get('*/api/v1/imports/history', async ({ request }) => {
    await delay(MOCK_DELAY_MS);
    try {
      const user = await getMe();
      if (!user.roles.includes('PROJECT_MANAGER')) return problem(403, 'MSG08');
      const managed = new Set(
        user.projects
          .filter((project) => project.roleInProject === 'PROJECT_MANAGER')
          .map((project) => project.projectId),
      );
      const params = new URL(request.url).searchParams;
      const project = params.get('projectId');
      const source = params.get('source');
      const from = params.get('dateFrom');
      const to = params.get('dateTo');
      const page = Number(params.get('page') ?? 0);
      const size = Number(params.get('size') ?? PAGE_SIZE);
      if (
        !Number.isInteger(page) ||
        page < 0 ||
        !Number.isInteger(size) ||
        size < 1 ||
        size > 100 ||
        (source && !Object.values(TicketSource).some((value) => value === source))
      )
        return problem(400, 'MSG06');
      if (from && to && from > to) return problem(400, 'MSG39');
      const rows = IMPORT_HISTORY.filter((row) => {
        const day = dayjs(row.createdAt).tz(APP_TIME_ZONE).format('YYYY-MM-DD');
        return (
          managed.has(row.project.projectId) &&
          (!project || project === row.project.projectId) &&
          (!source || row.source === source) &&
          (!from || day >= from) &&
          (!to || day <= to)
        );
      });
      return HttpResponse.json({
        content: rows.slice(page * size, page * size + size),
        page: {
          size,
          number: page,
          totalElements: rows.length,
          totalPages: Math.ceil(rows.length / size),
        },
      });
    } catch (error) {
      return isApiError(error) ? problem(error.status, error.code) : problem(500, 'MSG06');
    }
  }),
  getDownloadCsvTemplateMockHandler(({ request }) =>
    new URL(request.url).searchParams.get('importType') === 'WITHOUT_SOLUTION'
      ? CSV_TEMPLATE_WITHOUT_SOLUTION
      : CSV_TEMPLATE,
  ),

  http.post('*/api/v1/imports/csv', async ({ request }) => {
    await delay(MOCK_DELAY_MS);
    const form = await request.formData();
    const file = form.get('file');
    const projectId = form.get('projectId');
    const importType: ImportType =
      form.get('importType') === 'WITHOUT_SOLUTION' ? 'WITHOUT_SOLUTION' : 'WITH_SOLUTION';
    const fileName = file instanceof File ? file.name : '';
    if (fileName.includes('missing-columns')) {
      return problem(400, 'MSG29', { params: { column_names: 'root_cause, resolution_steps' } });
    }
    if (fileName.includes('empty')) return problem(400, 'MSG04');
    replacePreview(
      seedImport(
        preview.previewId + 1,
        typeof projectId === 'string' ? projectId : '',
        fileName,
        importType,
      ),
    );
    return HttpResponse.json<ImportPreviewResponse>(previewResponse(preview));
  }),

  // ITNET has no issue left without a Ticket: MSG04. Jira failures (MSG50) are set per test.
  http.post('*/api/v1/imports/jira', async ({ request }) => {
    await delay(MOCK_DELAY_MS);
    const body = (await request.json()) as JiraPullRequest;
    if (!body.resolvedFrom || !body.resolvedTo) {
      return problem(400, 'MSG01', { params: { field_name: 'Resolved from' } });
    }
    if (body.projectId === ITNET_ID) return problem(404, 'MSG04');
    replacePreview(
      seedJiraImport(preview.previewId + 1, body.projectId, body.resolvedFrom, body.resolvedTo),
    );
    return HttpResponse.json<ImportPreviewResponse>(previewResponse(preview));
  }),

  http.get('*/api/v1/imports/drafts', async () => {
    await delay(MOCK_DELAY_MS);
    const saved = !isConfirmed && preview.draftSavedAt ? [preview, ...drafts] : drafts;
    return HttpResponse.json<ImportDraftSummary[]>([
      ...manualDrafts.map((draft) => ({
        previewId: draft.previewId,
        source: 'MANUAL' as const,
        projectId: draft.projectId,
        rowCount: 1,
        savedAt: draft.savedAt,
      })),
      ...saved.map((draft) => ({
        previewId: draft.previewId,
        source: draft.source ?? 'CSV',
        projectId: draft.projectId,
        rowCount: draft.rows.filter((row) => row.status !== 'REMOVED').length,
        savedAt: draft.draftSavedAt ?? '',
      })),
    ]);
  }),

  http.delete('*/api/v1/imports/drafts/:previewId', async ({ params }) => {
    await delay(MOCK_DELAY_MS);
    const isDraft = (draft: { previewId: number }) => String(draft.previewId) === params.previewId;
    if (!drafts.some(isDraft) && !manualDrafts.some(isDraft)) return problem(404, 'MSG04');
    drafts = drafts.filter((draft) => !isDraft(draft));
    manualDrafts = manualDrafts.filter((draft) => !isDraft(draft));
    return new HttpResponse(null, { status: 204 });
  }),

  // Manual entry (AC-006.1, AC-006.3, AC-006.7, AC-006.12): every missing field at once; the taken Ticket ID → MSG31.
  http.post('*/api/v1/imports/manual', async ({ request }) => {
    await delay(MOCK_DELAY_MS);
    const form = await request.formData();
    const body = JSON.parse(form.get('entry') as string) as ManualTicketRequest;
    const missing = MANUAL_REQUIRED.filter(([field]) => !body[field]?.trim());
    if (missing.length > 0) {
      return problem(400, 'MSG01', {
        fieldErrors: missing.map(([field, label]) => ({
          field,
          code: 'MSG01',
          params: { field_name: label },
        })),
      });
    }
    const ticketId = body.ticketId?.trim();
    if (ticketId === TAKEN_TICKET_ID) {
      const params = { ticket_id: ticketId };
      return problem(409, 'MSG31', {
        params,
        fieldErrors: [{ field: 'ticketId', code: 'MSG31', params }],
      });
    }
    const result = manualEvidence(body, form);
    if (result.error) return result.error;
    manualDrafts = manualDrafts.filter((draft) => draft.previewId !== body.draftId);
    lastBatchId += 1;
    return HttpResponse.json<ImportResultResponse>(
      {
        importBatchId: lastBatchId,
        created: 1,
        skipped: 0,
        message: { code: 'MSG32', params: { created: 1, skipped: 0 } },
      },
      { status: 201 },
    );
  }),

  // Save as draft (AC-006.9, AC-006.10): only the Project is checked; a draftId rewrites that Draft.
  http.post('*/api/v1/imports/manual/drafts', async ({ request }) => {
    await delay(MOCK_DELAY_MS);
    const form = await request.formData();
    const body = JSON.parse(form.get('entry') as string) as ManualTicketRequest;
    const { draftId, keepEvidenceIds: _keepEvidenceIds, ...fields } = body;
    if (!fields.projectId) {
      return problem(400, 'MSG01', {
        fieldErrors: [{ field: 'projectId', code: 'MSG01', params: { field_name: 'Project' } }],
      });
    }
    if (draftId && !manualDrafts.some((draft) => draft.previewId === draftId)) {
      return problem(404, 'MSG04');
    }
    const result = manualEvidence(body, form);
    if (result.error) return result.error;
    const previewId = draftId ?? (lastManualDraftId += 1);
    const savedAt = new Date().toISOString();
    manualDrafts = [
      { ...fields, previewId, savedAt, evidence: result.evidence },
      ...manualDrafts.filter((draft) => draft.previewId !== previewId),
    ];
    return HttpResponse.json<DraftSavedResponse>({
      previewId,
      savedAt,
      message: { code: 'MSG41', params: {} },
    });
  }),

  http.get('*/api/v1/imports/manual/drafts/:previewId', async ({ params }) => {
    await delay(MOCK_DELAY_MS);
    const found = manualDrafts.find((draft) => String(draft.previewId) === params.previewId);
    if (!found) return problem(404, 'MSG04');
    return HttpResponse.json<ManualTicketDraft>(found);
  }),

  http.get('*/api/v1/imports/previews/:previewId', async ({ params }) => {
    await delay(MOCK_DELAY_MS);
    const found = findPreview(params.previewId);
    if (!found) return problem(404, 'MSG04');
    return HttpResponse.json<ImportPreviewResponse>(previewResponse(advanceAiFill(found)));
  }),

  http.get('*/api/v1/imports/previews/:previewId/rows', async ({ params, request }) => {
    await delay(MOCK_DELAY_MS);
    const found = findPreview(params.previewId);
    if (!found) return problem(404, 'MSG04');
    const url = new URL(request.url);
    const page = Number(url.searchParams.get('page')) || 0;
    const size = Number(url.searchParams.get('size')) || undefined;
    return HttpResponse.json<ImportPreviewRowPage>(rowPage(found.rows, page, size));
  }),

  http.get('*/api/v1/imports/previews/:previewId/rows/:rowNo', async ({ params }) => {
    await delay(MOCK_DELAY_MS);
    const found = findPreview(params.previewId);
    const row = found?.rows.find((r) => String(r.rowNo) === params.rowNo);
    if (!found || !row) return problem(404, 'MSG04');
    // Opening an AI-drafted row marks it opened (AC-018.13).
    if (row.aiDrafted && !row.opened) {
      const opened = { ...row, opened: true };
      savePreview({ ...found, rows: found.rows.map((r) => (r === row ? opened : r)) });
      return HttpResponse.json<ImportPreviewRowResponse>(opened);
    }
    return HttpResponse.json<ImportPreviewRowResponse>(row);
  }),

  // Valid and Error rows become Removed; unknown row numbers are ignored (AC-003.1).
  http.post('*/api/v1/imports/previews/:previewId/remove-rows', async ({ params, request }) => {
    await delay(MOCK_DELAY_MS);
    const found = findPreview(params.previewId);
    if (!found) return problem(404, 'MSG04');
    const { rowNumbers } = (await request.json()) as RemoveRowsRequest;
    const next: MockPreview = {
      ...found,
      rows: found.rows.map((row) =>
        rowNumbers.includes(row.rowNo) ? { ...row, status: 'REMOVED' } : row,
      ),
    };
    savePreview(next);
    return HttpResponse.json<ImportPreviewResponse>(previewResponse(next));
  }),

  // Like the backend (AC-013.1 – AC-013.4): a copy in each row, which becomes Valid; all rows or none.
  http.post('*/api/v1/imports/previews/:previewId/fill-solution', async ({ params, request }) => {
    await delay(MOCK_DELAY_MS);
    const found = findPreview(params.previewId);
    if (!found) return problem(404, 'MSG04');
    const { rowNumbers, ...solution } = (await request.json()) as FillSolutionRequest;
    const targets = found.rows.filter((row) => rowNumbers.includes(row.rowNo));
    if (targets.length < new Set(rowNumbers).size) return problem(404, 'MSG04');
    if (
      found.importType !== 'WITHOUT_SOLUTION' ||
      targets.some((row) => row.status === 'ERROR' || row.status === 'REMOVED')
    ) {
      return problem(409, 'MSG06');
    }
    const trim = (text: string | null | undefined) => text?.trim() || null;
    const next: MockPreview = {
      ...found,
      rows: found.rows.map((row) =>
        rowNumbers.includes(row.rowNo)
          ? {
              ...row,
              symptoms: trim(solution.symptoms),
              rootCause: trim(solution.rootCause),
              resolutionSteps: trim(solution.resolutionSteps),
              workaround: trim(solution.workaround),
              scope: trim(solution.scope),
              status: 'VALID',
              // A saved Solution is the Project Manager's: no AI mark is left (AC-018.12).
              aiFillStatus: row.aiFillStatus === 'FAILED' ? null : row.aiFillStatus,
              aiDrafted: false,
              findings: [],
              findingCount: 0,
              aiChecked: null,
            }
          : row,
      ),
    };
    savePreview(next);
    return HttpResponse.json<ImportPreviewResponse>(previewResponse(next));
  }),

  // Like the backend (AC-017.1, AC-017.4): one Valid row in a batch of its own; the row leaves the preview.
  http.post('*/api/v1/imports/previews/:previewId/rows/:rowNo/publish', async ({ params }) => {
    await delay(MOCK_DELAY_MS);
    const found = findPreview(params.previewId);
    const target = found?.rows.find((row) => String(row.rowNo) === params.rowNo);
    if (!found || !target) return problem(404, 'MSG04');
    // The backend checks the Project (AC-017.6) before the row (MSG06).
    if (found.fileName?.includes('inactive-project')) return problem(409, 'MSG40');
    if (found.importType !== 'WITHOUT_SOLUTION' || target.status !== 'VALID') {
      return problem(409, 'MSG06');
    }
    savePreview({ ...found, rows: found.rows.filter((row) => row !== target) });
    lastBatchId += 1;
    return HttpResponse.json<ImportResultResponse>({
      importBatchId: lastBatchId,
      created: 1,
      skipped: 0,
      message: { code: 'MSG32', params: { created: 1, skipped: 0 } },
    });
  }),

  // Like the backend (AC-018.1, AC-018.2): the first 100 eligible rows become Drafting.
  http.post('*/api/v1/imports/previews/:previewId/ai-fill', async ({ params }) => {
    await delay(MOCK_DELAY_MS);
    const found = findPreview(params.previewId);
    if (!found) return problem(404, 'MSG04');
    const marked = found.rows.filter(isAiFillEligible).slice(0, AI_FILL_MAX_ROWS);
    if (
      found.importType !== 'WITHOUT_SOLUTION' ||
      marked.length === 0 ||
      found.aiFill?.status === 'RUNNING'
    ) {
      return problem(409, 'MSG06');
    }
    const next: MockPreview = {
      ...found,
      aiFill: { status: 'RUNNING', done: 0, total: marked.length },
      rows: found.rows.map((row) =>
        marked.includes(row) ? { ...row, aiFillStatus: 'DRAFTING' } : row,
      ),
    };
    savePreview(next);
    return HttpResponse.json<ImportPreviewResponse>(previewResponse(next), { status: 202 });
  }),

  // Like the backend (AC-018.8): the rows not drafted yet lose their Drafting mark.
  http.post('*/api/v1/imports/previews/:previewId/ai-fill/stop', async ({ params }) => {
    await delay(MOCK_DELAY_MS);
    const found = findPreview(params.previewId);
    if (!found) return problem(404, 'MSG04');
    if (found.aiFill?.status !== 'RUNNING') return problem(409, 'MSG06');
    const next: MockPreview = {
      ...found,
      aiFill: { ...found.aiFill, status: 'STOPPED' },
      rows: found.rows.map((row) =>
        row.aiFillStatus === 'DRAFTING' ? { ...row, aiFillStatus: null } : row,
      ),
    };
    savePreview(next);
    return HttpResponse.json<ImportPreviewResponse>(previewResponse(next), { status: 202 });
  }),

  // Save as draft of a Jira preview (AC-004.1, AC-004.7): no validation; a CSV preview has no Draft (404).
  http.post('*/api/v1/imports/previews/:previewId/draft', async ({ params }) => {
    await delay(MOCK_DELAY_MS);
    const found = findPreview(params.previewId);
    if (found?.source !== 'JIRA_IMPORT') return problem(404, 'MSG04');
    const savedAt = new Date().toISOString();
    savePreview({ ...found, draftSavedAt: savedAt });
    return HttpResponse.json<DraftSavedResponse>({
      previewId: found.previewId,
      savedAt,
      message: { code: 'MSG41', params: {} },
    });
  }),

  http.post('*/api/v1/imports/previews/:previewId/confirm', async ({ params }) => {
    await delay(MOCK_DELAY_MS);
    const found = findPreview(params.previewId);
    if (!found) return problem(404, 'MSG04');
    const { validCount, errorCount, removedCount } = previewResponse(found);
    if (validCount === 0) return problem(409, 'MSG30', { params: { count: errorCount } });
    if (found.fileName?.includes('inactive-project')) return problem(409, 'MSG40');
    if (found.fileName?.includes('import-fails')) return problem(500, 'MSG33');
    // A finished Draft is deleted with its preview (AC-003.10).
    if (found === preview) isConfirmed = true;
    else drafts = drafts.filter((draft) => draft !== found);
    lastBatchId += 1;
    const created = validCount;
    const skipped = errorCount + removedCount;
    return HttpResponse.json<ImportResultResponse>({
      importBatchId: lastBatchId,
      created,
      skipped,
      message: { code: 'MSG32', params: { created, skipped } },
    });
  }),
];

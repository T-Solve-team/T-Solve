import type {
  AiFillState,
  ImportHistoryItem,
  ImportPreviewResponse,
  ImportPreviewRowPage,
  ImportPreviewRowResponse,
  ImportPreviewRowSummary,
  ImportType,
} from '@/shared/api';
import { PAGE_SIZE } from '@/shared/lib';

/** The template the backend returns (CsvColumns.TEMPLATE): the header row only. */
export const CSV_TEMPLATE =
  'ticket_id,title,description,author,resolved_date,symptoms,root_cause,resolution_steps,workaround,scope\n';

/** The template of a file without Solutions: the columns before the Solution sections (AC-012.2). */
export const CSV_TEMPLATE_WITHOUT_SOLUTION = 'ticket_id,title,description,author,resolved_date\n';

/** Read-only Import Batches, newest first, with both Jira ranges and CSV file names. */
export const IMPORT_HISTORY: ImportHistoryItem[] = Array.from({ length: 25 }, (_, i) => {
  const source = i % 3 === 0 ? 'JIRA_IMPORT' : i % 3 === 1 ? 'CSV' : 'MANUAL';
  return {
    batchId: 25 - i,
    createdAt: new Date(Date.UTC(2026, 10, 14 - i, 3)).toISOString(),
    performedBy: 'Đỗ Minh Quân',
    project: { projectId: '00000000-0000-4000-8000-000000000101', projectKey: 'ITSUP' },
    department: { id: '00000000-0000-4000-8000-0000000000d1', name: 'IT' },
    source,
    dateFrom: source === 'JIRA_IMPORT' ? '2026-10-01' : null,
    dateTo: source === 'JIRA_IMPORT' ? '2026-10-31' : null,
    fileName: source === 'CSV' ? 'itsup-resolved-2026-10.csv' : null,
    publishedCount: i === 1 ? 0 : source === 'MANUAL' ? 1 : 20,
    removedCount: source === 'MANUAL' ? 0 : 2,
    errorCount: i === 1 ? 1 : 0,
    status: i === 1 ? 'FAILED' : 'COMPLETED',
    errorCode: i === 1 ? 'MSG33' : null,
  };
});

/** Shown only by the Import Ticket Preview popup: the rows list has no Description. */
const DESCRIPTION = 'Users report the problem after the latest Windows update.';

const SOLUTION = {
  symptoms: 'Outlook asks for the password again every few minutes after the M365 migration.',
  rootCause: 'The old Basic authentication profile was kept after the mailbox moved to M365.',
  resolutionSteps:
    '1. Remove the Outlook profile. 2. Clear the cached credentials. 3. Create the profile again.',
  workaround: 'Use Outlook on the web until the profile is recreated.',
  scope: 'Windows laptops with Outlook 2019 or later.',
};

/**
 * 25 rows: Valid, Error (missing section, duplicate id with MSG_NEW_3, existing id) and Removed rows first, then
 * Valid ones, so the list has two pages.
 */
function seedRows(): ImportPreviewRowResponse[] {
  const valid = Array.from({ length: 19 }, (_, i): ImportPreviewRowResponse => {
    const rowNo = 7 + i;
    return {
      rowNo,
      ticketId: `ITSUP-09${String(rowNo).padStart(2, '0')}`,
      title: `Teams meeting audio issue on laptop batch ${rowNo}`,
      author: 'Phạm Quốc Bảo',
      resolvedDate: '2026-09-28',
      description: DESCRIPTION,
      ...SOLUTION,
      status: 'VALID',
      errors: [],
    };
  });
  return [
    {
      rowNo: 1,
      ticketId: 'ITSUP-0871',
      title: 'Outlook keeps asking for password after M365 migration',
      author: 'Nguyễn Thị Thu Hà',
      resolvedDate: '2026-09-12',
      description: DESCRIPTION,
      ...SOLUTION,
      status: 'VALID',
      errors: [],
    },
    {
      rowNo: 2,
      ticketId: 'ITSUP-0872',
      title: 'VPN drops during Teams calls',
      author: 'Phạm Quốc Bảo',
      resolvedDate: '2026-09-14',
      description: DESCRIPTION,
      ...SOLUTION,
      rootCause: null,
      status: 'ERROR',
      errors: [{ code: 'MSG01', field: 'root_cause', params: { field_name: 'Root cause' } }],
    },
    {
      rowNo: 3,
      ticketId: 'ITSUP-0880',
      title: 'Printer on floor 7 shows offline',
      author: 'Lê Văn Tùng',
      resolvedDate: '2026-09-20',
      description: DESCRIPTION,
      ...SOLUTION,
      status: 'ERROR',
      errors: [{ code: 'MSG_NEW_3', field: 'ticket_id', params: { ticket_id: 'ITSUP-0880' } }],
    },
    {
      rowNo: 4,
      ticketId: 'ITSUP-0880',
      title: 'Printer on floor 7 shows offline (again)',
      author: 'Lê Văn Tùng',
      resolvedDate: '2026-09-21',
      description: DESCRIPTION,
      ...SOLUTION,
      status: 'ERROR',
      errors: [{ code: 'MSG_NEW_3', field: 'ticket_id', params: { ticket_id: 'ITSUP-0880' } }],
    },
    {
      rowNo: 5,
      ticketId: 'ITSUP-0715',
      title: 'Shared drive mapping lost after password change',
      author: 'Trần Thị Lan',
      resolvedDate: '2026-08-30',
      description: DESCRIPTION,
      ...SOLUTION,
      status: 'ERROR',
      errors: [{ code: 'MSG31', field: 'ticket_id', params: { ticket_id: 'ITSUP-0715' } }],
    },
    {
      rowNo: 6,
      ticketId: 'ITSUP-0890',
      title: 'Laptop camera not detected in Teams',
      author: 'Ngô Thị Mai',
      resolvedDate: '2026-09-25',
      description: DESCRIPTION,
      ...SOLUTION,
      status: 'REMOVED',
      errors: [],
    },
    ...valid,
  ];
}

const NO_SOLUTION = {
  symptoms: null,
  rootCause: null,
  resolutionSteps: null,
  workaround: null,
  scope: null,
} as const;

/** One unconfirmed preview of the mock backend with every row (the API returns them page by page). */
export type MockPreview = Pick<
  ImportPreviewResponse,
  'previewId' | 'projectId' | 'fileName' | 'importType'
> &
  Partial<
    Pick<ImportPreviewResponse, 'source' | 'resolvedFrom' | 'resolvedTo' | 'draftSavedAt'>
  > & {
    rows: ImportPreviewRowResponse[];
    /** Null until AI fill is first started (AC-018.14). */
    aiFill?: AiFillState | null;
  };

/** At most this many rows per AI fill run (AC-018.1). */
export const AI_FILL_MAX_ROWS = 100;

/** A row the next AI fill would mark: Needs Solution, neither Drafting nor AI drafted (AC-018.1). */
export function isAiFillEligible(row: ImportPreviewRowResponse): boolean {
  return row.status === 'NEEDS_SOLUTION' && row.aiFillStatus !== 'DRAFTING' && !row.aiDrafted;
}

export function seedImport(
  previewId = 1,
  projectId = '00000000-0000-4000-8000-000000000101',
  fileName = 'itsup-resolved-2026-09.csv',
  importType: ImportType = 'WITH_SOLUTION',
): MockPreview {
  // A file without Solutions: its rows without errors need a Solution, and their Solution columns are unread.
  const rows =
    importType === 'WITH_SOLUTION'
      ? seedRows()
      : seedRows().map((row): ImportPreviewRowResponse =>
          row.status === 'VALID'
            ? { ...row, ...NO_SOLUTION, status: 'NEEDS_SOLUTION' }
            : { ...row, ...NO_SOLUTION },
        );
  return { previewId, projectId, fileName, importType, rows };
}

/** A Jira pull of a few resolved issues, each Needs Solution until its Solution is written (AC-001.1). */
export function seedJiraImport(
  previewId: number,
  projectId: string,
  resolvedFrom: string,
  resolvedTo: string,
): MockPreview {
  const rows = Array.from({ length: 3 }, (_, i): ImportPreviewRowResponse => {
    const key = `ITSUP-10${String(i + 1).padStart(2, '0')}`;
    return {
      rowNo: i + 1,
      ticketId: key,
      title: `Wi-Fi drops in meeting room ${i + 1}`,
      author: 'Phạm Quốc Bảo',
      resolvedDate: resolvedTo,
      description: DESCRIPTION,
      symptoms: null,
      rootCause: null,
      resolutionSteps: null,
      workaround: null,
      scope: null,
      status: 'NEEDS_SOLUTION',
      errors: [],
      sourceUrl: `https://acme.atlassian.net/browse/${key}`,
      comments: [
        { author: 'Lê Văn Tùng', created: '2026-10-02T03:15:00Z', body: 'Moved the access point.' },
      ],
    };
  });
  return {
    previewId,
    projectId,
    fileName: null,
    importType: 'WITHOUT_SOLUTION',
    source: 'JIRA_IMPORT',
    resolvedFrom,
    resolvedTo,
    draftSavedAt: null,
    rows,
  };
}

/** One page of rows (`page` from 0), as `GET /imports/previews/{id}/rows` returns it. */
export function rowPage(
  rows: ImportPreviewRowSummary[],
  page = 0,
  size = PAGE_SIZE,
): ImportPreviewRowPage {
  return {
    content: rows.slice(page * size, page * size + size),
    page: {
      size,
      number: page,
      totalElements: rows.length,
      totalPages: Math.ceil(rows.length / size),
    },
  };
}

/** Counts, MSG30 and the first page, as upload and `GET /imports/previews/{id}` return them. */
export function previewResponse({ rows, aiFill, ...preview }: MockPreview): ImportPreviewResponse {
  const count = (status: ImportPreviewRowSummary['status']) =>
    rows.filter((row) => row.status === status).length;
  const errorCount = count('ERROR');
  return {
    ...preview,
    validCount: count('VALID'),
    errorCount,
    removedCount: count('REMOVED'),
    needsSolutionCount: count('NEEDS_SOLUTION'),
    message: errorCount > 0 ? { code: 'MSG30', params: { count: errorCount } } : null,
    rows: rowPage(rows),
    aiFill: aiFill ?? null,
    aiDraftedNotOpenedCount: rows.filter(
      (row) => row.aiDrafted && !row.opened && row.status !== 'REMOVED',
    ).length,
    aiFillEligibleCount: rows.filter(isAiFillEligible).length,
  };
}

/** The seed preview as the API returns it. */
export function seedPreview(): ImportPreviewResponse {
  return previewResponse(seedImport());
}

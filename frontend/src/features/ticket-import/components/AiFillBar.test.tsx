import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import {
  fillImportPreviewSolution,
  getImportPreview,
  startImportPreviewAiFill,
  type ImportPreviewRowResponse,
} from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';
import { AI_FILL_POLL_MS } from '../hooks/useImportPreview';
import { previewResponse, rowPage, seedJiraImport } from '../mocks/data';
import { seedFileWithoutSolutions, seedJiraPreview } from '../mocks/handlers';

const PATH = '/import/preview?previewId=1';
const solution = { symptoms: 'a', rootCause: 'b', resolutionSteps: 'c', scope: 'd' };

async function openPreview() {
  const view = renderApp(PATH, { role: 'PROJECT_MANAGER' });
  await screen.findByRole('table', { name: 'Import rows' });
  await screen.findByLabelText('Select row 1');
  return view;
}

// While it loads, the icon's label comes first in the name.
const aiFillButton = () => screen.getByRole('button', { name: /AI fill$/ });
const progress = () => screen.queryByText(/^AI drafting/);

/** A loading button is not `disabled`, yet antd drops its clicks: after a request, wait for the loading to end. */
async function aiFillIdle() {
  await waitFor(() => expect(aiFillButton()).not.toHaveClass('ant-btn-loading'));
  expect(aiFillButton()).toBeEnabled();
}

function rowOf(rowNo: number): HTMLElement {
  const row = screen.getByLabelText(`Select row ${rowNo}`).closest('tr');
  if (!row) throw new Error(`no row ${rowNo}`);
  return row;
}

async function activeDialog(name?: string) {
  return waitFor(() => {
    const open = screen
      .getAllByRole('dialog', name ? { name } : undefined)
      .find((dialog) => !dialog.classList.contains('ant-zoom-leave'));
    if (!open) throw new Error(`no open dialog${name ? ` "${name}"` : ''}`);
    return open;
  });
}

/** Counts the reads of the Summary and of the rows. */
function countReads() {
  const reads = { summary: 0, rows: 0 };
  server.events.on('request:start', ({ request }) => {
    const { pathname } = new URL(request.url);
    if (request.method !== 'GET') return;
    if (pathname.endsWith('/previews/1')) reads.summary += 1;
    if (pathname.endsWith('/previews/1/rows')) reads.rows += 1;
  });
  return reads;
}

/** Only the refresh interval is faked, so requests and Testing Library keep their own time. */
async function nextRefresh() {
  await act(() => vi.advanceTimersByTimeAsync(AI_FILL_POLL_MS));
}

/** Writes the required sections in the Fill solution popup and clicks Apply. */
async function writeAndApply() {
  const dialog = await activeDialog('Import Ticket Preview');
  for (const name of ['Root cause', 'Resolution steps']) {
    fireEvent.change(within(dialog).getByRole('textbox', { name }), { target: { value: 'x' } });
  }
  fireEvent.click(within(dialog).getByRole('button', { name: 'Apply' }));
  return dialog;
}

/** Records the requests that save a Solution. */
function recordFills() {
  const fills: string[] = [];
  server.events.on('request:start', ({ request }) => {
    if (request.url.endsWith('/fill-solution')) fills.push(request.url);
  });
  return fills;
}

/** The rows of the preview, each Needs Solution with the AI draft given for its row number. */
function serveRows(count: number, drafts: Record<number, Partial<ImportPreviewRowResponse>>) {
  const [row] = seedJiraImport(1, '', '2026-10-01', '2026-10-15').rows;
  if (!row) throw new Error('no seed row');
  const rows = Array.from({ length: count }, (_, i) => ({
    ...row,
    rowNo: i + 1,
    ...(drafts[i + 1] && { aiDrafted: true, ...drafts[i + 1] }),
  }));
  server.use(
    http.get('*/api/v1/imports/previews/1/rows', ({ request }) => {
      const params = new URL(request.url).searchParams;
      return HttpResponse.json(
        rowPage(rows, Number(params.get('page')), Number(params.get('size'))),
      );
    }),
  );
}

describe('AI fill on the Import Preview', () => {
  beforeAll(async () => {
    await import('../pages/ImportPreviewPage');
  });

  beforeEach(() => {
    seedJiraPreview();
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] });
  });

  afterEach(() => {
    vi.useRealTimers();
    server.events.removeAllListeners();
  });

  it('AC-019.1 enables AI fill for a file without Solutions', async () => {
    seedFileWithoutSolutions();
    await openPreview();
    expect(aiFillButton()).toBeEnabled();
  });

  it('AC-019.1 disables AI fill when no row is left to draft', async () => {
    await fillImportPreviewSolution(1, { ...solution, rowNumbers: [1, 2, 3] });
    await openPreview();
    expect(aiFillButton()).toBeDisabled();
  });

  it('AC-019.2 AC-019.3 AC-019.8 shows the progress, refreshes every 5 seconds and stops at the end', async () => {
    const reads = countReads();
    await openPreview();

    fireEvent.click(aiFillButton());

    // The mock AI drafts one row per read of the Summary.
    expect(await screen.findByText('AI drafting 1 / 3')).toBeInTheDocument();
    expect(screen.getByRole('progressbar', { name: 'AI fill progress' })).toHaveAttribute(
      'aria-valuenow',
      '33',
    );
    expect(aiFillButton()).toBeDisabled();
    expect(screen.getByRole('button', { name: 'Stop' })).toBeEnabled();
    expect(screen.getByRole('button', { name: 'Save as draft' })).toBeEnabled();

    const before = { ...reads };
    await nextRefresh();
    expect(await screen.findByText('AI drafting 2 / 3')).toBeInTheDocument();
    expect(reads.summary).toBe(before.summary + 1);
    expect(reads.rows).toBe(before.rows + 1);

    await nextRefresh();
    await waitFor(() => expect(progress()).toBeNull());
    await waitFor(() => expect(rowOf(3)).toHaveTextContent('Valid'));
    // Not opened stands next to Valid.
    const notOpened = screen.getByText('Not opened', { selector: '.ant-typography' });
    expect(notOpened.closest('.ant-card')).toHaveTextContent('3');

    const atEnd = { ...reads };
    expect(atEnd.summary).toBe(before.summary + 3); // two refreshes and the one after the end
    await nextRefresh();
    await nextRefresh();
    expect(reads).toEqual(atEnd);
  });

  it('AC-019.2 AC-019.3 AC-019.8 Stop ends the run; a run started again drafts the remaining row and ends', async () => {
    await openPreview();
    fireEvent.click(aiFillButton());
    expect(await screen.findByText('AI drafting 1 / 3')).toBeInTheDocument();
    await nextRefresh();
    expect(await screen.findByText('AI drafting 2 / 3')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Stop' }));
    await waitFor(() => expect(progress()).toBeNull());
    expect(aiFillButton()).toBeEnabled();
    await waitFor(() => expect(rowOf(2)).toHaveTextContent('Valid'));
    expect(rowOf(1)).toHaveTextContent('Valid');
    expect(rowOf(3)).toHaveTextContent('Needs Solution');

    await aiFillIdle();
    fireEvent.click(aiFillButton());

    await waitFor(() => expect(rowOf(3)).toHaveTextContent('Valid'));
    await waitFor(() => expect(progress()).toBeNull());
    expect(aiFillButton()).toBeDisabled();
    const notOpened = screen.getByText('Not opened', { selector: '.ant-typography' });
    expect(notOpened.closest('.ant-card')).toHaveTextContent('3');
  });

  it('AC-018.17 AC-019.1 AC-019.4 AC-019.8 enables AI fill for a Jira preview with no Not opened count; a rejected start shows the message and reads the Summary again, also when another AI fill of the Workspace is running', async () => {
    const reads = countReads();
    await openPreview();
    expect(aiFillButton()).toBeEnabled();
    expect(progress()).toBeNull();
    expect(screen.queryByText('Not opened')).toBeNull();
    server.use(http.post('*/api/v1/imports/previews/1/ai-fill', () => problem(409, 'MSG06')));
    const before = reads.summary;

    fireEvent.click(aiFillButton());

    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    await waitFor(() => expect(reads.summary).toBe(before + 1));
    expect(progress()).toBeNull();

    // AC-018.17: another AI fill of the Workspace is running.
    await aiFillIdle();
    server.use(
      http.post('*/api/v1/imports/previews/1/ai-fill', () => problem(409, 'MSG_NEW_IMPORT_2')),
    );

    fireEvent.click(aiFillButton());

    expect(await screen.findByText(msg('MSG_NEW_IMPORT_2'))).toBeInTheDocument();
    expect(progress()).toBeNull();
    await aiFillIdle();
  });

  it('AC-019.4 a rejected stop shows the message and reads the Summary again', async () => {
    const running = previewResponse({
      ...seedJiraImport(1, '00000000-0000-4000-8000-000000000101', '2026-10-01', '2026-10-15'),
      aiFill: { status: 'RUNNING', done: 1, total: 3 },
    });
    let current = running;
    server.use(
      http.get('*/api/v1/imports/previews/1', () => HttpResponse.json(current)),
      http.post('*/api/v1/imports/previews/1/ai-fill/stop', () => {
        // The run ended by itself just before.
        current = { ...running, aiFill: { status: 'DONE', done: 3, total: 3 } };
        return problem(409, 'MSG06');
      }),
    );
    await openPreview();

    fireEvent.click(await screen.findByRole('button', { name: 'Stop' }));

    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    await waitFor(() => expect(progress()).toBeNull());
  });

  it('AC-019.2 a failed refresh keeps the open popup and what was written in it', async () => {
    await startImportPreviewAiFill(1);
    const { queryClient } = await openPreview();
    await screen.findByText(/^AI drafting/);
    fireEvent.click(within(rowOf(3)).getByRole('button', { name: /^Preview / }));
    const dialog = await activeDialog('Import Ticket Preview');
    const rootCause = await within(dialog).findByRole('textbox', { name: 'Root cause' });
    fireEvent.change(rootCause, { target: { value: 'Half written' } });
    let failures = 0;
    server.use(
      http.get('*/api/v1/imports/previews/1', () => {
        failures += 1;
        return problem(500);
      }),
    );

    await nextRefresh();
    await waitFor(() => expect(failures).toBeGreaterThan(0));
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));

    expect(rootCause).toBeInTheDocument();
    expect(rootCause).toHaveValue('Half written');
    expect(screen.getByRole('table', { name: 'Import rows' })).toBeInTheDocument();
  });

  it('AC-019.2 AC-015.5 Fill solution asks before it replaces the draft of a row selected earlier', async () => {
    await openPreview();
    fireEvent.click(screen.getByLabelText('Select row 1'));
    fireEvent.click(aiFillButton());
    await screen.findByText(/^AI drafting/);
    await nextRefresh();
    await waitFor(() => expect(rowOf(1)).toHaveTextContent('Valid'));

    fireEvent.click(screen.getByRole('button', { name: 'Fill solution' }));
    await writeAndApply();

    expect(await screen.findByText(msg('MSG36', { count: 1 }))).toBeInTheDocument();
  });

  it('AC-015.5 BUG-494 asks before it replaces the draft of a selected row on another page', async () => {
    seedFileWithoutSolutions();
    const fills = recordFills();
    await openPreview();
    fireEvent.click(screen.getByLabelText('Select row 1'));
    fireEvent.click(screen.getByTitle('2'));
    await screen.findByLabelText('Select row 21');
    fireEvent.click(aiFillButton());
    await screen.findByText(/^AI drafting/);
    await nextRefresh();

    fireEvent.click(screen.getByRole('button', { name: 'Fill solution' }));
    await writeAndApply();

    expect(await screen.findByText(msg('MSG36', { count: 1 }))).toBeInTheDocument();
    expect(fills).toHaveLength(0);
  });

  it('AC-015.5 BUG-494 asks before it replaces a draft that arrived while the popup was open', async () => {
    const fills = recordFills();
    await openPreview();
    fireEvent.click(screen.getByLabelText('Select row 1'));
    fireEvent.click(screen.getByRole('button', { name: 'Fill solution' }));
    await activeDialog('Import Ticket Preview');
    await startImportPreviewAiFill(1);
    await getImportPreview(1); // the mock AI drafts row 1

    await writeAndApply();

    expect(await screen.findByText(msg('MSG36', { count: 1 }))).toBeInTheDocument();
    expect(fills).toHaveLength(0);
  });

  it('AC-019.9 asks before it replaces an incomplete AI draft, but not an empty one', async () => {
    serveRows(3, { 1: { symptoms: 'Wi-Fi drops' }, 2: {} });
    const fills = recordFills();
    await openPreview();
    for (const rowNo of [1, 2, 3]) fireEvent.click(screen.getByLabelText(`Select row ${rowNo}`));
    fireEvent.click(screen.getByRole('button', { name: 'Fill solution' }));
    await writeAndApply();

    expect(await screen.findByText(msg('MSG36', { count: 1 }))).toBeInTheDocument();
    expect(fills).toHaveLength(0);
  });

  it('AC-019.9 counts a selected row after the first 100 rows', async () => {
    serveRows(105, { 101: { rootCause: 'Old firmware' } });
    const fills = recordFills();
    await openPreview();
    fireEvent.click(screen.getByTitle('6'));
    fireEvent.click(await screen.findByLabelText('Select row 101'));
    fireEvent.click(screen.getByRole('button', { name: 'Fill solution' }));
    await writeAndApply();

    expect(await screen.findByText(msg('MSG36', { count: 1 }))).toBeInTheDocument();
    expect(fills).toHaveLength(0);
  });

  it('AC-015.5 BUG-494 saves nothing and keeps the popup when the rows cannot be checked', async () => {
    const fills = recordFills();
    await openPreview();
    fireEvent.click(screen.getByLabelText('Select row 1'));
    fireEvent.click(screen.getByRole('button', { name: 'Fill solution' }));
    server.use(http.get('*/api/v1/imports/previews/1/rows', () => problem(500, 'MSG06')));

    const dialog = await writeAndApply();

    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    expect(fills).toHaveLength(0);
    expect(within(dialog).getByRole('textbox', { name: 'Root cause' })).toHaveValue('x');
  });
});

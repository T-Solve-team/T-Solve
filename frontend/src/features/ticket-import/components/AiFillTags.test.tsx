import { QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, renderHook, screen, waitFor, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import {
  createQueryClient,
  getImportPreview,
  getImportPreviewRow,
  getImportPreviewRows,
  removeImportPreviewRows,
  startImportPreviewAiFill,
  type ImportPreviewRowResponse,
} from '@/shared/api';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';
import { useImportPreviewRow } from '../hooks/useImportPreview';
import { seedFileWithoutSolutions, seedJiraPreview } from '../mocks/handlers';
import { AiFillTags, AiFindings } from './AiFillTags';

const NOT_CHECKED = 'AI could not check this text; only the patterns were checked.';

async function activeDialog(name?: string) {
  return waitFor(() => {
    const open = screen
      .getAllByRole('dialog', name ? { name } : undefined)
      .find((dialog) => !dialog.classList.contains('ant-zoom-leave'));
    if (!open) throw new Error(`no open dialog${name ? ` "${name}"` : ''}`);
    return open;
  });
}

describe('AiFillTags', () => {
  it('AC-019.5 shows nothing when untouched, Drafting/failed states, AI drafted with Not opened until opened, and finding count', () => {
    const { container, rerender } = render(
      <AiFillTags row={{ aiFillStatus: null, aiDrafted: false, opened: false, findingCount: 0 }} />,
    );
    expect(container).toBeEmptyDOMElement();

    for (const [aiFillStatus, label] of [
      ['DRAFTING', 'Drafting…'],
      ['FAILED', 'AI could not draft'],
    ] as const) {
      rerender(<AiFillTags row={{ aiFillStatus, aiDrafted: false, opened: false }} />);
      expect(screen.getByText(label)).toBeInTheDocument();
      expect(screen.queryByText('Not opened')).toBeNull();
    }

    rerender(<AiFillTags row={{ aiDrafted: true, opened: false }} />);
    expect(screen.getByText('AI drafted')).toBeInTheDocument();
    expect(screen.getByText('Not opened')).toBeInTheDocument();

    rerender(<AiFillTags row={{ aiDrafted: true, opened: true, findingCount: 2 }} />);
    expect(screen.getByText('AI drafted')).toBeInTheDocument();
    expect(screen.queryByText('Not opened')).toBeNull();
    expect(
      screen.getByRole('img', { name: 'Possible sensitive data' }).parentElement,
    ).toHaveTextContent('2');
  });
});

describe('AiFindings', () => {
  it('AC-019.6 names each finding kind and section, notes unchecked drafts, and hides when clean or not drafted', () => {
    const { container, rerender } = render(
      <AiFindings
        row={{
          aiDrafted: true,
          aiChecked: true,
          findings: [
            { kind: 'API_KEY_OR_TOKEN', section: 'ROOT_CAUSE', maskedExcerpt: 'gh****9x' },
            {
              kind: 'OTHER',
              section: 'SCOPE_OF_APPLICABILITY',
              maskedExcerpt: 'Ng****an',
              label: 'customer name',
            },
            { kind: 'OTHER', section: 'SYMPTOMS', maskedExcerpt: '****', label: null },
          ],
        }}
      />,
    );
    expect(screen.getByText('Possible API key or token in Root cause: gh****9x')).toBeVisible();
    expect(screen.getByText('Possible customer name in Scope: Ng****an')).toBeVisible();
    expect(screen.getByText('Possible sensitive data in Symptoms: ****')).toBeVisible();
    expect(screen.queryByText(NOT_CHECKED)).toBeNull();

    rerender(<AiFindings row={{ aiDrafted: true, aiChecked: false, findings: [] }} />);
    expect(screen.getByText(NOT_CHECKED)).toBeVisible();

    for (const row of [
      { aiDrafted: true, aiChecked: true, findings: [] },
      { aiDrafted: false, aiChecked: null, findings: [] },
    ]) {
      rerender(<AiFindings row={row} />);
      expect(container).toBeEmptyDOMElement();
    }
  });
});

describe('AI drafts on the Import Preview', () => {
  beforeAll(async () => {
    await import('../pages/ImportPreviewPage');
  });

  beforeEach(() => seedJiraPreview());

  afterEach(() => {
    server.events.removeAllListeners();
  });

  async function openPreview() {
    renderApp('/import/preview?previewId=1', { role: 'PROJECT_MANAGER' });
    await screen.findByLabelText('Select row 1');
  }

  function rowOf(rowNo: number): HTMLElement {
    const row = screen.getByLabelText(`Select row ${rowNo}`).closest('tr');
    if (!row) throw new Error(`no row ${rowNo}`);
    return row;
  }

  async function openRow(rowNo: number) {
    fireEvent.click(within(rowOf(rowNo)).getByRole('button', { name: /^Preview / }));
    return activeDialog('Import Ticket Preview');
  }

  /** The mock AI drafts one row per read of the Summary. */
  async function draftAllRows() {
    await startImportPreviewAiFill(1);
    let preview = await getImportPreview(1);
    while (preview.aiFill?.status === 'RUNNING') preview = await getImportPreview(1);
    return preview;
  }

  function countConfirms() {
    const confirms = { count: 0 };
    server.events.on('request:start', ({ request }) => {
      if (request.url.endsWith('/previews/1/confirm')) confirms.count += 1;
    });
    return confirms;
  }

  it('AC-019.5 AC-019.6 tags the row, opens its draft in fields and drops Not opened once opened', async () => {
    await draftAllRows();
    await openPreview();
    expect(within(rowOf(1)).getByText('AI drafted')).toBeInTheDocument();
    expect(within(rowOf(1)).getByText('Not opened')).toBeInTheDocument();

    const dialog = await openRow(1);

    expect(await within(dialog).findByRole('textbox', { name: 'Root cause' })).toHaveValue(
      'The access point firmware dropped clients after 30 minutes.',
    );
    expect(within(dialog).getByText('AI drafted')).toBeInTheDocument();
    expect(
      within(dialog).getByText('Possible internal IP address in Resolution steps: 10.0.•••.•••'),
    ).toBeInTheDocument();
    await waitFor(() => expect(within(rowOf(1)).queryByText('Not opened')).toBeNull());
    expect(within(rowOf(2)).getByText('Not opened')).toBeInTheDocument();
    // The Summary count follows (AC-019.8).
    const notOpened = screen.getByText('Not opened', { selector: '.ant-typography' });
    await waitFor(() => expect(notOpened.closest('.ant-card')).toHaveTextContent('2'));
  });

  it('AC-019.6 a row opened before AI drafted it is read again when its popup opens', async () => {
    const client = createQueryClient(); // the app's cache keeps a read for 30 seconds
    const openPopup = () =>
      renderHook(() => useImportPreviewRow(1, 1), {
        wrapper: ({ children }) => (
          <QueryClientProvider client={client}>{children}</QueryClientProvider>
        ),
      });
    const before = openPopup();
    await waitFor(() => expect(before.result.current.data?.status).toBe('NEEDS_SOLUTION'));
    before.unmount();
    await draftAllRows();

    const { result } = openPopup();

    // The fields start from the first data they get, so it must not be the old row.
    await waitFor(() => expect(result.current.data).toBeDefined());
    expect(result.current.data).toMatchObject({ aiDrafted: true, status: 'VALID' });
  });

  it('AC-019.7 Finish asks about the drafts not opened: Cancel sends nothing, OK publishes', async () => {
    await draftAllRows();
    const confirms = countConfirms();
    await openPreview();
    const finish = screen.getByRole('button', { name: 'Finish' });

    fireEvent.click(finish);
    const dialog = await activeDialog();
    expect(dialog).toHaveTextContent(
      '3 AI-drafted row(s) have not been opened. Publish them anyway?',
    );
    fireEvent.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    await waitFor(() => expect(dialog).toHaveClass('ant-zoom-leave'));
    expect(confirms.count).toBe(0);
    expect(finish).toBeEnabled();
    expect(rowOf(1)).toHaveTextContent('Valid');

    fireEvent.click(finish);
    const again = await activeDialog();
    expect(again).toHaveTextContent(
      '3 AI-drafted row(s) have not been opened. Publish them anyway?',
    );
    expect(confirms.count).toBe(0);
    fireEvent.click(within(again).getByRole('button', { name: 'Publish anyway' }));

    expect(await screen.findByText(msg('MSG32', { created: 3, skipped: 0 }))).toBeInTheDocument();
    expect(confirms.count).toBe(1);
  });

  it('AC-019.7 Confirm of a file without Solutions asks the same and publishes on OK', async () => {
    seedFileWithoutSolutions();
    const { content } = await getImportPreviewRows(1, { size: 100 });
    const errorRows = content.filter((row) => row.status === 'ERROR').map((row) => row.rowNo);
    await removeImportPreviewRows(1, { rowNumbers: errorRows });
    const { aiDraftedNotOpenedCount = 0 } = await draftAllRows();
    const confirms = countConfirms();
    await openPreview();

    fireEvent.click(screen.getByRole('button', { name: 'Confirm' }));

    expect(aiDraftedNotOpenedCount).toBeGreaterThan(0);
    const dialog = await activeDialog();
    expect(dialog).toHaveTextContent(msg('MSG_NEW_IMPORT_1', { count: aiDraftedNotOpenedCount }));
    expect(confirms.count).toBe(0);

    fireEvent.click(within(dialog).getByRole('button', { name: 'Publish anyway' }));
    expect(
      await screen.findByText(msg('MSG32', { created: aiDraftedNotOpenedCount, skipped: 5 })),
    ).toBeInTheDocument();
    expect(confirms.count).toBe(1);
  });

  it('AC-019.7 Finish does not ask once every draft was opened', async () => {
    await draftAllRows();
    for (const rowNo of [1, 2, 3]) await getImportPreviewRow(1, rowNo);
    const confirms = countConfirms();
    await openPreview();

    fireEvent.click(screen.getByRole('button', { name: 'Finish' }));

    await waitFor(() => expect(confirms.count).toBe(1));
    expect(screen.queryByRole('dialog')).toBeNull();
  });

  it('AC-019.5 AC-019.6 shows the tags and findings of a Removed row in the read-only popup', async () => {
    const row: ImportPreviewRowResponse = {
      rowNo: 1,
      status: 'REMOVED',
      errors: [],
      aiDrafted: true,
      opened: true,
      findingCount: 1,
      findings: [{ kind: 'EMAIL', section: 'WORKAROUND', maskedExcerpt: 'an****vn' }],
      aiChecked: false,
    };
    server.use(
      http.get('*/api/v1/imports/previews/1/rows', () =>
        HttpResponse.json({
          content: [row],
          page: { size: 20, number: 0, totalElements: 1, totalPages: 1 },
        }),
      ),
      http.get('*/api/v1/imports/previews/1/rows/1', () => HttpResponse.json(row)),
    );
    await openPreview();

    const dialog = await openRow(1);

    expect(await within(dialog).findByText('AI drafted')).toBeInTheDocument();
    expect(
      within(dialog).getByText('Possible email address in Workaround: an****vn'),
    ).toBeInTheDocument();
    expect(within(dialog).getByText(NOT_CHECKED)).toBeInTheDocument();
    expect(within(dialog).queryByRole('textbox')).toBeNull();
  });
});

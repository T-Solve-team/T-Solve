import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import {
  fillImportPreviewSolution,
  getGetImportPreviewQueryKey,
  getListImportDraftsQueryKey,
  removeImportPreviewRows,
  type FillSolutionRequest,
  type ImportResultResponse,
} from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';
import { previewResponse, seedJiraImport } from '../mocks/data';
import { seedJiraPreview } from '../mocks/handlers';

/** The Jira preview of the mock backend: ITSUP-1001…1003, all Needs Solution, resolved 2026-10-01 to 2026-10-15. */
const PATH = '/import/preview?previewId=1';
/** The PM's saved Draft of the mock backend (mocks/handlers.ts), saved 2026-10-16 09:30 Vietnam time. */
const DRAFT_PATH = '/import/preview?previewId=900';

const solution = {
  symptoms: 'Wi-Fi drops every few minutes',
  rootCause: 'Access point on a crowded channel',
  resolutionSteps: 'Move the access point to channel 36',
  scope: 'Meeting rooms on floor 3',
} satisfies Omit<FillSolutionRequest, 'rowNumbers'>;

function rowOf(rowNo: number): HTMLElement {
  const row = screen.getByLabelText(`Select row ${rowNo}`).closest('tr');
  if (!row) throw new Error(`no row ${rowNo}`);
  return row;
}

function statCard(label: 'Valid' | 'Removed' | 'Needs Solution'): HTMLElement {
  const card = screen.getByText(label, { selector: '.ant-typography' }).closest('.ant-card');
  if (!(card instanceof HTMLElement)) throw new Error(`no ${label} card`);
  return card;
}

async function activeDialog(name?: string) {
  return waitFor(() => {
    const open = screen
      .getAllByRole('dialog', name ? { name } : undefined)
      .find((dialog) => !dialog.classList.contains('ant-zoom-leave'));
    if (!open) throw new Error('no open dialog');
    return open;
  });
}

/** The POST requests (Finish, Save as draft, Fill solution, Remove) that reach the mock backend, by path. */
function recordPosts() {
  const paths: string[] = [];
  server.events.on('request:start', ({ request }) => {
    if (request.method !== 'GET') paths.push(new URL(request.url).pathname);
  });
  return paths;
}

function writeSolution(dialog: HTMLElement) {
  for (const [label, text] of [
    ['Symptoms', solution.symptoms],
    ['Root cause', solution.rootCause],
    ['Resolution steps', solution.resolutionSteps],
    ['Scope', solution.scope],
  ] as const) {
    fireEvent.change(within(dialog).getByRole('textbox', { name: label }), {
      target: { value: text },
    });
  }
}

async function openPreview(path = PATH) {
  const user = userEvent.setup();
  const view = renderApp(path, { role: 'PROJECT_MANAGER' });
  await screen.findByRole('table', { name: 'Import rows' });
  await screen.findByText(path === PATH ? 'ITSUP-1001' : 'ITSUP-1003');
  return { user, ...view };
}

/** Every issue gets a Solution, so Finish is enabled (AC-002.10). */
async function solveAll() {
  await fillImportPreviewSolution(1, { ...solution, rowNumbers: [1, 2, 3] });
}

async function openRow(user: ReturnType<typeof userEvent.setup>, rowNo: number) {
  await user.click(within(rowOf(rowNo)).getByRole('button', { name: /^Preview / }));
  const dialog = await activeDialog('Import Ticket Preview');
  await within(dialog).findByText(`ITSUP-100${rowNo}`);
  return dialog;
}

describe('Import Preview of a Jira pull', () => {
  beforeAll(async () => {
    await import('./ImportPreviewPage');
  });

  beforeEach(() => {
    seedJiraPreview();
  });

  afterEach(() => {
    server.events.removeAllListeners();
  });

  describe('Summary', () => {
    it('AC-002.1 shows Jira import, the date range, the Valid, Removed and Needs Solution counts and each issue with its Jira key, summary, assignee, resolved date and result', async () => {
      await openPreview();
      expect(screen.getByText('Jira import')).toBeInTheDocument();
      expect(screen.getByText('Resolved from: 01/10/2026')).toBeInTheDocument();
      expect(screen.getByText('Resolved to: 15/10/2026')).toBeInTheDocument();
      expect(statCard('Valid')).toHaveTextContent('0');
      expect(statCard('Removed')).toHaveTextContent('0');
      expect(statCard('Needs Solution')).toHaveTextContent('3');
      // A Jira issue is never an Error row.
      expect(screen.queryByText('Error', { selector: '.ant-typography' })).toBeNull();

      const row = rowOf(1);
      for (const text of [
        'ITSUP-1001',
        'Wi-Fi drops in meeting room 1',
        'Phạm Quốc Bảo',
        '15/10/2026',
        'Needs Solution',
      ]) {
        expect(row).toHaveTextContent(text);
      }
    });

    it('AC-002.1 shows the resolved date as dd/MM/yyyy in the table and in both popups (BUG-631)', async () => {
      function expectResolvedDate(container: HTMLElement) {
        expect(container).toHaveTextContent('15/10/2026');
        expect(container).not.toHaveTextContent('2026-10-15');
      }

      await removeImportPreviewRows(1, { rowNumbers: [2] });
      const { user } = await openPreview();
      expectResolvedDate(rowOf(1));

      const editable = await openRow(user, 1);
      expectResolvedDate(editable);
      await user.click(within(editable).getByRole('button', { name: 'Cancel' }));
      await waitFor(() => expect(editable).toHaveClass('ant-zoom-leave'));

      const readOnly = await openRow(user, 2);
      expectResolvedDate(readOnly);
    });

    it('AC-001.3 shows MSG35 without a count placeholder (BUG-396)', async () => {
      const preview = previewResponse(seedJiraImport(1, 'p', '2026-10-01', '2026-10-15'));
      server.use(
        http.get('*/api/v1/imports/previews/1', () =>
          Response.json({ ...preview, message: { code: 'MSG35', params: {} } }),
        ),
      );
      await openPreview();
      const warning = screen.getByText(msg('MSG35'));
      expect(warning).toBeInTheDocument();
      expect(warning).not.toHaveTextContent('{count}');
    });
  });

  describe('Finish', () => {
    it('AC-002.10 labels the import button Finish, keeps it disabled while an issue Needs Solution and enables it once the last one gets a Solution', async () => {
      await fillImportPreviewSolution(1, { ...solution, rowNumbers: [1, 2] });
      const { user } = await openPreview();
      expect(screen.queryByRole('button', { name: 'Confirm' })).not.toBeInTheDocument();
      expect(screen.getByRole('button', { name: 'Finish' })).toBeDisabled();
      const dialog = await openRow(user, 3);
      writeSolution(dialog);

      await user.click(within(dialog).getByRole('button', { name: 'Apply' }));

      await waitFor(() => expect(screen.getByRole('button', { name: 'Finish' })).toBeEnabled());
    });

    it('AC-003.1 publishes on Finish, shows MSG32 and opens Import Tickets without MSG37', async () => {
      await solveAll();
      const { user, router } = await openPreview();

      await user.click(screen.getByRole('button', { name: 'Finish' }));

      expect(await screen.findByText(msg('MSG32', { created: 3, skipped: 0 }))).toBeInTheDocument();
      await waitFor(() => expect(router.state.location.pathname).toBe('/import'));
      expect(screen.queryByText(msg('MSG37'))).not.toBeInTheDocument();
      // No MSG38 dialog when no issue was skipped.
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    });

    it('AC-003.2 shows MSG38 with the skipped issues next to MSG32 after Finish', async () => {
      const notice = { code: 'MSG38', params: { count: 2, issue_keys: 'ITSUP-1001, ITSUP-1002' } };
      server.use(
        http.post('*/api/v1/imports/previews/1/confirm', () =>
          HttpResponse.json<ImportResultResponse>({
            importBatchId: 7,
            created: 1,
            skipped: 2,
            message: { code: 'MSG32', params: { created: 1, skipped: 2 } },
            notice,
          }),
        ),
      );
      await solveAll();
      const { user, router } = await openPreview();

      await user.click(screen.getByRole('button', { name: 'Finish' }));

      expect(await screen.findByRole('dialog')).toHaveTextContent(msg('MSG38', notice.params));
      expect(screen.getByText(msg('MSG32', { created: 1, skipped: 2 }))).toBeInTheDocument();
      await waitFor(() => expect(router.state.location.pathname).toBe('/import'));
    });
  });

  describe('Remove', () => {
    it('AC-002.10 enables Finish when the last Needs Solution issue is removed (the issues left are Valid or Removed) and disables it when no Valid issue is left', async () => {
      await fillImportPreviewSolution(1, { ...solution, rowNumbers: [1] });
      await removeImportPreviewRows(1, { rowNumbers: [2] });
      const { user } = await openPreview();
      expect(screen.getByRole('button', { name: 'Finish' })).toBeDisabled();

      await user.click(screen.getByLabelText('Select row 3'));
      await user.click(screen.getByRole('button', { name: 'Remove' }));
      await waitFor(() => expect(screen.getByRole('button', { name: 'Finish' })).toBeEnabled());

      await user.click(screen.getByLabelText('Select row 1'));
      await user.click(screen.getByRole('button', { name: /Remove/ }));
      await waitFor(() => expect(statCard('Removed')).toHaveTextContent('3'));
      expect(screen.getByRole('button', { name: 'Finish' })).toBeDisabled();
    });
  });

  describe('Fill solution', () => {
    it('AC-002.6 asks MSG36 with the number of selected issues that already have a Solution', async () => {
      await fillImportPreviewSolution(1, { ...solution, rowNumbers: [1] });
      const posts = recordPosts();
      const { user } = await openPreview();
      for (const rowNo of [1, 2, 3]) await user.click(screen.getByLabelText(`Select row ${rowNo}`));
      await user.click(screen.getByRole('button', { name: 'Fill solution' }));
      const dialog = await screen.findByRole('dialog', { name: 'Import Ticket Preview' });
      writeSolution(dialog);

      await user.click(within(dialog).getByRole('button', { name: 'Apply' }));
      const question = (await screen.findByText(msg('MSG36', { count: 1 }))).closest(
        '[role="dialog"]',
      );
      if (!(question instanceof HTMLElement)) throw new Error('no MSG36 dialog');
      expect(posts).toHaveLength(0);
      await user.click(within(question).getByRole('button', { name: 'Replace' }));

      await waitFor(() => expect(statCard('Valid')).toHaveTextContent('3'));
      expect(posts).toEqual(['/api/v1/imports/previews/1/fill-solution']);
    });
  });

  describe('Save as draft', () => {
    it('AC-004.1 AC-002.11 saves the preview as a Draft, shows MSG41 and asks the saved Draft question on Cancel (BUG-627)', async () => {
      const posts = recordPosts();
      const { user, router } = await openPreview();

      await user.click(screen.getByRole('button', { name: 'Save as draft' }));

      expect(await screen.findByText(msg('MSG41'))).toBeInTheDocument();
      expect(posts).toEqual(['/api/v1/imports/previews/1/draft']);
      expect(router.state.location.pathname).toBe('/import/preview');
      expect(screen.getByRole('table', { name: 'Import rows' })).toBeInTheDocument();

      await user.click(screen.getByRole('button', { name: 'Cancel' }));
      const dialog = await screen.findByRole('dialog');
      // The question follows the preview, which is read again after the save.
      await waitFor(() => expect(dialog).toHaveTextContent(msg('MSG_NEW_IMPORT_4')));
    });
  });

  describe('leaving', () => {
    it('AC-002.11 asks MSG37 on Cancel and before leaving for another screen: Cancel in the dialog stays, OK leaves without importing', async () => {
      const posts = recordPosts();
      const { user, router } = await openPreview();
      const cancel = screen.getByRole('button', { name: 'Cancel' });

      await user.click(cancel);
      let dialog = await screen.findByRole('dialog');
      expect(dialog).toHaveTextContent(msg('MSG37'));
      await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
      await waitFor(() => expect(dialog).toHaveClass('ant-zoom-leave'));
      expect(router.state.location.pathname).toBe('/import/preview');

      await user.click(cancel);
      dialog = await activeDialog();
      await user.click(within(dialog).getByRole('button', { name: 'Leave' }));

      await waitFor(() => expect(router.state.location.pathname).toBe('/import'));
      expect(posts).toHaveLength(0);

      // The same question before leaving for another screen, from the preview opened again.
      // The preview's leave guard goes away only once Import Tickets is on screen.
      await screen.findByRole('button', { name: 'Upload' });
      await act(() => router.navigate(PATH));
      await screen.findByText('ITSUP-1001');
      await act(() => router.navigate('/my-profile'));
      dialog = await activeDialog();
      expect(dialog).toHaveTextContent(msg('MSG37'));
      expect(router.state.location.pathname).toBe('/import/preview');
      await user.click(within(dialog).getByRole('button', { name: 'Leave' }));

      await waitFor(() => expect(router.state.location.pathname).toBe('/my-profile'));
    });

    it('AC-002.11 AC-004.3 keeps a row Removed after leaving and reopening a Draft (BUG-627)', async () => {
      const posts = recordPosts();
      const { user, router } = await openPreview(DRAFT_PATH);

      await user.click(screen.getByLabelText('Select row 1'));
      await user.click(screen.getByRole('button', { name: 'Remove' }));
      await waitFor(() => expect(rowOf(1)).toHaveTextContent('Removed'));

      await user.click(screen.getByRole('button', { name: 'Cancel' }));
      const dialog = await screen.findByRole('dialog');
      expect(dialog).toHaveTextContent(msg('MSG_NEW_IMPORT_4'));
      expect(dialog).not.toHaveTextContent('Unsaved changes');
      await user.click(within(dialog).getByRole('button', { name: 'Leave' }));

      await waitFor(() => expect(router.state.location.pathname).toBe('/import'));
      await user.click(await screen.findByRole('tab', { name: /^Drafts/ }));
      const drafts = await screen.findByRole('table', { name: 'Drafts' });
      expect(await within(drafts).findByText('16/10/2026 09:30')).toBeInTheDocument();
      expect(within(drafts).getByText('2')).toBeInTheDocument();
      await user.click(within(drafts).getByRole('button', { name: /^Open Draft/ }));
      await screen.findByText('ITSUP-1001');
      expect(rowOf(1)).toHaveTextContent('Removed');
      expect(posts).toEqual(['/api/v1/imports/previews/900/remove-rows']);
    });
  });

  describe('a preview that is gone (design Edge 10)', () => {
    /** Another tab pulled again: the backend deleted this preview, so every request about it answers 404. */
    function deletePreview() {
      server.use(
        http.all('*/api/v1/imports/previews/1', () => problem(404, 'MSG04')),
        http.all('*/api/v1/imports/previews/1/*', () => problem(404, 'MSG04')),
      );
    }

    it('AC-002.8 opens Import Tickets without MSG37 when the preview is read again', async () => {
      const { router, queryClient } = await openPreview();
      deletePreview();

      await act(() => queryClient.invalidateQueries({ queryKey: getGetImportPreviewQueryKey(1) }));

      await waitFor(() => expect(router.state.location.pathname).toBe('/import'));
      expect(screen.queryByText(msg('MSG37'))).not.toBeInTheDocument();
    });

    it.each(['Finish', 'Save as draft', 'Remove', 'Apply'])(
      'AC-002.8 opens Import Tickets without MSG37 when %s answers 404',
      async (action) => {
        await solveAll();
        const { user, router } = await openPreview();
        if (action === 'Remove') await user.click(screen.getByLabelText('Select row 1'));
        // The popup has read its issue before the preview is deleted.
        const dialog = action === 'Apply' ? await openRow(user, 1) : null;
        deletePreview();

        await user.click(
          dialog
            ? within(dialog).getByRole('button', { name: 'Apply' })
            : screen.getByRole('button', { name: action }),
        );

        await waitFor(() => expect(router.state.location.pathname).toBe('/import'));
        expect(screen.queryByText(msg('MSG37'))).not.toBeInTheDocument();
      },
    );
  });

  describe('Import Ticket Preview popup', () => {
    function expectSnapshot(dialog: HTMLElement, issueKey = 'ITSUP-1001') {
      expect(within(dialog).getByText('Comments')).toBeInTheDocument();
      expect(within(dialog).getByText('Moved the access point.')).toBeInTheDocument();
      expect(within(dialog).getByText(/Lê Văn Tùng/)).toHaveTextContent('02/10/2026 10:15');
      expect(within(dialog).getByText('Source link')).toBeInTheDocument();
      const url = `https://acme.atlassian.net/browse/${issueKey}`;
      const link = within(dialog).getByRole('link', { name: url });
      expect(link).toHaveAttribute('href', url);
      expect(link).toHaveAttribute('target', '_blank');
    }

    it('AC-002.2 shows the comments with author and date and the link to the issue in Jira while writing its Solution', async () => {
      const { user } = await openPreview();
      const dialog = await openRow(user, 1);
      expectSnapshot(dialog);
      expect(within(dialog).getByRole('textbox', { name: 'Symptoms' })).toBeInTheDocument();
    });

    it('AC-002.2 shows the comments and the link to Jira for a Removed issue, read-only', async () => {
      await removeImportPreviewRows(1, { rowNumbers: [1] });
      const { user } = await openPreview();
      const dialog = await openRow(user, 1);
      expectSnapshot(dialog);
      expect(within(dialog).queryByRole('textbox')).not.toBeInTheDocument();
      const footerClose = within(dialog).getAllByRole('button', { name: 'Close' }).pop();
      if (!footerClose) throw new Error('no Close button');
      await user.click(footerClose);
      await waitFor(() => expect(dialog).toHaveClass('ant-zoom-leave'));
    });
  });

  it('AC-017.8 AC-017.9 publishes one issue at once with Apply & publish; the others stay', async () => {
    const posts = recordPosts();
    const { user } = await openPreview();
    const dialog = await openRow(user, 2);
    writeSolution(dialog);

    await user.click(within(dialog).getByRole('button', { name: 'Apply & publish' }));

    expect(await screen.findByText(msg('MSG32', { created: 1, skipped: 0 }))).toBeInTheDocument();
    expect(posts).toEqual([
      '/api/v1/imports/previews/1/fill-solution',
      '/api/v1/imports/previews/1/rows/2/publish',
    ]);
    const table = screen.getByRole('table', { name: 'Import rows' });
    await waitFor(() => expect(within(table).queryByText('ITSUP-1002')).not.toBeInTheDocument());
    expect(within(table).getByText('ITSUP-1001')).toBeInTheDocument();
    expect(statCard('Needs Solution')).toHaveTextContent('2');
    await waitFor(() => expect(dialog).toHaveClass('ant-zoom-leave'));
  });

  it('AC-017.10 stays on the preview when only the row is gone, e.g. published in another tab (BUG-350)', async () => {
    server.use(
      http.post('*/api/v1/imports/previews/1/rows/2/publish', () => problem(404, 'MSG04')),
    );
    const { user, router } = await openPreview();
    const dialog = await openRow(user, 2);
    writeSolution(dialog);
    let previewReads = 0;
    server.events.on('response:mocked', ({ request }) => {
      if (new URL(request.url).pathname === '/api/v1/imports/previews/1') previewReads += 1;
    });

    await user.click(within(dialog).getByRole('button', { name: 'Apply & publish' }));

    expect(await screen.findByText(msg('MSG04'))).toBeInTheDocument();
    // Read again after the save and after the 404: it still exists, so the page and the popup stay.
    await waitFor(() => expect(previewReads).toBeGreaterThanOrEqual(2));
    expect(router.state.location.pathname).toBe('/import/preview');
    expect(screen.getByRole('dialog', { name: 'Import Ticket Preview' })).toBeInTheDocument();
  });

  it('AC-017.10 leaves for Import Tickets when the publish finds the preview gone (BUG-350)', async () => {
    const { user, router } = await openPreview();
    const dialog = await openRow(user, 2);
    writeSolution(dialog);
    server.use(
      http.post('*/api/v1/imports/previews/1/rows/2/publish', () => problem(404, 'MSG04')),
      http.get('*/api/v1/imports/previews/1', () => problem(404, 'MSG04')),
    );

    await user.click(within(dialog).getByRole('button', { name: 'Apply & publish' }));

    await waitFor(() => expect(router.state.location.pathname).toBe('/import'));
  });

  it('AC-017.9 reads the Drafts list again after Apply & publish, so its row count is current (BUG-351)', async () => {
    const { user, queryClient } = await openPreview(DRAFT_PATH);
    const invalidate = vi.spyOn(queryClient, 'invalidateQueries');
    const dialog = await openRow(user, 3);
    writeSolution(dialog);

    await user.click(within(dialog).getByRole('button', { name: 'Apply & publish' }));

    await screen.findByText(msg('MSG32', { created: 1, skipped: 0 }));
    expect(invalidate).toHaveBeenCalledWith({ queryKey: getListImportDraftsQueryKey() });
  });
});

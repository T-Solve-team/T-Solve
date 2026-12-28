import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import { http } from 'msw';
import { server } from '@/mocks/server';
import {
  fillImportPreviewSolution,
  getGetImportPreviewQueryKey,
  getGetImportPreviewRowsQueryKey,
  publishImportPreviewRow,
  type FillSolutionRequest,
} from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';
import { seedPreview } from '../mocks/data';
import { seedFileWithoutSolutions } from '../mocks/handlers';
import tableStyles from '../components/ImportPreviewTable.module.css';

/** The seed preview of the mock backend: 25 rows, 20 Valid, 4 Error, 1 Removed (mocks/data.ts). */
const PATH = '/import/preview?previewId=1';

function rowOf(rowNo: number): HTMLElement {
  const row = screen.getByLabelText(`Select row ${rowNo}`).closest('tr');
  if (!row) throw new Error(`no row ${rowNo}`);
  return row;
}

/** The Summary's StatCard with this label. */
function statCard(label: 'Valid' | 'Error' | 'Removed' | 'Needs Solution'): HTMLElement {
  const card = screen.getByText(label, { selector: '.ant-typography' }).closest('.ant-card');
  if (!(card instanceof HTMLElement)) throw new Error(`no ${label} card`);
  return card;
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

/** Counts the confirm requests that reach the mock backend. */
function countConfirms() {
  const calls = { count: 0 };
  server.events.on('request:start', ({ request }) => {
    if (request.method === 'POST' && new URL(request.url).pathname.endsWith('/confirm')) {
      calls.count += 1;
    }
  });
  return calls;
}

async function openPreview() {
  const view = renderApp(PATH, { role: 'PROJECT_MANAGER' });
  await screen.findByRole('table', { name: 'Import rows' });
  await screen.findByText('ITSUP-0871');
  return view;
}

describe('ImportPreviewPage', () => {
  beforeAll(async () => {
    await import('./ImportPreviewPage');
  });

  afterEach(() => {
    server.events.removeAllListeners();
  });

  it('AC-009.1 AC-009.2 AC-009.3 AC-009.4 AC-009.5 AC-010.1 AC-010.2 AC-010.3 AC-015.4 AC-015.7 AC-004.1 AC-019.1 shows Summary, rows, pagination, read-only popup with error retry, Remove, unknown error, zero-Valid disable and rows retry', async () => {
    const { router, queryClient } = await openPreview();

    // AC-009.1, AC-015.4, AC-015.7, AC-004.1: CSV-with-Solutions Summary & controls.
    expect(screen.getByText('itsup-resolved-2026-09.csv')).toBeInTheDocument();
    for (const [label, value] of [
      ['Valid', '20'],
      ['Error', '4'],
      ['Removed', '1'],
    ] as const) {
      expect(statCard(label)).toHaveTextContent(value);
    }
    expect(screen.getByText(msg('MSG30', { count: 4 }))).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Fill solution' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'AI fill' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Save as draft' })).not.toBeInTheDocument();
    expect(screen.queryByText('Needs Solution', { selector: '.ant-typography' })).toBeNull();
    expect(screen.getByRole('button', { name: 'Confirm' })).toBeEnabled();

    // AC-009.2 & AC-009.3: Table columns, row content, Removed disabled checkbox and paging.
    const table = screen.getByRole('table', { name: 'Import rows' });
    for (const column of ['Ticket ID', 'Title', 'Author', 'Resolved', 'Solution', 'Result']) {
      expect(within(table).getByRole('columnheader', { name: column })).toBeInTheDocument();
    }
    expect(within(table).getAllByRole('checkbox', { name: /^Select row/ })).toHaveLength(20);
    expect(screen.getByText('Total 25 items')).toBeInTheDocument();

    const valid = rowOf(1);
    for (const text of [
      'ITSUP-0871',
      'Outlook keeps asking for password after M365 migration',
      'Nguyễn Thị Thu Hà',
      '2026-09-12',
      'Symptoms',
      'Root cause',
      'Resolution steps',
      'Workaround',
      'Scope',
      'Valid',
    ]) {
      expect(valid).toHaveTextContent(text);
    }
    expect(rowOf(2)).toHaveTextContent(msg('MSG01', { field_name: 'Root cause' }));
    expect(rowOf(3)).toHaveTextContent(msg('MSG_NEW_3', { ticket_id: 'ITSUP-0880' }));
    expect(rowOf(5)).toHaveTextContent(msg('MSG31', { ticket_id: 'ITSUP-0715' }));
    expect(rowOf(6)).toHaveTextContent('Removed');
    expect(screen.getByLabelText('Select row 6')).toBeDisabled();

    fireEvent.click(screen.getByRole('listitem', { name: '2' }));
    expect(await screen.findByLabelText('Select row 21')).toBeInTheDocument();
    expect(screen.queryByLabelText('Select row 1')).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole('listitem', { name: '1' }));
    await screen.findByLabelText('Select row 1');

    // AC-009.3: Remove disabled until a row is selected.
    const remove = screen.getByRole('button', { name: 'Remove' });
    expect(remove).toBeDisabled();
    fireEvent.click(screen.getByLabelText('Select row 1'));
    expect(screen.getByLabelText('Select row 1')).toBeChecked();
    expect(remove).toBeEnabled();

    // AC-009.4, AC-010.1, AC-010.2: Read-only popup with all fields, then Close keeping selection.
    fireEvent.click(within(rowOf(2)).getByRole('button', { name: /^Preview / }));
    let dialog = await activeDialog('Import Ticket Preview');
    await within(dialog).findByText('ITSUP-0872');
    for (const text of [
      'VPN drops during Teams calls',
      'Users report the problem after the latest Windows update.',
      'Phạm Quốc Bảo',
      '2026-09-14',
      'Outlook asks for the password again every few minutes after the M365 migration.',
      '1. Remove the Outlook profile. 2. Clear the cached credentials. 3. Create the profile again.',
      'Use Outlook on the web until the profile is recreated.',
      'Windows laptops with Outlook 2019 or later.',
      'Error',
      msg('MSG01', { field_name: 'Root cause' }),
    ]) {
      expect(within(dialog).getByText(text)).toBeInTheDocument();
    }
    for (const label of [
      'Ticket ID',
      'Title',
      'Description',
      'Author',
      'Resolved date',
      'Symptoms',
      'Root cause',
      'Resolution steps',
      'Workaround',
      'Scope',
      'Result',
      'Error details',
    ]) {
      expect(within(dialog).getByText(label)).toBeInTheDocument();
    }
    expect(within(dialog).queryByRole('textbox')).not.toBeInTheDocument();

    let footerClose = within(dialog).getAllByRole('button', { name: 'Close' }).pop();
    if (!footerClose) throw new Error('no Close button');
    fireEvent.click(footerClose);
    await waitFor(() => expect(dialog).toHaveClass('ant-zoom-leave'));
    expect(screen.queryByText(msg('MSG_NEW_IMPORT_3'))).not.toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/import/preview');
    expect(screen.getByLabelText('Select row 1')).toBeChecked();

    // AC-010.3: Row load error stays inside the popup and recovers on Try again.
    server.use(http.get('*/api/v1/imports/previews/1/rows/:rowNo', () => problem(500)));
    fireEvent.click(within(rowOf(1)).getByRole('button', { name: /^Preview / }));
    dialog = await activeDialog('Import Ticket Preview');
    expect(await within(dialog).findByRole('alert')).toHaveTextContent(msg('MSG06'));
    expect(screen.getByRole('table', { name: 'Import rows' })).toBeInTheDocument();
    server.resetHandlers();
    fireEvent.click(within(dialog).getByRole('button', { name: 'Try again' }));
    await within(dialog).findByText('ITSUP-0871');
    footerClose = within(dialog).getAllByRole('button', { name: 'Close' }).pop();
    if (!footerClose) throw new Error('no Close button');
    fireEvent.click(footerClose);
    await waitFor(() => expect(dialog).toHaveClass('ant-zoom-leave'));

    // AC-009.3: Remove updates Summary, rows and clears selection.
    fireEvent.click(screen.getByLabelText('Select row 2'));
    fireEvent.click(remove);
    await waitFor(() => expect(statCard('Removed')).toHaveTextContent('3'));
    expect(statCard('Valid')).toHaveTextContent('19');
    expect(statCard('Error')).toHaveTextContent('3');
    await waitFor(() => expect(screen.getByLabelText('Select row 1')).toBeDisabled());
    expect(rowOf(1)).toHaveTextContent('Removed');
    expect(rowOf(2)).toHaveTextContent('Removed');
    expect(screen.queryAllByRole('checkbox', { checked: true })).toHaveLength(0);
    expect(screen.getByRole('button', { name: /Remove/ })).toBeDisabled();

    // AC-009.1, AC-009.2 (edge case 38), AC-009.5 (edge case 35): no MSG30, unknown row error → MSG06, 0 Valid disables Confirm, omitted aiDraftedNotOpenedCount defaults to 0.
    const { aiDraftedNotOpenedCount: _omitted, ...previewWithoutNotOpened } = seedPreview();
    const rowsWithUnknown = previewWithoutNotOpened.rows.content.map((row) =>
      row.rowNo === 2 ? { ...row, errors: [{ code: 'MSG999', field: null, params: {} }] } : row,
    );
    server.use(
      http.get('*/api/v1/imports/previews/1', () =>
        Response.json({
          ...previewWithoutNotOpened,
          errorCount: 0,
          validCount: 0,
          message: null,
        }),
      ),
      http.get('*/api/v1/imports/previews/1/rows', () =>
        Response.json({ ...previewWithoutNotOpened.rows, content: rowsWithUnknown }),
      ),
    );
    await act(() =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: getGetImportPreviewQueryKey(1) }),
        queryClient.invalidateQueries({ queryKey: getGetImportPreviewRowsQueryKey(1) }),
      ]),
    );
    await waitFor(() => expect(screen.queryByRole('alert')).not.toBeInTheDocument());
    expect(screen.getByRole('button', { name: 'Confirm' })).toBeDisabled();
    expect(rowOf(2)).toHaveTextContent(msg('MSG06'));

    // Rows table load failure shows MSG06 and recovers on Try again.
    server.use(http.get('*/api/v1/imports/previews/1/rows', () => problem(500, 'MSG06')));
    await act(() =>
      queryClient.invalidateQueries({ queryKey: getGetImportPreviewRowsQueryKey(1) }),
    );
    expect(await screen.findByRole('alert')).toHaveTextContent(msg('MSG06'));
    server.resetHandlers();
    fireEvent.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByText('ITSUP-0871')).toBeInTheDocument();
  });

  it('AC-009.11 AC-009.12 AC-009.13 shows Summary and rows loading states, retries 500, shows 404/403 errors and redirects invalid previewId', async () => {
    let resolvePreview: () => void = () => {};
    const previewPending = new Promise<void>((resolve) => {
      resolvePreview = resolve;
    });
    server.use(
      http.get('*/api/v1/imports/previews/1', async () => {
        await previewPending;
        return problem(500, 'MSG06');
      }),
    );
    const { router } = renderApp(PATH, { role: 'PROJECT_MANAGER' });
    expect(await screen.findByText('Loading ...')).toBeInTheDocument();
    resolvePreview();
    expect(await screen.findByRole('alert')).toHaveTextContent(msg('MSG06'));

    // Retrying a non-final 500 error loads the preview; hold rows to verify table loading state.
    let resolveRows: () => void = () => {};
    const rowsPending = new Promise<void>((resolve) => {
      resolveRows = resolve;
    });
    server.resetHandlers();
    server.use(
      http.get('*/api/v1/imports/previews/1/rows', async () => {
        await rowsPending;
        return Response.json(seedPreview().rows);
      }),
    );
    fireEvent.click(screen.getByRole('button', { name: 'Try again' }));
    const table = await screen.findByRole('table', { name: 'Import rows' });
    const wrapper = table.closest('.ant-table-wrapper');
    await waitFor(() => expect(wrapper?.querySelector('.ant-spin-spinning')).not.toBeNull());
    resolveRows();
    await screen.findByText('ITSUP-0871');

    // AC-009.12: 404 MSG04 and 403 MSG08 replace Summary and rows without Retry.
    server.resetHandlers();
    await act(() => router.navigate('/import/preview?previewId=99'));
    expect(await screen.findByRole('alert')).toHaveTextContent(msg('MSG04'));
    expect(screen.queryByRole('table')).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Try again' })).not.toBeInTheDocument();

    server.use(http.get('*/api/v1/imports/previews/2', () => problem(403, 'MSG08')));
    await act(() => router.navigate('/import/preview?previewId=2'));
    expect(await screen.findByRole('alert')).toHaveTextContent(msg('MSG08'));
    expect(screen.queryByRole('table')).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Try again' })).not.toBeInTheDocument();

    // Nothing is shown, so leaving needs no confirmation.
    await act(() => router.navigate('/my-profile'));
    expect(router.state.location.pathname).toBe('/my-profile');

    // AC-009.11 (edge case 33): invalid previewId opens Import Tickets.
    for (const search of [
      '',
      '?previewId=abc',
      '?previewId=0',
      '?previewId=-3',
      '?previewId=1.5',
    ]) {
      await act(() => router.navigate(`/import/preview${search}`));
      await waitFor(() => expect(router.state.location.pathname).toBe('/import'));
    }
  });

  it('keeps the pagination of the rows on one line on a phone (BUG-707)', async () => {
    await openPreview();
    // jsdom has no layout: pin the class that carries the phone rule; screenshots check the layout.
    expect(
      screen
        .getByRole('table', { name: 'Import rows' })
        .closest(`.${tableStyles.rows ?? 'missing'}`),
    ).not.toBeNull();
  });

  it('answers MSG04 for a preview or row that is gone, like the backend (BUG-107)', async () => {
    for (const path of ['/previews/99', '/previews/99/rows', '/previews/1/rows/999']) {
      const response = await fetch(`http://localhost/api/v1/imports${path}`);
      expect(response.status).toBe(404);
      expect(await response.json()).toMatchObject({ code: 'MSG04' });
    }
  });

  it('AC-009.6 AC-009.7 AC-009.8 BUG-108 BUG-115 handles Confirm rejections, deduplicates double clicks, blocks concurrent Remove/Confirm, skips the leave dialog on success and prevents stale Back', async () => {
    const confirms = countConfirms();
    const { router } = await openPreview();

    // AC-009.7: Confirm errors show toast and keep the preview.
    for (const [status, code, params] of [
      [409, 'MSG30', { count: 4 }],
      [409, 'MSG40', {}],
      [409, 'MSG33', {}],
      [500, 'MSG33', {}],
    ] as const) {
      server.use(
        http.post('*/api/v1/imports/previews/1/confirm', () => problem(status, code, { params })),
      );
      // Two rows share MSG33 and earlier toasts stay: wait for a toast that was not there before the click.
      const toasts = () =>
        Array.from(document.querySelectorAll<HTMLElement>('.ant-message')).flatMap((list) =>
          within(list).queryAllByText(msg(code, params)),
        );
      const shown = new Set(toasts());
      const sent = confirms.count;
      // A loading button drops the click; its name keeps antd's loading icon.
      const button = screen.getByRole('button', { name: /Confirm$/ });
      await waitFor(() => expect(button).not.toHaveClass('ant-btn-loading'));
      fireEvent.click(button);
      await waitFor(() => expect(toasts().some((toast) => !shown.has(toast))).toBe(true));
      expect(confirms.count).toBe(sent + 1);
      expect(router.state.location.pathname).toBe('/import/preview');
      expect(screen.getByRole('table', { name: 'Import rows' })).toBeInTheDocument();
    }

    // AC-009.8 (edge case 34) & BUG-108: double-click Confirm sends one request and disables Remove while running.
    fireEvent.click(screen.getByLabelText('Select row 1'));
    let answerConfirm: () => void = () => {};
    const confirmPending = new Promise<void>((resolve) => {
      answerConfirm = resolve;
    });
    server.use(
      http.post('*/api/v1/imports/previews/1/confirm', async () => {
        await confirmPending;
        return problem(409, 'MSG40');
      }),
    );
    const beforeDouble = confirms.count;
    const confirm = screen.getByRole('button', { name: 'Confirm' });
    fireEvent.click(confirm);
    fireEvent.click(confirm);
    await waitFor(() => expect(confirm).toHaveClass('ant-btn-loading'));
    expect(screen.getByRole('button', { name: /Remove/ })).toBeDisabled();
    expect(confirms.count).toBe(beforeDouble + 1);
    answerConfirm();
    await waitFor(() => expect(confirm).not.toHaveClass('ant-btn-loading'));
    expect(confirms.count).toBe(beforeDouble + 1);

    // BUG-108: Remove running disables Confirm.
    let answerRemove: () => void = () => {};
    const removePending = new Promise<void>((resolve) => {
      answerRemove = resolve;
    });
    server.use(
      http.post('*/api/v1/imports/previews/1/remove-rows', async () => {
        await removePending;
        return problem(500, 'MSG06');
      }),
    );
    fireEvent.click(screen.getByRole('button', { name: /Remove/ }));
    await waitFor(() => expect(screen.getByRole('button', { name: /Confirm/ })).toBeDisabled());
    answerRemove();
    await waitFor(() => expect(screen.getByRole('button', { name: /Confirm/ })).toBeEnabled());

    // AC-009.6 (edge case 36) & BUG-115: Confirm skips the leave dialog and browser Back shows MSG04.
    server.resetHandlers();
    fireEvent.click(screen.getByRole('button', { name: /Confirm/ }));
    expect(await screen.findByText(msg('MSG32', { created: 20, skipped: 5 }))).toBeInTheDocument();
    await waitFor(() => expect(router.state.location.pathname).toBe('/import'));
    expect(screen.queryByText(msg('MSG_NEW_IMPORT_3'))).not.toBeInTheDocument();

    await act(() => router.navigate(-1));
    expect(await screen.findByText(msg('MSG04'))).toBeInTheDocument();
    expect(screen.queryByText('itsup-resolved-2026-09.csv')).not.toBeInTheDocument();
  });

  it('AC-009.9 AC-009.10 BUG-123 asks about uploading the CSV again on Cancel and route change, and shows only MSG07 on Confirm 401 (BUG-609)', async () => {
    const confirms = countConfirms();
    const { router } = await openPreview();

    // AC-009.9: Cancel stays and Leave exits without importing.
    const cancel = screen.getByRole('button', { name: 'Cancel' });
    fireEvent.click(cancel);
    let dialog = await activeDialog();
    expect(dialog).toHaveTextContent(msg('MSG_NEW_IMPORT_3'));
    fireEvent.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    await waitFor(() => expect(dialog).toHaveClass('ant-zoom-leave'));
    expect(router.state.location.pathname).toBe('/import/preview');

    // AC-009.10: Navigation asks the same question.
    await act(() => router.navigate('/my-profile'));
    dialog = await activeDialog();
    expect(dialog).toHaveTextContent(msg('MSG_NEW_IMPORT_3'));
    fireEvent.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    await waitFor(() => expect(dialog).toHaveClass('ant-zoom-leave'));
    expect(router.state.location.pathname).toBe('/import/preview');

    fireEvent.click(cancel);
    dialog = await activeDialog();
    fireEvent.click(within(dialog).getByRole('button', { name: 'Leave' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/import'));
    expect(confirms.count).toBe(0);

    // Return to preview: navigation OK leaves for /my-profile.
    // The preview's leave guard goes away only once Import Tickets is on screen.
    await screen.findByRole('button', { name: 'Upload' });
    await act(() => router.navigate(PATH));
    await screen.findByText('ITSUP-0871');
    await act(() => router.navigate('/my-profile'));
    dialog = await activeDialog();
    fireEvent.click(within(dialog).getByRole('button', { name: 'Leave' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/my-profile'));

    // BUG-123: 401 on Confirm shows only the MSG07 dialog, not a toast.
    await act(() => router.navigate(PATH));
    await screen.findByText('ITSUP-0871');
    server.use(http.post('*/api/v1/imports/previews/1/confirm', () => problem(401, 'MSG07')));
    fireEvent.click(screen.getByRole('button', { name: 'Confirm' }));
    expect(await activeDialog()).toHaveTextContent(msg('MSG07'));
    expect(document.querySelector('.ant-message')).not.toBeInTheDocument();
  });

  describe('a file without Solutions', () => {
    beforeEach(() => {
      // 20 Needs Solution, 4 Error and 1 Removed row; Solution columns empty
      seedFileWithoutSolutions();
    });

    const solution = {
      symptoms: 'Outlook asks for the password',
      rootCause: 'Stale cached credentials',
      resolutionSteps: 'Recreate the Outlook profile',
      scope: 'Outlook 2019 users',
    } satisfies Omit<FillSolutionRequest, 'rowNumbers'>;

    function recordFills() {
      const saved = vi.fn();
      server.events.on('request:start', ({ request }) => {
        if (request.method === 'POST' && new URL(request.url).pathname.endsWith('/fill-solution')) {
          void request.clone().json().then(saved);
        }
      });
      return saved;
    }

    async function openFillPopup() {
      fireEvent.click(screen.getByRole('button', { name: 'Fill solution' }));
      return activeDialog('Import Ticket Preview');
    }

    async function replacementDialog(count: number) {
      return waitFor(() => {
        const dialog = screen.getByText(msg('MSG36', { count })).closest('[role="dialog"]');
        if (!(dialog instanceof HTMLElement) || dialog.classList.contains('ant-zoom-leave')) {
          throw new Error('no open replacement dialog');
        }
        return dialog;
      });
    }

    async function openSolutionPopup(rowNo: number, ticketId = 'ITSUP-0871') {
      const view = await openPreview();
      fireEvent.click(within(rowOf(rowNo)).getByRole('button', { name: /^Preview / }));
      const dialog = await activeDialog('Import Ticket Preview');
      await within(dialog).findByText(ticketId);
      return { ...view, dialog };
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

    it('AC-015.4 AC-015.6 AC-015.7 shows Needs Solution count, enables Fill solution only for valid cross-page selections and controls Confirm readiness alert', async () => {
      await fillImportPreviewSolution(1, { ...solution, rowNumbers: [7] });
      const { queryClient } = await openPreview();

      // AC-015.7: Needs Solution count and row tag.
      expect(statCard('Needs Solution')).toHaveTextContent('19');
      expect(statCard('Valid')).toHaveTextContent('1');
      expect(within(rowOf(1)).getByText('Needs Solution')).toBeInTheDocument();

      // AC-015.4: Selection rules across pages.
      const fill = screen.getByRole('button', { name: 'Fill solution' });
      expect(fill).toBeDisabled();
      expect(screen.getByLabelText('Select row 6')).toBeDisabled();
      fireEvent.click(screen.getByLabelText('Select row 1'));
      expect(fill).toBeEnabled();
      fireEvent.click(screen.getByLabelText('Select row 7'));
      expect(fill).toBeEnabled();
      fireEvent.click(screen.getByLabelText('Select row 1'));
      expect(fill).toBeEnabled();
      fireEvent.click(screen.getByLabelText('Select row 2'));
      expect(fill).toBeDisabled();
      fireEvent.click(screen.getByLabelText('Select row 7'));
      expect(fill).toBeDisabled();

      // Error row 2 stays selected on page 1 while selecting row 21 on page 2.
      fireEvent.click(screen.getByTitle('2'));
      await screen.findByLabelText('Select row 21');
      fireEvent.click(screen.getByLabelText('Select row 21'));
      expect(fill).toBeDisabled();

      // AC-015.6: Readiness alert states.
      for (const [needsSolutionCount, errorCount] of [
        [2, 0],
        [0, 3],
        [2, 3],
      ] as const) {
        server.use(
          http.get('*/api/v1/imports/previews/1', () =>
            Response.json({
              ...seedPreview(),
              importType: 'WITHOUT_SOLUTION',
              validCount: 1,
              needsSolutionCount,
              errorCount,
            }),
          ),
        );
        await act(() =>
          queryClient.invalidateQueries({ queryKey: getGetImportPreviewQueryKey(1) }),
        );
        const warning = await screen.findByText(
          msg('MSG_NEW_4', { count: needsSolutionCount + errorCount }),
        );
        expect(warning.closest('[role="alert"]')).toBeInTheDocument();
        expect(screen.getByRole('button', { name: 'Confirm' })).toBeDisabled();
      }

      for (const validCount of [1, 0]) {
        server.use(
          http.get('*/api/v1/imports/previews/1', () =>
            Response.json({
              ...seedPreview(),
              importType: 'WITHOUT_SOLUTION',
              validCount,
              needsSolutionCount: 0,
              errorCount: 0,
              message: null,
            }),
          ),
        );
        await act(() =>
          queryClient.invalidateQueries({ queryKey: getGetImportPreviewQueryKey(1) }),
        );
        await waitFor(() => expect(screen.queryByRole('alert')).not.toBeInTheDocument());
        const confirm = screen.getByRole('button', { name: 'Confirm' });
        if (validCount > 0) expect(confirm).toBeEnabled();
        else expect(confirm).toBeDisabled();
      }
    });

    it('AC-015.5 handles bulk Fill solution rejection, cancel guard, empty fill without MSG36, cross-page MSG36 cancel/OK and Preview-saved Valid row', async () => {
      const saved = recordFills();
      const { queryClient } = await openPreview();

      for (const rowNo of [1, 7]) fireEvent.click(screen.getByLabelText(`Select row ${rowNo}`));
      let dialog = await openFillPopup();
      for (const label of ['Symptoms', 'Root cause', 'Resolution steps', 'Workaround', 'Scope']) {
        expect(within(dialog).getByRole('textbox', { name: label })).toHaveValue('');
      }
      expect(within(dialog).queryByText('Ticket ID')).not.toBeInTheDocument();
      writeSolution(dialog);

      // Rejected Apply keeps input and selection; Cancel is ignored while sending and closes when idle.
      let releaseFill: () => void = () => {};
      const fillPending = new Promise<void>((resolve) => {
        releaseFill = resolve;
      });
      server.use(
        http.post('*/api/v1/imports/previews/1/fill-solution', async () => {
          await fillPending;
          return problem(400, 'MSG01', {
            fieldErrors: [{ field: 'scope', code: 'MSG01', params: { field_name: 'Scope' } }],
          });
        }),
      );
      fireEvent.click(within(dialog).getByRole('button', { name: 'Apply' }));
      await waitFor(() =>
        expect(within(dialog).getByRole('button', { name: 'Apply' })).toBeDisabled(),
      );
      fireEvent.click(within(dialog).getByRole('button', { name: 'Cancel' }));
      expect(dialog).not.toHaveClass('ant-zoom-leave');
      releaseFill();

      expect(
        await within(dialog).findByText(msg('MSG01', { field_name: 'Scope' })),
      ).toBeInTheDocument();
      expect(dialog).not.toHaveClass('ant-zoom-leave');
      expect(within(dialog).getByRole('textbox', { name: 'Symptoms' })).toHaveValue(
        solution.symptoms,
      );
      expect(screen.getByLabelText('Select row 1')).toBeChecked();
      expect(statCard('Valid')).toHaveTextContent('0');

      fireEvent.click(within(dialog).getByRole('button', { name: 'Cancel' }));
      await waitFor(() => expect(dialog).not.toBeInTheDocument());

      // Successful fill of Needs Solution rows: no MSG36, clears selection.
      server.resetHandlers();
      saved.mockClear();
      dialog = await openFillPopup();
      writeSolution(dialog);
      fireEvent.click(within(dialog).getByRole('button', { name: 'Apply' }));

      await waitFor(() => expect(statCard('Valid')).toHaveTextContent('2'));
      expect(saved).toHaveBeenCalledExactlyOnceWith({ ...solution, rowNumbers: [1, 7] });
      expect(statCard('Needs Solution')).toHaveTextContent('18');
      expect(screen.queryByText(msg('MSG36', { count: 0 }))).not.toBeInTheDocument();
      expect(dialog).not.toBeInTheDocument();
      expect(within(rowOf(1)).getByText('Valid')).toBeInTheDocument();
      expect(within(rowOf(7)).getByText('Valid')).toBeInTheDocument();
      expect(screen.queryAllByRole('checkbox', { checked: true })).toHaveLength(0);
      expect(screen.getByRole('button', { name: 'Fill solution' })).toBeDisabled();

      // Edge case 50: cross-page Valid count in MSG36, Cancel keeps, OK replaces.
      await fillImportPreviewSolution(1, {
        ...solution,
        symptoms: 'Previously saved symptoms',
        rowNumbers: [21],
      });
      await act(() =>
        Promise.all([
          queryClient.invalidateQueries({ queryKey: getGetImportPreviewQueryKey(1) }),
          queryClient.invalidateQueries({ queryKey: getGetImportPreviewRowsQueryKey(1) }),
        ]),
      );
      saved.mockClear();

      for (const rowNo of [1, 7]) fireEvent.click(screen.getByLabelText(`Select row ${rowNo}`));
      fireEvent.click(screen.getByTitle('2'));
      await screen.findByLabelText('Select row 21');
      for (const rowNo of [21, 22]) fireEvent.click(screen.getByLabelText(`Select row ${rowNo}`));
      dialog = await openFillPopup();
      expect(within(dialog).getByRole('textbox', { name: 'Symptoms' })).toHaveValue('');
      writeSolution(dialog);
      fireEvent.click(within(dialog).getByRole('button', { name: 'Apply' }));

      let replace = await replacementDialog(3);
      expect(saved).not.toHaveBeenCalled();
      fireEvent.click(within(replace).getByRole('button', { name: 'Cancel' }));
      await waitFor(() => expect(replace).toHaveClass('ant-zoom-leave'));
      expect(saved).not.toHaveBeenCalled();
      expect(dialog).not.toHaveClass('ant-zoom-leave');
      expect(within(dialog).getByRole('textbox', { name: 'Symptoms' })).toHaveValue(
        solution.symptoms,
      );
      expect(screen.getByLabelText('Select row 21')).toBeChecked();

      fireEvent.click(within(dialog).getByRole('button', { name: 'Apply' }));
      replace = await replacementDialog(3);
      const ok = within(replace).getByRole('button', { name: 'Replace' });
      fireEvent.click(ok);
      fireEvent.click(ok);

      await waitFor(() => expect(statCard('Valid')).toHaveTextContent('4'));
      expect(saved).toHaveBeenCalledExactlyOnceWith({ ...solution, rowNumbers: [1, 7, 21, 22] });
      expect(statCard('Needs Solution')).toHaveTextContent('16');
      expect(rowOf(21)).toHaveTextContent(solution.symptoms);
      expect(rowOf(22)).toHaveTextContent(solution.symptoms);
      expect(screen.getByLabelText('Select row 21')).not.toBeChecked();
      expect(screen.getByLabelText('Select row 22')).not.toBeChecked();
      fireEvent.click(screen.getByTitle('1'));
      await screen.findByLabelText('Select row 1');
      expect(screen.getByLabelText('Select row 1')).not.toBeChecked();
      expect(screen.getByLabelText('Select row 7')).not.toBeChecked();

      // A selected row saved via Preview is counted as Valid by Fill solution.
      fireEvent.click(screen.getByLabelText('Select row 8'));
      fireEvent.click(within(rowOf(8)).getByRole('button', { name: /^Preview / }));
      const rowDialog = await activeDialog('Import Ticket Preview');
      await within(rowDialog).findByText('ITSUP-0908');
      writeSolution(rowDialog);
      fireEvent.click(within(rowDialog).getByRole('button', { name: 'Apply' }));
      await waitFor(() => expect(statCard('Valid')).toHaveTextContent('5'));
      await waitFor(() => expect(rowDialog).toHaveClass('ant-zoom-leave'));

      dialog = await openFillPopup();
      expect(within(dialog).getByRole('textbox', { name: 'Symptoms' })).toHaveValue('');
      writeSolution(dialog);
      fireEvent.click(within(dialog).getByRole('button', { name: 'Apply' }));
      expect(await replacementDialog(1)).toHaveTextContent(msg('MSG36', { count: 1 }));
    });

    it('AC-015.2 AC-015.3 AC-017.8 keeps Error rows read-only, recovers row load error, shows field rejection, saves and reloads Solution (edge case 51)', async () => {
      const first = await openPreview();

      // Error row stays read-only.
      fireEvent.click(within(rowOf(2)).getByRole('button', { name: /^Preview / }));
      let dialog = await activeDialog('Import Ticket Preview');
      await within(dialog).findByText('ITSUP-0872');
      expect(within(dialog).queryByRole('button', { name: 'Apply' })).toBeNull();
      expect(within(dialog).queryByRole('textbox')).toBeNull();
      const footerClose = within(dialog).getAllByRole('button', { name: 'Close' }).pop();
      if (!footerClose) throw new Error('no Close button');
      fireEvent.click(footerClose);
      await waitFor(() => expect(dialog).toHaveClass('ant-zoom-leave'));

      // Needs Solution row load error inside SolutionFormModal recovers on Try again.
      server.use(http.get('*/api/v1/imports/previews/1/rows/:rowNo', () => problem(500, 'MSG06')));
      fireEvent.click(within(rowOf(1)).getByRole('button', { name: /^Preview / }));
      dialog = await activeDialog('Import Ticket Preview');
      expect(await within(dialog).findByRole('alert')).toHaveTextContent(msg('MSG06'));
      server.resetHandlers();
      fireEvent.click(within(dialog).getByRole('button', { name: 'Try again' }));
      await within(dialog).findByText('Outlook keeps asking for password after M365 migration');
      for (const label of ['Symptoms', 'Root cause', 'Resolution steps', 'Workaround', 'Scope']) {
        expect(within(dialog).getByRole('textbox', { name: label })).toHaveValue('');
      }
      expect(within(dialog).getByRole('button', { name: 'Apply' })).toBeEnabled();
      expect(within(dialog).getByRole('button', { name: 'Apply & publish' })).toBeEnabled();

      // AC-015.3: Field rejection keeps popup and written text.
      server.use(
        http.post('*/api/v1/imports/previews/1/fill-solution', () =>
          problem(400, 'MSG01', {
            fieldErrors: [{ field: 'scope', code: 'MSG01', params: { field_name: 'Scope' } }],
          }),
        ),
      );
      writeSolution(dialog);
      fireEvent.click(within(dialog).getByRole('button', { name: 'Apply' }));
      expect(
        await within(dialog).findByText(msg('MSG01', { field_name: 'Scope' })),
      ).toBeInTheDocument();
      expect(dialog).not.toHaveClass('ant-zoom-leave');
      expect(within(dialog).getByRole('textbox', { name: 'Symptoms' })).toHaveValue(
        solution.symptoms,
      );

      // AC-015.2: Apply saves, closes popup and refreshes Summary & rows; reload shows saved Solution.
      server.resetHandlers();
      fireEvent.click(within(dialog).getByRole('button', { name: 'Apply' }));
      await waitFor(() => expect(dialog).toHaveClass('ant-zoom-leave'));
      await waitFor(() => expect(statCard('Valid')).toHaveTextContent('1'));
      expect(statCard('Needs Solution')).toHaveTextContent('19');
      await waitFor(() => expect(within(rowOf(1)).getByText('Valid')).toBeInTheDocument());
      first.unmount();

      const reloaded = await openSolutionPopup(1);
      expect(within(reloaded.dialog).getByRole('textbox', { name: 'Symptoms' })).toHaveValue(
        solution.symptoms,
      );
      expect(within(reloaded.dialog).getByRole('button', { name: 'Apply' })).toBeInTheDocument();
    });

    it('AC-017.8 AC-017.9 AC-017.10 BUG-349 validates Apply & publish, handles fill/publish rejections, deduplicates double clicks, publishes and drops row from selection', async () => {
      const posts: string[] = [];
      server.events.on('request:start', ({ request }) => {
        if (request.method === 'POST') posts.push(new URL(request.url).pathname);
      });
      const saved = recordFills();
      await openPreview();
      fireEvent.click(screen.getByLabelText('Select row 1'));
      fireEvent.click(screen.getByLabelText('Select row 7'));
      fireEvent.click(within(rowOf(1)).getByRole('button', { name: /^Preview / }));
      const popup = await activeDialog('Import Ticket Preview');
      await within(popup).findByText('ITSUP-0871');

      // Held once: after a request the button's name keeps antd's loading icon ("loading Apply & publish").
      const applyAndPublish = within(popup).getByRole('button', { name: 'Apply & publish' });
      const apply = within(popup).getByRole('button', { name: 'Apply' });
      const clickApplyAndPublish = async () => {
        await waitFor(() => expect(applyAndPublish).not.toHaveClass('ant-btn-loading'));
        fireEvent.click(applyAndPublish);
      };

      // Empty required sections fail client validation without sending requests.
      await clickApplyAndPublish();
      expect(
        await within(popup).findByText(msg('MSG01', { field_name: 'Root cause' })),
      ).toBeInTheDocument();
      expect(
        within(popup).getByText(msg('MSG01', { field_name: 'Resolution steps' })),
      ).toBeInTheDocument();
      expect(posts).toHaveLength(0);

      // AC-017.10: Rejected Solution shows field error and publishes nothing.
      writeSolution(popup);
      let published = false;
      server.use(
        http.post('*/api/v1/imports/previews/1/fill-solution', () =>
          problem(400, 'MSG01', {
            fieldErrors: [{ field: 'scope', code: 'MSG01', params: { field_name: 'Scope' } }],
          }),
        ),
        http.post('*/api/v1/imports/previews/1/rows/1/publish', () => {
          published = true;
          return problem(500, 'MSG33');
        }),
      );
      await clickApplyAndPublish();
      expect(
        await within(popup).findByText(msg('MSG01', { field_name: 'Scope' })),
      ).toBeInTheDocument();
      expect(published).toBe(false);

      // AC-017.10: Publish rejections (409 MSG40 and 404 MSG04) keep popup and written text.
      server.resetHandlers();
      for (const [status, code] of [
        [409, 'MSG40'],
        [404, 'MSG04'],
      ] as const) {
        server.use(
          http.post('*/api/v1/imports/previews/1/rows/1/publish', () => problem(status, code)),
        );
        await clickApplyAndPublish();
        expect(await screen.findByText(msg(code))).toBeInTheDocument();
        expect(popup).not.toHaveClass('ant-zoom-leave');
        expect(within(popup).getByRole('textbox', { name: 'Symptoms' })).toHaveValue(
          solution.symptoms,
        );
      }

      // AC-017.8 & AC-017.9: Double-click Apply & publish, then Apply while it runs: one save and one publish.
      server.resetHandlers();
      let releaseSave: () => void = () => {};
      const saveHeld = new Promise<void>((resolve) => {
        releaseSave = resolve;
      });
      // Answers nothing, so the held request goes on to the mock backend once released.
      server.use(http.post('*/api/v1/imports/previews/1/fill-solution', () => saveHeld));
      posts.length = 0;
      saved.mockClear();
      await clickApplyAndPublish();
      fireEvent.click(applyAndPublish);
      await waitFor(() => expect(apply).toBeDisabled());
      fireEvent.click(apply);
      releaseSave();

      expect(await screen.findByText(msg('MSG32', { created: 1, skipped: 0 }))).toBeInTheDocument();
      expect(posts).toEqual([
        '/api/v1/imports/previews/1/fill-solution',
        '/api/v1/imports/previews/1/rows/1/publish',
      ]);
      await waitFor(() => expect(popup).toHaveClass('ant-zoom-leave'));
      await waitFor(() => expect(statCard('Valid')).toHaveTextContent('0'));
      expect(statCard('Needs Solution')).toHaveTextContent('19');

      // BUG-349: Published row 1 is dropped from selection, so Fill solution sends only row 7.
      const msg04Count = screen.queryAllByText(msg('MSG04')).length;
      const fillDialog = await openFillPopup();
      writeSolution(fillDialog);
      fireEvent.click(within(fillDialog).getByRole('button', { name: 'Apply' }));

      await waitFor(() => expect(saved).toHaveBeenCalledTimes(2));
      expect(saved).toHaveBeenLastCalledWith(expect.objectContaining({ rowNumbers: [7] }));
      await waitFor(() => expect(statCard('Valid')).toHaveTextContent('1'));
      expect(screen.queryAllByText(msg('MSG04'))).toHaveLength(msg04Count);
    });

    it('AC-017.9 opens the page before when publishing empties the last page (BUG-352)', async () => {
      // 21 rows left: page 2 holds row 21 only.
      await fillImportPreviewSolution(1, { ...solution, rowNumbers: [22, 23, 24, 25] });
      for (const rowNo of [22, 23, 24, 25]) await publishImportPreviewRow(1, rowNo);
      await openPreview();
      fireEvent.click(screen.getByRole('listitem', { name: '2' }));
      await screen.findByLabelText('Select row 21');
      fireEvent.click(within(rowOf(21)).getByRole('button', { name: /^Preview / }));
      const dialog = await activeDialog('Import Ticket Preview');
      await within(dialog).findByText('ITSUP-0921');
      writeSolution(dialog);

      fireEvent.click(within(dialog).getByRole('button', { name: 'Apply & publish' }));

      expect(await screen.findByLabelText('Select row 1')).toBeInTheDocument();
      expect(screen.getByLabelText('Select row 20')).toBeInTheDocument();
      expect(screen.queryByLabelText('Select row 21')).not.toBeInTheDocument();
    });

    it('AC-015.3 shows only the MSG07 dialog, not a toast, when Fill solution answers 401', async () => {
      server.use(
        http.post('*/api/v1/imports/previews/1/fill-solution', () => problem(401, 'MSG07')),
      );
      const { dialog } = await openSolutionPopup(1);
      writeSolution(dialog);

      fireEvent.click(within(dialog).getByRole('button', { name: 'Apply' }));

      // The Solution popup stays open behind it, so the MSG07 dialog is found by its text.
      // antd also writes the title into a hidden header of the same dialog, hence the selector.
      const message = await screen.findByText(msg('MSG07'), {
        selector: '.ant-modal-confirm-title',
      });
      expect(message.closest('[role="dialog"]')).not.toBeNull();
      expect(document.querySelector('.ant-message')).not.toBeInTheDocument();
    });
  });
});

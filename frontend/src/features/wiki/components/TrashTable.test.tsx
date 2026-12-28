import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import {
  deleteWikiDocumentPermanently,
  getWikiDocument,
  listWikiTrash,
  restoreWikiDocument,
  trashWikiDocument,
  type WikiTrashItem,
} from '@/shared/api';
import { getListWikiTrashMockHandler } from '@/shared/api/generated/wiki/wiki.msw';
import { problem } from '@/shared/api/mocks';
import { DEV_USER_FOR_ROLE, setDevUser } from '@/shared/auth';
import { formatDateTime } from '@/shared/lib';
import { msg } from '@/shared/messages';
import { paths } from '@/shared/routing';
import { renderApp } from '@/test/render';

const SPACE = '00000000-0000-4000-8000-0000000000a1';
const ID = '00000000-0000-4000-8000-000000009001';
const item: WikiTrashItem = {
  documentId: ID,
  title: 'VPN connection guide',
  folderName: 'VPN',
  owner: 'Dang Nhat Minh',
  deletedBy: 'Lê Thu Hương',
  deletedAt: '2026-11-15T08:00:00Z',
};
const trashPath = `${paths.spaceSettings(SPACE)}?tab=trash`;

describe('TrashTable in Space Settings', () => {
  it('AC-005.14 mocks conceal trashed documents and reject trash actions by viewers (BUG-283)', async () => {
    const view = renderApp(trashPath, { role: 'KNOWLEDGE_MANAGER' });
    await screen.findByText(msg('MSG04'), {}, { timeout: 5000 });
    await waitFor(() => expect(view.queryClient.isFetching()).toBe(0));
    expect(screen.queryByRole('button', { name: 'Restore' })).not.toBeInTheDocument();
    await trashWikiDocument(ID);
    setDevUser(DEV_USER_FOR_ROLE.EMPLOYEE);
    await expect(getWikiDocument(ID)).rejects.toMatchObject({ status: 404, code: 'MSG110' });
    await expect(restoreWikiDocument(ID)).rejects.toMatchObject({ status: 404, code: 'MSG110' });
    await expect(deleteWikiDocumentPermanently(ID)).rejects.toMatchObject({
      status: 404,
      code: 'MSG110',
    });
    await expect(listWikiTrash(SPACE)).rejects.toMatchObject({ status: 403, code: 'MSG08' });
  });

  it('AC-005.14 AC-005.15 AC-005.16 uses stateful mocks to hide trashed documents, read them, restore their cached views and make a permanently deleted document unavailable', async () => {
    const user = userEvent.setup();
    const view = renderApp(paths.wikiDocument(ID), { role: 'KNOWLEDGE_MANAGER' });
    await user.click(await screen.findByRole('button', { name: 'Delete' }, { timeout: 5000 }));
    await user.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Move to trash' }),
    );
    await waitFor(() => expect(view.router.state.location.pathname).toBe(paths.wikiHome));
    await waitFor(() => expect(view.queryClient.isFetching()).toBe(0));
    expect(screen.queryByRole('link', { name: item.title })).not.toBeInTheDocument();
    await act(() => view.router.navigate(trashPath));
    await user.click(await screen.findByRole('link', { name: item.title }));
    await screen.findByRole('heading', { name: item.title });
    expect(screen.queryByRole('button', { name: 'Delete' })).not.toBeInTheDocument();
    await act(() => view.router.navigate(trashPath));
    await user.click(await screen.findByRole('button', { name: 'Restore' }));
    expect(await screen.findByText(msg('MSG102'))).toBeInTheDocument();
    await waitFor(() =>
      expect(screen.queryByRole('link', { name: item.title })).not.toBeInTheDocument(),
    );
    await act(() => view.router.navigate(paths.wikiDocument(ID)));
    expect(await screen.findByRole('button', { name: 'Delete' })).toBeInTheDocument();
    await act(() => view.router.navigate(paths.wikiHome));
    expect(await screen.findByRole('link', { name: item.title })).toBeInTheDocument();
    await waitFor(() => expect(view.queryClient.isFetching()).toBe(0));
    // AC-005.16: the restored document is trashed again, deleted permanently and then unavailable.
    await act(() => view.router.navigate(paths.wikiDocument(ID)));
    await user.click(await screen.findByRole('button', { name: 'Delete' }));
    await user.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Move to trash' }),
    );
    await waitFor(() => expect(view.router.state.location.pathname).toBe(paths.wikiHome));
    await waitFor(() => expect(view.queryClient.isFetching()).toBe(0));
    await act(() => view.router.navigate(trashPath));
    await user.click(await screen.findByRole('button', { name: 'Delete permanently' }));
    await user.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Delete permanently' }),
    );
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    await act(() => view.router.navigate(paths.wikiDocument(ID)));
    expect(await screen.findByText(msg('MSG110'))).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Delete' })).not.toBeInTheDocument();
    await waitFor(() => expect(view.queryClient.isFetching()).toBe(0));
  });

  it('AC-005.14 opens the Trash tab from the URL, handles loading, a failed list and retry, lists the required columns and actions with a top-level folder, and never requests another Space trash', async () => {
    let release = () => {};
    const pending = new Promise<void>((resolve) => {
      release = resolve;
    });
    const top = {
      ...item,
      documentId: '00000000-0000-4000-8000-000000009009',
      title: 'Top guide',
      folderName: null,
    };
    const list = vi.fn();
    let isFailing = true;
    server.use(
      http.get('*/api/v1/wiki/spaces/:spaceId/trash', async () => {
        list();
        if (!isFailing) return HttpResponse.json([item, top]);
        await pending;
        return problem(500);
      }),
    );
    const user = userEvent.setup();
    const view = renderApp(paths.spaceSettings(SPACE), { role: 'KNOWLEDGE_MANAGER' });
    const tab = await screen.findByRole('tab', { name: 'Trash' }, { timeout: 5000 });
    expect(screen.getByRole('tab', { name: 'Permissions' })).toHaveAttribute(
      'aria-selected',
      'true',
    );
    expect(list).not.toHaveBeenCalled();
    await user.click(tab);
    expect(await screen.findByText('Loading ...', {}, { timeout: 5000 })).toBeInTheDocument();
    release();
    expect(await screen.findByRole('alert')).toHaveTextContent(msg('MSG06'));
    isFailing = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    const row = await screen.findByRole('row', { name: /VPN connection guide/ });
    for (const label of ['Title', 'Folder', 'Owner', 'Deleted by', 'Deleted on']) {
      expect(screen.getByRole('columnheader', { name: label })).toBeInTheDocument();
    }
    for (const value of [
      item.folderName ?? '',
      item.owner,
      item.deletedBy,
      formatDateTime(item.deletedAt),
    ]) {
      expect(within(row).getByText(value)).toBeInTheDocument();
    }
    expect(within(row).getByRole('link', { name: item.title })).toHaveAttribute(
      'href',
      paths.wikiDocument(ID),
    );
    expect(within(row).getByRole('button', { name: 'Restore' })).toBeInTheDocument();
    expect(within(row).getByRole('button', { name: 'Delete permanently' })).toBeInTheDocument();
    expect(
      within(screen.getByRole('row', { name: /Top guide/ })).getByText('—'),
    ).toBeInTheDocument();
    expect(view.router.state.location.search).toBe('?tab=trash');
    await waitFor(() => expect(view.queryClient.isFetching()).toBe(0));
    const requests = list.mock.calls.length;
    await act(() =>
      view.router.navigate(
        `${paths.spaceSettings('00000000-0000-4000-8000-0000000000a2')}?tab=trash`,
      ),
    );
    expect(await screen.findByText(msg('MSG08'), {}, { timeout: 5000 })).toBeInTheDocument();
    await waitFor(() => expect(view.queryClient.isFetching()).toBe(0));
    expect(list).toHaveBeenCalledTimes(requests);
    expect(screen.queryByRole('button', { name: 'Restore' })).not.toBeInTheDocument();
  });

  function setupTrash(keep: string[]) {
    const make = (name: string, documentId: string): WikiTrashItem => ({
      ...item,
      documentId,
      title: `Guide ${name}`,
    });
    const [a, b, c, d, e] = ['A', 'B', 'C', 'D', 'E'].map((name, index) =>
      make(name, `00000000-0000-4000-8000-00000000900${index + 1}`),
    );
    if (!a || !b || !c || !d || !e) throw new Error('Missing trash fixtures');
    let rows = [a, b, c, d, e].filter((row) => keep.includes(row.title.slice(-1)));
    const list = vi.fn(() => rows);
    const restore = vi.fn<(id: string) => void>();
    const remove = vi.fn<(id: string) => void>();
    let releaseRestore = () => {};
    const restoring = new Promise<void>((resolve) => {
      releaseRestore = resolve;
    });
    let releaseRemove = () => {};
    const removing = new Promise<void>((resolve) => {
      releaseRemove = resolve;
    });
    const drop = (id: string | readonly string[] | undefined) => {
      rows = rows.filter((row) => row.documentId !== id);
    };
    let conflicted = false;
    let failedDelete = false;
    server.use(
      getListWikiTrashMockHandler(list),
      http.post('*/api/v1/wiki/documents/:documentId/restore', async ({ params }) => {
        restore(String(params.documentId));
        const title = rows.find((row) => row.documentId === params.documentId)?.title ?? '';
        if (params.documentId === a.documentId) await restoring;
        if (params.documentId === d.documentId && !conflicted) {
          conflicted = true;
          return problem(409, 'MSG84');
        }
        drop(params.documentId);
        return HttpResponse.json({
          title: params.documentId === b.documentId ? `${title} (restored)` : title,
          renamed: params.documentId === b.documentId,
        });
      }),
      http.delete('*/api/v1/wiki/documents/:documentId/permanent', async ({ params }) => {
        remove(String(params.documentId));
        if (params.documentId === c.documentId) await removing;
        if (params.documentId === e.documentId && !failedDelete) {
          failedDelete = true;
          return problem(500);
        }
        drop(params.documentId);
        return new HttpResponse(null, { status: 204 });
      }),
    );
    return { a, b, c, d, e, list, restore, remove, releaseRestore, releaseRemove };
  }

  const rowOf = (guide: WikiTrashItem) =>
    screen.findByRole('row', { name: new RegExp(guide.title) }, { timeout: 5000 });

  it('keeps every Trash column inside a 1366 px screen (BUG-718)', async () => {
    setupTrash(['A']);
    renderApp(trashPath, { role: 'KNOWLEDGE_MANAGER' });
    const table = (await rowOf({ ...item, title: 'Guide A' })).closest('table');
    const widths = Array.from(table?.querySelectorAll('col') ?? [], (col) =>
      parseInt(col.style.width),
    );
    // 1366 minus the side menu (224), the content padding and a scrollbar.
    expect(widths.reduce((sum, width) => sum + width, 0)).toBeLessThanOrEqual(1060);
    expect(parseInt(table?.style.width ?? '')).toBeLessThanOrEqual(1060);
  });

  it('AC-005.15 restores once with MSG84 shown as information only when renamed, hides it once Delete permanently is chosen, and retries after a conflict (BUG-282, BUG-306, BUG-721)', async () => {
    const { a, b, c, d, list, restore, remove, releaseRestore } = setupTrash(['A', 'B', 'C', 'D']);
    const user = userEvent.setup();
    renderApp(trashPath, { role: 'KNOWLEDGE_MANAGER' });
    // A: a plain restore runs once, locks every action meanwhile, then refreshes with MSG102 and no MSG84.
    const rowA = await rowOf(a);
    await user.dblClick(within(rowA).getByRole('button', { name: 'Restore' }));
    await waitFor(() => expect(restore).toHaveBeenCalledExactlyOnceWith(a.documentId));
    for (const action of screen.getAllByRole('button', { name: /Restore|Delete permanently/ }))
      expect(action).toBeDisabled();
    releaseRestore();
    await waitFor(() => expect(screen.getAllByText(msg('MSG102'))).toHaveLength(1));
    await waitFor(() =>
      expect(screen.queryByRole('row', { name: /Guide A/ })).not.toBeInTheDocument(),
    );
    expect(screen.queryByText(msg('MSG84'))).not.toBeInTheDocument();
    expect(list.mock.calls.length).toBeGreaterThan(1);
    // B: a renamed restore shows MSG84 as information with the info icon.
    await user.click(within(await rowOf(b)).getByRole('button', { name: 'Restore' }));
    await waitFor(() => expect(screen.getAllByText(msg('MSG102'))).toHaveLength(2));
    const information = screen
      .getAllByRole('alert')
      .find((alert) => alert.textContent?.includes(msg('MSG84')));
    if (!information) throw new Error('Missing restore rename information');
    expect(within(information).getByRole('img', { name: 'info-circle' })).toBeInTheDocument();
    // C: choosing Delete permanently hides that notice (BUG-306); Cancel sends no request.
    await user.click(within(await rowOf(c)).getByRole('button', { name: 'Delete permanently' }));
    const confirm = await screen.findByRole('dialog');
    expect(screen.queryByText(msg('MSG84'))).not.toBeInTheDocument();
    expect(confirm).toHaveTextContent(msg('MSG103', { title: c.title }));
    expect(remove).not.toHaveBeenCalled();
    await user.click(within(confirm).getByRole('button', { name: 'Cancel' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(remove).not.toHaveBeenCalled();
    // D: a restore conflict keeps the row without a success notice and can be retried.
    const rowD = await rowOf(d);
    await user.click(within(rowD).getByRole('button', { name: 'Restore' }));
    expect((await screen.findAllByText(msg('MSG84'))).length).toBeGreaterThan(0);
    expect(rowD).toBeInTheDocument();
    expect(screen.getAllByText(msg('MSG102'))).toHaveLength(2);
    // jsdom never ends the spinner's leave animation, so the name may still start with "loading" (BUG-721).
    const retryD = await within(rowD).findByRole('button', { name: /Restore$/ });
    await waitFor(() => expect(retryD).toBeEnabled());
    await user.click(retryD);
    await waitFor(() => expect(screen.getAllByText(msg('MSG102'))).toHaveLength(3));
    await waitFor(() =>
      expect(screen.queryByRole('row', { name: /Guide D/ })).not.toBeInTheDocument(),
    );
  });

  it('AC-005.16 asks MSG103, deletes permanently once and refreshes with MSG05, and keeps the confirmation and the row after a failure until a retry succeeds (BUG-281, BUG-721)', async () => {
    const { c, e, remove, releaseRemove } = setupTrash(['C', 'E']);
    const user = userEvent.setup();
    const view = renderApp(trashPath, { role: 'KNOWLEDGE_MANAGER' });
    // C: OK sends one request however often it is clicked, and the refreshed list drops the row.
    await user.click(within(await rowOf(c)).getByRole('button', { name: 'Delete permanently' }));
    let confirm = await screen.findByRole('dialog');
    expect(confirm).toHaveTextContent(msg('MSG103', { title: c.title }));
    await user.dblClick(within(confirm).getByRole('button', { name: 'Delete permanently' }));
    await waitFor(() => expect(remove).toHaveBeenCalledExactlyOnceWith(c.documentId));
    expect(screen.queryByText(msg('MSG05'))).not.toBeInTheDocument();
    releaseRemove();
    await waitFor(() => expect(screen.getAllByText(msg('MSG05'))).toHaveLength(1));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(screen.queryByRole('row', { name: /Guide C/ })).not.toBeInTheDocument();
    // E: a failed permanent delete keeps the confirmation and the row, and can be retried.
    await user.click(within(await rowOf(e)).getByRole('button', { name: 'Delete permanently' }));
    confirm = await screen.findByRole('dialog');
    await user.click(within(confirm).getByRole('button', { name: 'Delete permanently' }));
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    expect(screen.getByRole('row', { name: /Guide E/ })).toBeInTheDocument();
    expect(screen.getAllByText(msg('MSG05'))).toHaveLength(1);
    const retryE = await within(screen.getByRole('dialog')).findByRole('button', {
      name: /Delete permanently$/,
    });
    await waitFor(() => expect(retryE).toBeEnabled());
    await user.click(retryE);
    await waitFor(() => expect(screen.getAllByText(msg('MSG05'))).toHaveLength(2));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(screen.getByText(msg('MSG04'))).toBeInTheDocument();
    await waitFor(() => expect(view.queryClient.isFetching()).toBe(0));
  });
});

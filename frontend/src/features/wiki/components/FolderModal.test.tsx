import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http } from 'msw';
import { server } from '@/mocks/server';
import type { WikiFolder } from '@/shared/api';
import {
  getCreateWikiFolderMockHandler,
  getListCompanyWideDocumentsMockHandler,
  getListWikiDocumentsMockHandler,
  getListWikiFoldersMockHandler,
  getListWikiSpacesMockHandler,
} from '@/shared/api/generated/wiki/wiki.msw';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { paths } from '@/shared/routing';
import { renderApp } from '@/test/render';

const SPACE = '00000000-0000-4000-8000-0000000000a1';
const ROOT = '00000000-0000-4000-8000-0000000000f1';
const CHILD = '00000000-0000-4000-8000-0000000000f2';
const LEAF = '00000000-0000-4000-8000-0000000000f3';
const OTHER = '00000000-0000-4000-8000-0000000000f4';
let folders: WikiFolder[];

beforeEach(() => {
  folders = [
    { folderId: ROOT, parentId: null, name: 'Guides', level: 1 },
    { folderId: CHILD, parentId: ROOT, name: 'Network', level: 2 },
    { folderId: LEAF, parentId: CHILD, name: 'VPN', level: 3 },
    { folderId: OTHER, parentId: null, name: 'Procedures', level: 1 },
  ];
  server.use(
    getListWikiSpacesMockHandler([
      { spaceId: SPACE, name: 'IT Space', departmentName: 'IT', accessLevel: 'KNOWLEDGE_MANAGER' },
    ]),
    getListCompanyWideDocumentsMockHandler([]),
    getListWikiDocumentsMockHandler([]),
    getListWikiFoldersMockHandler(() => folders),
  );
});

/** Folder actions live in the per-folder "⋯" menu (AC-002.21). */
async function clickFolderAction(
  user: ReturnType<typeof userEvent.setup>,
  name: string,
  action: string,
) {
  // A save refetches the tree, which can re-render the "⋯" menu between the two clicks; retry until a popup opens.
  await waitFor(
    async () => {
      if (!screen.queryByRole('dialog')) {
        await user.click(screen.getByRole('button', { name: `Actions for ${name}` }));
        const items = await screen.findAllByRole('menuitem', { name: action });
        const item = items.at(-1);
        if (item) await user.click(item);
      }
      expect(screen.getByRole('dialog')).toBeInTheDocument();
    },
    { timeout: 5000 },
  );
}

async function openFolder(action = 'New folder', name = 'Guides', folderId?: string) {
  const user = userEvent.setup();
  const query = folderId ? `&folder=${folderId}` : '';
  const view = renderApp(`${paths.wikiHome}?space=${SPACE}${query}`, { role: 'KNOWLEDGE_MANAGER' });
  const tree = await screen.findByRole('tree', { name: 'Folders' }, { timeout: 5000 });
  if (action === 'New folder') {
    await user.click(screen.getByRole('button', { name: action }));
  } else {
    expect(within(tree).getByText(name)).toBeInTheDocument();
    await clickFolderAction(user, name, action);
  }
  const dialog = await screen.findByRole('dialog', { name: 'Folder' });
  return { ...view, user, dialog, name: within(dialog).getByRole('textbox', { name: 'Name' }) };
}

async function parentChoices(user: ReturnType<typeof userEvent.setup>, dialog: HTMLElement) {
  await user.click(within(dialog).getByRole('combobox', { name: 'Parent folder' }));
  const tree = screen
    .getAllByRole('tree')
    .find((item) => item.getAttribute('aria-label') !== 'Folders');
  if (!tree) throw new Error('Parent tree missing');
  return within(tree);
}

async function mountFolders() {
  const user = userEvent.setup();
  const view = renderApp(`${paths.wikiHome}?space=${SPACE}`, { role: 'KNOWLEDGE_MANAGER' });
  await screen.findByRole('tree', { name: 'Folders' }, { timeout: 5000 });
  return { ...view, user };
}

async function openAction(
  user: ReturnType<typeof userEvent.setup>,
  queryClient: { isFetching: () => number },
  label: string,
  action: string,
) {
  // The "⋯" menu takes two clicks: let the refreshed tree settle so the menu is not unmounted in between.
  await waitFor(() => expect(queryClient.isFetching()).toBe(0));
  const tree = screen.getByRole('tree', { name: 'Folders' });
  await within(tree).findByText(label);
  await clickFolderAction(user, label, action);
  // In tests antd gives every popup the id "test-id", so the open "⋯" menu can take the dialog's name; find it by role.
  return screen.findByRole('dialog');
}

const closed = () => waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
const notices = (count: number) =>
  waitFor(() => expect(screen.getAllByText(msg('MSG05'))).toHaveLength(count));

describe('FolderModal', () => {
  it('AC-003.13 AC-003.14 opens New folder with Name and a parent tree that omits level 3, and rejects an empty, blank or overlong Name with MSG01 / MSG02 and no request', async () => {
    const submitted = vi.fn();
    server.use(
      getCreateWikiFolderMockHandler(() => {
        submitted();
        return folders[0] ?? { folderId: ROOT, name: 'Guides', parentId: null, level: 1 };
      }),
    );
    const { user, dialog, name } = await openFolder();
    expect(name).toHaveValue('');
    const save = within(dialog).getByRole('button', { name: 'Save' });
    for (const [value, code] of [
      ['', 'MSG01'],
      ['   ', 'MSG01'],
      ['x'.repeat(101), 'MSG02'],
    ] as const) {
      await user.clear(name);
      if (value) {
        await user.click(name);
        await user.paste(value);
      }
      await user.click(save);
      expect(
        await within(dialog).findByText(msg(code, { field_name: 'Name', max_length: 100 })),
      ).toBeInTheDocument();
      expect(name).toHaveAttribute('aria-invalid', 'true');
      expect(name).toHaveValue(value);
    }
    expect(submitted).not.toHaveBeenCalled();
    const choices = await parentChoices(user, dialog);
    expect(choices.getByText('Top level')).toBeInTheDocument();
    expect(choices.getByText('Guides')).toBeInTheDocument();
    expect(choices.getByText('Network')).toBeInTheDocument();
    expect(choices.queryByText('VPN')).not.toBeInTheDocument();
  });

  it('AC-003.13 starts a new folder in the open folder and sends it as the parent, and in Top level when no folder or a level 3 folder is open (BUG-602)', async () => {
    let body: unknown;
    server.use(
      getCreateWikiFolderMockHandler(async ({ request }) => {
        body = await request.json();
        return { folderId: OTHER, parentId: CHILD, name: 'Routers', level: 3 };
      }),
    );
    const { user, dialog, name, unmount } = await openFolder('New folder', undefined, CHILD);
    expect(
      within(dialog).getByRole('combobox', { name: 'Parent folder' }).closest('.ant-select'),
    ).toHaveTextContent('Network');
    await user.click(name);
    await user.paste('Routers');
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    await closed();
    expect(body).toEqual({ name: 'Routers', parentId: CHILD });
    unmount();

    for (const folderId of [LEAF, undefined]) {
      const view = await openFolder('New folder', undefined, folderId);
      expect(
        within(view.dialog).getByRole('combobox', { name: 'Parent folder' }).closest('.ant-select'),
      ).toHaveTextContent('Top level');
      view.unmount();
    }
  });

  it('AC-003.13 Rename and Move prefill the folder and exclude its entire sub-tree', async () => {
    const { user } = await mountFolders();
    for (const action of ['Rename', 'Move']) {
      await clickFolderAction(user, 'Guides', action);
      // In tests antd gives every popup the id "test-id", so the dialog is found by role alone.
      const edit = await screen.findByRole('dialog');
      expect(within(edit).getByRole('textbox', { name: 'Name' })).toHaveValue('Guides');
      const editChoices = await parentChoices(user, edit);
      expect(editChoices.getByText('Procedures')).toBeInTheDocument();
      for (const excluded of ['Guides', 'Network', 'VPN']) {
        expect(editChoices.queryByText(excluded)).not.toBeInTheDocument();
      }
      await user.click(within(edit).getByRole('button', { name: 'Cancel' }));
      await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    }
  });

  it('AC-003.15 shows MSG85, MSG86 and a failure message in the popup or as a message and preserves input for retry, and clears MSG86 when the parent changes (BUG-268, BUG-593)', async () => {
    const submitted = vi.fn();
    const { user, dialog, name } = await openFolder();
    const save = () => within(dialog).getByRole('button', { name: 'Save' });
    const retype = async (value: string) => {
      await user.click(name);
      await user.clear(name);
      await user.paste(value);
    };
    const attempt = async () => {
      await waitFor(() => expect(save()).toBeEnabled());
      await user.click(save());
    };
    for (const [code, status, field] of [
      ['MSG85', 409, 'name'],
      ['MSG86', 400, 'parentId'],
      // Without a field error, any other code becomes a message and MSG85 still lands under Name.
      ['MSG06', 500, undefined],
      ['MSG85', 409, undefined],
    ] as const) {
      server.use(
        http.post('*/api/v1/wiki/spaces/:spaceId/folders', () =>
          problem(status, code, { fieldErrors: field ? [{ field, code }] : undefined }),
        ),
      );
      await retype('New guide');
      await attempt();
      if (code === 'MSG06')
        expect((await screen.findAllByText(msg(code))).length).toBeGreaterThan(0);
      // antd may draw the error again right after it appears, so look it up on every try (BUG-593).
      else await waitFor(() => expect(within(dialog).getByText(msg(code))).toBeInTheDocument());
      expect(name).toHaveValue('New guide');
      expect(screen.getByRole('dialog')).toBe(dialog);
    }
    // BUG-268: changing the parent clears MSG86 and keeps the Name.
    server.use(
      http.post('*/api/v1/wiki/spaces/:spaceId/folders', () => {
        submitted();
        return problem(400, 'MSG86');
      }),
    );
    await retype('Keep this name');
    await attempt();
    expect(await within(dialog).findByText(msg('MSG86'))).toBeInTheDocument();
    const choices = await parentChoices(user, dialog);
    await user.click(choices.getByText('Procedures'));
    await waitFor(() => expect(within(dialog).queryByText(msg('MSG86'))).not.toBeInTheDocument());
    expect(name).toHaveValue('Keep this name');
    expect(screen.getByRole('dialog')).toBe(dialog);
    expect(submitted).toHaveBeenCalledTimes(1);
    // The preserved input is sent again once the server accepts it.
    server.use(
      getCreateWikiFolderMockHandler({
        folderId: OTHER,
        parentId: null,
        name: 'Another',
        level: 1,
      }),
    );
    await retype('Another guide');
    await attempt();
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
  });

  it('AC-003.15 shows only the MSG07 dialog when folder creation answers 401 (BUG-124)', async () => {
    server.use(http.post('*/api/v1/wiki/spaces/:spaceId/folders', () => problem(401)));
    const { user, dialog: form, queryClient } = await openFolder();
    await user.click(within(form).getByRole('textbox', { name: 'Name' }));
    await user.paste('Support');
    await user.click(within(form).getByRole('button', { name: 'Save' }));
    await screen.findAllByText(msg('MSG07'));
    try {
      await waitFor(() => expect(queryClient.isMutating()).toBe(0));
      expect(
        screen.getAllByRole('dialog').filter((el) => el.textContent?.includes(msg('MSG07'))),
      ).toHaveLength(1);
      expect(
        screen.getAllByText(msg('MSG07')).filter((el) => !el.closest('[role="dialog"]')),
      ).toHaveLength(0);
    } finally {
      const expired = screen
        .queryAllByRole('dialog')
        .find((el) => el.textContent?.includes(msg('MSG07')));
      if (expired) await user.click(within(expired).getByRole('button', { name: 'OK' }));
    }
  });

  it('AC-003.15 persists a create and a rename through the feature mocks, sending the folder id, name and parent once and refreshing the tree (BUG-263, BUG-264)', async () => {
    server.resetHandlers();
    let release = () => {};
    const pending = new Promise<void>((resolve) => {
      release = resolve;
    });
    const long = 'x'.repeat(100);
    const created: unknown[] = [];
    const updated: [string, unknown][] = [];
    server.use(
      // Recorders: they answer nothing, so the stateful feature mocks do the work.
      http.post('*/api/v1/wiki/spaces/:spaceId/folders', async ({ request, params }) => {
        created.push([params.spaceId, await request.clone().json()]);
        await pending;
        return undefined;
      }),
      http.put('*/api/v1/wiki/folders/:folderId', async ({ request, params }) => {
        updated.push([String(params.folderId), await request.clone().json()]);
        return undefined;
      }),
    );
    const { user, dialog, name, queryClient } = await openFolder();
    // Create: a 100-character name under the chosen parent is sent once while Save is locked.
    await user.click(name);
    await user.paste(long);
    const choices = await parentChoices(user, dialog);
    await user.click(choices.getByText('Network'));
    const save = within(dialog).getByRole('button', { name: 'Save' });
    try {
      // The second click lands before the first submit has re-rendered; the submit guard drops it.
      await user.dblClick(save);
      await waitFor(() => expect(save).toBeDisabled());
      await user.click(save);
      await user.keyboard('{Enter}');
      expect(created).toHaveLength(1);
    } finally {
      await act(async () => {
        release();
        await pending;
      });
    }
    await notices(1);
    await closed();
    expect(created).toEqual([[SPACE, { name: long, parentId: CHILD }]]);
    expect(
      await within(screen.getByRole('tree', { name: 'Folders' })).findByText(long),
    ).toBeInTheDocument();
    // Rename keeps the parent.
    const rename = await openAction(user, queryClient, 'Network', 'Rename');
    const renamedName = within(rename).getByRole('textbox', { name: 'Name' });
    await user.clear(renamedName);
    await user.paste('Connections');
    await user.click(within(rename).getByRole('button', { name: 'Save' }));
    await notices(2);
    await closed();
    expect(updated).toEqual([[CHILD, { name: 'Connections', parentId: ROOT }]]);
  });

  it('AC-003.15 persists a move through the feature mocks and reopens it with the new parent, and changing the parent clears MSG86 and keeps the Name (BUG-263, BUG-264, BUG-268)', async () => {
    server.resetHandlers();
    const updated: [string, unknown][] = [];
    server.use(
      http.put('*/api/v1/wiki/folders/:folderId', async ({ request, params }) => {
        updated.push([String(params.folderId), await request.clone().json()]);
        return undefined;
      }),
    );
    const { user, queryClient } = await mountFolders();
    const move = await openAction(user, queryClient, 'Network', 'Move');
    expect(within(move).getByText('Guides')).toBeInTheDocument();
    const moveChoices = await parentChoices(user, move);
    await user.click(moveChoices.getByText('Top level'));
    await user.click(within(move).getByRole('button', { name: 'Save' }));
    await notices(1);
    await closed();
    expect(updated).toEqual([[CHILD, { name: 'Network', parentId: null }]]);
    const moved = await openAction(user, queryClient, 'Network', 'Move');
    expect(within(moved).getByRole('textbox', { name: 'Name' })).toHaveValue('Network');
    expect(within(moved).getByText('Top level')).toBeInTheDocument();
    // BUG-268: changing the parent clears MSG86 and keeps the Name.
    server.use(http.put('*/api/v1/wiki/folders/:folderId', () => problem(400, 'MSG86')));
    const movedName = within(moved).getByRole('textbox', { name: 'Name' });
    await user.clear(movedName);
    await user.paste('Keep this name');
    await user.click(within(moved).getByRole('button', { name: 'Save' }));
    expect(await within(moved).findByText(msg('MSG86'))).toBeInTheDocument();
    const again = await parentChoices(user, moved);
    await user.click(again.getByText('Guides'));
    await waitFor(() => expect(within(moved).queryByText(msg('MSG86'))).not.toBeInTheDocument());
    expect(movedName).toHaveValue('Keep this name');
  });

  it('AC-003.16 deletes a created folder through the feature mocks: Cancel sends nothing, Delete is sent once and the refreshed tree drops the folder (BUG-267, BUG-316)', async () => {
    server.resetHandlers();
    let release = () => {};
    const pending = new Promise<void>((resolve) => {
      release = resolve;
    });
    const deleted = vi.fn();
    server.use(
      http.delete('*/api/v1/wiki/folders/:folderId', async ({ params }) => {
        deleted(params.folderId);
        await pending;
        return undefined;
      }),
    );
    const { user, dialog, name, queryClient } = await openFolder();
    await user.click(name);
    await user.paste('Operations');
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    await notices(1);
    await closed();
    const cancelled = await openAction(user, queryClient, 'Operations', 'Delete');
    expect(within(cancelled).getByText('Operations')).toBeInTheDocument();
    await user.click(within(cancelled).getByRole('button', { name: 'Cancel' }));
    await closed();
    expect(deleted).not.toHaveBeenCalled();
    const deletion = await openAction(user, queryClient, 'Operations', 'Delete');
    try {
      await user.dblClick(within(deletion).getByRole('button', { name: 'Delete' }));
      await waitFor(() => expect(deleted).toHaveBeenCalledTimes(1));
      expect(within(deletion).getByRole('button', { name: /Delete/ })).toBeDisabled();
    } finally {
      await act(async () => {
        release();
        await pending;
      });
    }
    await closed();
    await waitFor(() =>
      expect(screen.getByRole('tree', { name: 'Folders' })).not.toHaveTextContent('Operations'),
    );
    expect(deleted).toHaveBeenCalledTimes(1);
    await notices(2);
  });
});

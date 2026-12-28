import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import type { WikiDocumentDetail, WikiDocumentSummary, WikiSpace } from '@/shared/api';
import {
  getCreateWikiFolderMockHandler,
  getGetWikiDocumentMockHandler,
  getGetWikiSpaceSettingsMockHandler,
  getListCompanyWideDocumentsMockHandler,
  getListWikiDocumentsMockHandler,
  getListWikiFoldersMockHandler,
  getListWikiSpacesMockHandler,
  getSearchWikiDocumentsMockHandler,
} from '@/shared/api/generated/wiki/wiki.msw';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { paths } from '@/shared/routing';
import { renderApp } from '@/test/render';
import homeCss from './WikiHomePage.module.css?raw';

const IT = '00000000-0000-4000-8000-0000000000a1';
const HR = '00000000-0000-4000-8000-0000000000a2';
const FOLDER = '00000000-0000-4000-8000-0000000000f1';
const CHILD = '00000000-0000-4000-8000-0000000000f2';
const spaces: WikiSpace[] = [
  { spaceId: HR, name: 'HR Space', departmentName: 'HR', accessLevel: 'VIEW' },
  { spaceId: IT, name: 'IT Space', departmentName: 'IT', accessLevel: 'KNOWLEDGE_MANAGER' },
];
const document: WikiDocumentSummary = {
  documentId: '00000000-0000-4000-8000-000000009001',
  title: 'VPN guide',
  spaceId: IT,
  spaceName: 'IT Space',
  folderId: FOLDER,
  folderName: 'Guides',
  visibility: 'DEPARTMENT',
  documentType: 'GUIDE',
  owner: 'Dang Nhat Minh',
  updatedAt: '2026-11-13T08:00:00Z',
  indexStatus: 'INDEXED',
  source: 'UPLOAD',
  sourceUrl: null,
};
const handbook: WikiDocumentSummary = {
  ...document,
  documentId: '00000000-0000-4000-8000-000000009002',
  title: 'Employee handbook',
  spaceId: HR,
  spaceName: 'HR Space',
  folderId: null,
  folderName: null,
  visibility: 'COMPANY_WIDE',
  documentType: 'POLICY',
  owner: 'Tran Hai Anh',
};
const detail = (summary: WikiDocumentSummary): WikiDocumentDetail => ({
  ...summary,
  content: `${summary.title} ${'y'.repeat(600)}`,
  fileName: 'guide.pdf',
  fileSize: 24680,
  canDelete: false,
  inTrash: false,
});

const renderDocx = vi.hoisted(() => vi.fn());
vi.mock('docx-preview', () => ({ renderAsync: renderDocx }));

beforeEach(() => {
  URL.createObjectURL = vi.fn(() => 'blob:file');
  URL.revokeObjectURL = vi.fn();
  renderDocx.mockResolvedValue(undefined);
  server.use(
    // The preview pane loads the original file (AC-002.24); msw cannot stream a jsdom Blob.
    http.get(
      '*/api/v1/wiki/documents/:documentId/file',
      () => new HttpResponse(new TextEncoder().encode('%PDF-1.1')),
    ),
    getListWikiSpacesMockHandler(spaces),
    getListCompanyWideDocumentsMockHandler([{ ...document, visibility: 'COMPANY_WIDE' }, handbook]),
    getListWikiFoldersMockHandler([
      { folderId: FOLDER, parentId: null, name: 'Guides', level: 1 },
      { folderId: CHILD, parentId: FOLDER, name: 'Network', level: 2 },
    ]),
    getListWikiDocumentsMockHandler(({ request }) =>
      new URL(request.url).searchParams.get('folderId') === FOLDER ? [document, handbook] : [],
    ),
    getSearchWikiDocumentsMockHandler([document]),
    getGetWikiDocumentMockHandler(({ params }) =>
      detail(params.documentId === handbook.documentId ? handbook : document),
    ),
  );
});

async function openHome(query = `?space=${IT}&folder=${FOLDER}`) {
  const view = renderApp(`${paths.wikiHome}${query}`, { role: 'KNOWLEDGE_MANAGER' });
  const box = await screen.findByRole('searchbox', { name: 'Search' }, { timeout: 5000 });
  await waitFor(() => {
    expect(screen.queryAllByText('Loading ...')).toHaveLength(0);
    expect(view.queryClient.isFetching()).toBe(0);
  });
  const search = () => new URLSearchParams(view.router.state.location.search);
  return { ...view, box, search, user: userEvent.setup() };
}

const rowLink = (title: string) => screen.getByRole('link', { name: new RegExp(`^${title}`) });
const preview = () => screen.getByRole('complementary', { name: 'Preview' });

async function folderAction(
  user: ReturnType<typeof userEvent.setup>,
  folder: string,
  action: 'Rename' | 'Move' | 'Delete',
) {
  await user.click(screen.getByRole('button', { name: `Actions for ${folder}` }));
  // A menu opened earlier can stay in the DOM; the newest item is the one just opened.
  const items = await screen.findAllByRole('menuitem', { name: action });
  const item = items.at(-1);
  if (!item) throw new Error(`Menu item ${action} missing`);
  await user.click(item);
}

describe('WikiHomePage', () => {
  it('AC-002.14 shows the navigator, the list pane with document rows and the preview pane, and refreshes the index status until indexing ends (BUG-254, BUG-255)', async () => {
    let calls = 0;
    const failed = {
      ...handbook,
      indexStatus: 'FAILED',
      indexError: 'The AI embedding service is unavailable.',
    } as const;
    server.use(
      getListWikiDocumentsMockHandler(() =>
        calls++ === 0 ? [{ ...document, indexStatus: 'PENDING' }, failed] : [document, failed],
      ),
    );
    const { box } = await openHome();
    // The first answer is still indexing; the list refreshes until it ends.
    expect(screen.getByText('Indexing')).toBeInTheDocument();
    expect(rowLink('Employee handbook')).toHaveTextContent('Index failed');
    expect(rowLink('Employee handbook')).toHaveTextContent(
      'The AI embedding service is unavailable.',
    );
    const navigator = screen.getByRole('navigation', { name: 'Wiki' });
    expect(within(navigator).getByRole('link', { name: 'Company-wide' })).toBeInTheDocument();
    const spaceList = within(navigator).getByRole('region', { name: 'Spaces' });
    expect(within(spaceList).getByRole('link', { name: 'HR Space' })).toHaveAccessibleDescription(
      'View',
    );
    expect(within(spaceList).getByRole('link', { name: 'IT Space' })).toHaveAccessibleDescription(
      'Knowledge Manager',
    );
    expect(within(spaceList).getByRole('tree', { name: 'Folders' })).toHaveTextContent('Network');
    expect(navigator.compareDocumentPosition(box) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(screen.getByRole('heading', { name: 'IT Space / Guides' })).toBeInTheDocument();
    const row = rowLink('VPN guide');
    expect(box.compareDocumentPosition(row) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(row).toHaveTextContent('Guides');
    expect(within(row).getByText('Guide')).toBeInTheDocument();
    expect(within(rowLink('Employee handbook')).getByText('Policy')).toBeInTheDocument();
    expect(row).toHaveTextContent('Dang Nhat Minh');
    expect(row).toHaveTextContent('Department');
    expect(row).toHaveTextContent('13/11/2026 15:00');
    // A row from another Space names that Space instead of a folder.
    expect(rowLink('Employee handbook')).toHaveTextContent('HR Space');
    expect(screen.getByText('2 documents')).toBeInTheDocument();
    expect(
      await within(preview()).findByRole('heading', { name: 'VPN guide' }),
    ).toBeInTheDocument();
    await waitFor(() => expect(rowLink('VPN guide')).toHaveTextContent('Indexed'), {
      timeout: 6000,
    });
  });

  it('AC-002.14 shows an inline error and retries failed Space, Company-wide, folder, document and search data', async () => {
    const failing = (url: string) => http.get(url, () => problem(500));
    server.use(failing('*/api/v1/wiki/spaces'), failing('*/api/v1/wiki/company-wide'));
    const { user, router, queryClient } = await openHome('');
    const retryAll = async (count: number, ...success: Parameters<typeof server.use>) => {
      expect(await screen.findAllByRole('alert')).toHaveLength(count);
      for (const alert of screen.getAllByRole('alert'))
        expect(alert).toHaveTextContent(msg('MSG06'));
      server.use(...success);
      for (const retry of screen.getAllByRole('button', { name: 'Try again' }))
        await user.click(retry);
      await waitFor(() => expect(screen.queryByRole('alert')).not.toBeInTheDocument());
      await waitFor(() => expect(queryClient.isFetching()).toBe(0));
    };
    await retryAll(
      2,
      getListWikiSpacesMockHandler(spaces),
      getListCompanyWideDocumentsMockHandler([document]),
    );
    server.use(
      failing('*/api/v1/wiki/spaces/:spaceId/folders'),
      failing('*/api/v1/wiki/spaces/:spaceId/documents'),
    );
    await act(() => router.navigate(`${paths.wikiHome}?space=${IT}`));
    await retryAll(2, getListWikiFoldersMockHandler([]), getListWikiDocumentsMockHandler([]));
    server.use(failing('*/api/v1/wiki/documents/search'));
    await act(() => router.navigate(`${paths.wikiHome}?q=VPN`));
    await retryAll(1, getSearchWikiDocumentsMockHandler([document]));
  });

  it('AC-002.14 AC-002.19 browses all three folder levels and opens a document through the feature mocks (BUG-358)', async () => {
    URL.createObjectURL = vi.fn(() => 'blob:vpn');
    URL.revokeObjectURL = vi.fn();
    server.resetHandlers();
    // The generated file mock answers a jsdom Blob, which msw cannot stream.
    server.use(
      http.get(
        '*/api/v1/wiki/documents/:documentId/file',
        () => new HttpResponse(new TextEncoder().encode('%PDF-1.1')),
      ),
    );
    const { user, router, queryClient } = await openHome(`?space=${IT}`);
    const tree = await screen.findByRole('tree', { name: 'Folders' });
    expect(tree).toHaveTextContent('Guides');
    expect(tree).toHaveTextContent('Network');
    await user.click(within(tree).getByText('VPN'));
    await user.click(await screen.findByRole('link', { name: /^VPN connection guide/ }));
    await user.click(await within(preview()).findByRole('button', { name: 'Open' }));
    await waitFor(
      () => expect(screen.getByTitle('VPN connection guide')).toHaveAttribute('src', 'blob:vpn'),
      { timeout: 5000 },
    );
    expect(router.state.location.pathname).toBe(
      paths.wikiDocument('00000000-0000-4000-8000-000000009001'),
    );
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
  });

  it('AC-002.15 shows only Company-wide, Search, the documents and the preview when no Space is viewable, even with a stale URL', async () => {
    server.use(getListWikiSpacesMockHandler([]));
    const requests = vi.fn();
    server.events.on('request:start', ({ request }) => {
      if (/\/spaces\/[^/]+\/(folders|documents)/.test(request.url)) requests();
    });
    await openHome();
    const navigator = screen.getByRole('navigation', { name: 'Wiki' });
    expect(
      within(navigator)
        .getAllByRole('link')
        .map((link) => link.textContent),
    ).toEqual(['Company-wide']);
    expect(within(navigator).getByRole('link', { name: 'Company-wide' })).toHaveAttribute(
      'aria-current',
      'page',
    );
    expect(screen.queryByRole('region', { name: 'Spaces' })).not.toBeInTheDocument();
    expect(screen.queryByRole('tree')).not.toBeInTheDocument();
    expect(rowLink('VPN guide')).toBeInTheDocument();
    expect(preview()).toBeInTheDocument();
    for (const name of ['Upload documents', 'New folder', 'Space Settings']) {
      expect(screen.queryByRole('button', { name })).not.toBeInTheDocument();
    }
    expect(requests).not.toHaveBeenCalled();
  });

  it('AC-002.16 shows MSG04 in the list and the preview for an empty Company-wide list, folder and search result', async () => {
    server.use(getListCompanyWideDocumentsMockHandler([]), getSearchWikiDocumentsMockHandler([]));
    const { user, box, queryClient } = await openHome('');
    const listPane = () => screen.getByRole('heading', { name: 'Company-wide' }).parentElement;
    expect(listPane()?.parentElement).toHaveTextContent(msg('MSG04'));
    expect(within(preview()).getByText(msg('MSG04'))).toBeInTheDocument();
    await user.click(screen.getByRole('link', { name: 'IT Space' }));
    expect(await screen.findByRole('heading', { name: 'IT Space' })).toBeInTheDocument();
    await waitFor(() => expect(screen.getAllByText(msg('MSG04'))).toHaveLength(2));
    await user.click(box);
    await user.paste('no match');
    await user.keyboard('{Enter}');
    expect(
      await screen.findByRole('heading', { name: 'Search results for “no match”' }),
    ).toBeInTheDocument();
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
    expect(screen.getAllByText(msg('MSG04'))).toHaveLength(2);
  });

  it('AC-002.17 keeps Space and folder in the URL, removes q and doc on a Space or folder selection, clears the old folder on Space change, supports Back, and collapses and expands the tree', async () => {
    const { user, router, queryClient, search } = await openHome(
      `?q=VPN&doc=${document.documentId}`,
    );
    await user.click(screen.getByRole('link', { name: 'IT Space' }));
    expect(search().has('q')).toBe(false);
    expect(search().has('doc')).toBe(false);
    await user.click(
      await within(screen.getByRole('tree', { name: 'Folders' })).findByText('Guides'),
    );
    await waitFor(() => expect(search().get('folder')).toBe(FOLDER));
    expect(await screen.findByRole('link', { name: /^VPN guide/ })).toBeInTheDocument();
    await user.click(rowLink('Employee handbook'));
    expect(search().get('doc')).toBe(handbook.documentId);
    await user.click(screen.getByRole('link', { name: 'HR Space' }));
    expect(search().get('space')).toBe(HR);
    expect(search().has('folder')).toBe(false);
    expect(search().has('doc')).toBe(false);
    await act(() => router.navigate(-1));
    expect(search().get('space')).toBe(IT);
    expect(search().get('folder')).toBe(FOLDER);
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
    expect(screen.getByRole('tree', { name: 'Folders' })).toHaveTextContent('Guides');
    // A folder selection in the tree removes q and doc, Top level clears the folder, and a folder collapses.
    await act(() =>
      router.navigate(`${paths.wikiHome}?space=${IT}&q=VPN&doc=${document.documentId}`),
    );
    const tree = screen.getByRole('tree', { name: 'Folders' });
    await user.click(within(tree).getByText('Guides'));
    await waitFor(() => expect(search().get('folder')).toBe(FOLDER));
    expect(search().has('q')).toBe(false);
    expect(search().has('doc')).toBe(false);
    // Clicking the selected folder again does not deselect it.
    await user.click(within(tree).getByText('Guides'));
    expect(search().get('folder')).toBe(FOLDER);
    const switcher = within(tree)
      .getByText('Guides')
      .closest('.ant-tree-treenode')
      ?.querySelector('.ant-tree-switcher');
    if (!switcher) throw new Error('Guides switcher missing');
    await user.click(switcher);
    await waitFor(() => expect(within(tree).queryByText('Network')).not.toBeInTheDocument());
    await user.click(switcher);
    expect(await within(tree).findByText('Network')).toBeInTheDocument();
    await user.click(within(tree).getByText('Top level'));
    await waitFor(() => expect(search().has('folder')).toBe(false));
    expect(search().get('space')).toBe(IT);
  });

  it('AC-002.17 clears a foreign or missing folder on 404 and shows the selected Space root (BUG-259)', async () => {
    const requestedFolders: (string | null)[] = [];
    server.use(
      http.get('*/api/v1/wiki/spaces/:spaceId/documents', ({ request }) => {
        const folder = new URL(request.url).searchParams.get('folderId');
        requestedFolders.push(folder);
        if (folder) return problem(404, 'MSG04');
      }),
      getListWikiDocumentsMockHandler([
        { ...document, title: 'Root guide', folderId: null, folderName: null },
      ]),
    );
    const { router, queryClient, search, user } = await openHome(`?space=${IT}&folder=${HR}&q=VPN`);
    await waitFor(() => expect(search().has('folder')).toBe(false));
    expect(search().get('space')).toBe(IT);
    expect(search().get('q')).toBe('VPN');
    // The root request starts only after the stale folder leaves the URL; wait for it.
    await waitFor(() => expect(requestedFolders).toEqual([HR, null]));
    await user.click(screen.getByRole('link', { name: 'Clear search' }));
    expect(await screen.findByRole('link', { name: 'Root guide' })).toBeInTheDocument();
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
    expect(screen.queryByRole('button', { name: 'Try again' })).not.toBeInTheDocument();
    await act(() => router.navigate(`${paths.wikiHome}?space=${IT}&q=previous`));
    await act(() => router.navigate(`${paths.wikiHome}?space=${IT}&folder=${HR}&q=VPN`));
    await waitFor(() => expect(search().has('folder')).toBe(false));
    await act(() => router.navigate(-1));
    expect(search().get('q')).toBe('previous');
    expect(search().has('folder')).toBe(false);
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
  });

  it('AC-002.18 AC-002.23 blocks overlong and blank searches, sends valid text unchanged, shows the results and Clear search removes q, and blocks an overlong shared URL', async () => {
    const queries: string[] = [];
    server.use(
      getSearchWikiDocumentsMockHandler(({ request }) => {
        queries.push(new URL(request.url).searchParams.get('q') ?? '');
        return [document];
      }),
    );
    const { user, box, router, queryClient, search } = await openHome();
    await user.click(box);
    await user.paste('x'.repeat(201));
    await user.keyboard('{Enter}');
    expect(
      screen.getByText(msg('MSG02', { field_name: 'Search', max_length: 200 })),
    ).toBeInTheDocument();
    expect(queries).toEqual([]);
    await user.clear(box);
    await user.paste('   ');
    await user.keyboard('{Enter}');
    expect(queries).toEqual([]);
    await user.clear(box);
    const q = ` ${'x'.repeat(198)} `;
    await user.paste(q);
    await user.keyboard('{Enter}');
    expect(
      await screen.findByRole('heading', { name: /^Search results for “\s*x{198}\s*”$/ }),
    ).toBeInTheDocument();
    expect(queries).toEqual([q]);
    expect(search().get('q')).toBe(q);
    expect(await screen.findByRole('link', { name: /^VPN guide/ })).toBeInTheDocument();
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
    await user.click(screen.getByRole('link', { name: 'Clear search' }));
    expect(search().has('q')).toBe(false);
    expect(search().get('space')).toBe(IT);
    expect(await screen.findByRole('heading', { name: 'IT Space / Guides' })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Clear search' })).not.toBeInTheDocument();
    // An overlong search in a shared URL is blocked without truncating it.
    const long = 'x'.repeat(201);
    await act(() => router.navigate(`${paths.wikiHome}?space=${IT}&q=${long}`));
    await waitFor(() =>
      expect(screen.getByRole('searchbox', { name: 'Search' })).toHaveValue(long),
    );
    expect(
      screen.getByText(msg('MSG02', { field_name: 'Search', max_length: 200 })),
    ).toBeInTheDocument();
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
    expect(queries).toEqual([q]);
  });

  it('AC-002.21 shows the manager buttons and folder menu only for a managed Space, opens the Folder popup, navigates Space Settings, and navigates Upload with folder context (BUG-254)', async () => {
    const { user, router, queryClient, search } = await openHome();
    expect(screen.getByRole('button', { name: 'New folder' })).toBeEnabled();
    expect(screen.getByRole('button', { name: 'Space Settings' })).toBeEnabled();
    // Rename, Move and Delete live in a "⋯" menu per folder.
    await user.click(screen.getByRole('button', { name: 'Actions for Network' }));
    const menu = (await screen.findByRole('menuitem', { name: 'Rename' })).closest('[role="menu"]');
    if (!(menu instanceof HTMLElement)) throw new Error('Folder menu missing');
    expect(
      within(menu)
        .getAllByRole('menuitem')
        .map((item) => item.textContent),
    ).toEqual(['Rename', 'Move', 'Delete']);
    // Opening the menu does not select the folder.
    expect(search().get('folder')).toBe(FOLDER);
    await user.click(within(menu).getByRole('menuitem', { name: 'Rename' }));
    for (const action of ['Rename', 'Move'] as const) {
      if (action === 'Move') await folderAction(user, 'Network', action);
      const dialog = await screen.findByRole('dialog', { name: 'Folder' });
      expect(within(dialog).getByRole('textbox', { name: 'Name' })).toHaveValue('Network');
      expect(search().get('folder')).toBe(FOLDER);
      await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
      await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    }
    // A Space the user only views has no manager buttons or folder actions.
    await act(() => router.navigate(`${paths.wikiHome}?space=${HR}`));
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
    expect(screen.queryByRole('button', { name: 'Upload documents' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Space Settings' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'New folder' })).not.toBeInTheDocument();
    expect(screen.getByRole('tree', { name: 'Folders' })).toHaveTextContent('Guides');
    expect(screen.queryByRole('button', { name: /^Actions for/ })).not.toBeInTheDocument();
    // No Space selected: no manager buttons until the user selects one they manage.
    await act(() => router.navigate(paths.wikiHome));
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
    expect(screen.queryByRole('button', { name: 'Upload documents' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'New folder' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Space Settings' })).not.toBeInTheDocument();
    await user.click(screen.getByRole('link', { name: 'IT Space' }));
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
    expect(screen.getByRole('link', { name: 'IT Space' })).toHaveAttribute('aria-current', 'page');
    expect(screen.getByRole('button', { name: 'Upload documents' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'New folder' })).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Space Settings' }));
    await waitFor(() => expect(router.state.location.pathname).toBe(paths.spaceSettings(IT)));
    await act(() => router.navigate(`${paths.wikiHome}?space=${IT}&folder=${FOLDER}`));
    await user.click(await screen.findByRole('button', { name: 'Upload documents' }));
    await waitFor(() => expect(router.state.location.pathname).toBe(paths.wikiUpload));
    expect(search().get('space')).toBe(IT);
    expect(search().get('folder')).toBe(FOLDER);
  });

  it('AC-002.14 AC-002.22 keeps the list loading until the Company-wide response arrives, then marks Company-wide current and lists its documents in server order with the Space name on each row', async () => {
    let release = () => {};
    const pending = new Promise<void>((resolve) => {
      release = resolve;
    });
    server.use(
      getListCompanyWideDocumentsMockHandler(async () => {
        await pending;
        return [{ ...document, visibility: 'COMPANY_WIDE' }, handbook];
      }),
    );
    const { queryClient } = renderApp(
      `${paths.wikiHome}?space=${'00000000-0000-4000-8000-0000000000ff'}`,
      { role: 'KNOWLEDGE_MANAGER' },
    );
    await screen.findByRole('searchbox', { name: 'Search' }, { timeout: 5000 });
    expect(screen.getAllByText('Loading ...').length).toBeGreaterThan(0);
    expect(screen.queryByText(msg('MSG04'))).not.toBeInTheDocument();
    release();
    await screen.findByRole('link', { name: /^VPN guide/ });
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
    expect(screen.getByRole('link', { name: 'Company-wide' })).toHaveAttribute(
      'aria-current',
      'page',
    );
    expect(screen.getByRole('heading', { name: 'Company-wide' })).toBeInTheDocument();
    const rows = screen.getAllByRole('listitem');
    expect(rows.map((row) => row.textContent)).toEqual([
      expect.stringMatching(/^VPN guideGuideIT Space/),
      expect.stringMatching(/^Employee handbookPolicyHR Space/),
    ]);
  });

  it('AC-002.24 previews the first row, then the selected row with its details, Open and Download', async () => {
    const { user, search, router } = await openHome(`?space=${IT}&folder=${FOLDER}&doc=${HR}`);
    expect(rowLink('VPN guide')).toHaveAttribute('aria-current', 'true');
    expect(
      await within(preview()).findByRole('heading', { name: 'VPN guide' }),
    ).toBeInTheDocument();
    await user.click(rowLink('Employee handbook'));
    expect(search().get('doc')).toBe(handbook.documentId);
    expect(rowLink('Employee handbook')).toHaveAttribute('aria-current', 'true');
    const pane = preview();
    expect(
      await within(pane).findByRole('heading', { name: 'Employee handbook' }),
    ).toBeInTheDocument();
    expect(pane).toHaveTextContent('Company-wide');
    const terms = [...pane.querySelectorAll('dt')].map((dt) => [
      dt.textContent,
      dt.nextElementSibling?.textContent,
    ]);
    expect(terms).toEqual([
      ['Type', 'Policy'],
      ['Space', 'HR Space'],
      ['Folder', '—'],
      ['Owner', 'Tran Hai Anh'],
      ['Updated', '13/11/2026 15:00'],
      ['File', 'guide.pdf'],
      ['Size', '24 KB'],
      ['Index', 'Indexed'],
    ]);
    expect(await within(pane).findByTitle('Employee handbook')).toHaveAttribute(
      'src',
      'blob:file#page=1&view=FitH&zoom=page-width&toolbar=0',
    );
    expect(pane).not.toHaveTextContent(detail(handbook).content.slice(0, 40));
    expect(within(pane).getByRole('link', { name: /Download/ })).toHaveAttribute(
      'href',
      expect.stringMatching(new RegExp(`/wiki/documents/${handbook.documentId}/file$`)),
    );
    await user.click(within(pane).getByRole('button', { name: 'Open' }));
    await waitFor(() =>
      expect(router.state.location.pathname).toBe(paths.wikiDocument(handbook.documentId)),
    );
  });

  it('AC-002.24 AC-002.25 AC-002.27 previews the first DOCX page zoomed to the pane, falls back to the first 420 characters when the file cannot be loaded, is not a PDF or cannot be rendered, and shows a retryable error then MSG110 (BUG-391)', async () => {
    const uuid = (index: number) => `00000000-0000-4000-8000-00000000b00${index}`;
    const files = [
      { title: 'Docx pages', fileName: 'a.docx', file: 'two' },
      { title: 'Docx unmeasured', fileName: 'b.docx', file: 'unmeasured' },
      { title: 'Docx empty', fileName: 'c.docx', file: 'empty' },
      { title: 'Docx broken', fileName: 'd.docx', file: 'broken' },
      { title: 'Pdf missing', fileName: 'e.pdf', file: null },
      { title: 'Pdf not a pdf', fileName: 'f.pdf', file: '<html>not a pdf</html>' },
      { title: 'Gone document', fileName: 'g.pdf', file: '%PDF-1.1' },
    ].map((item, index) => ({
      ...item,
      summary: { ...document, documentId: uuid(index), title: item.title },
    }));
    const byId = (id: string | readonly string[] | undefined) =>
      files.find((item) => item.summary.documentId === id);
    const gone = files[6];
    let goneStatus = 500;
    const createUrl = vi.fn(() => 'blob:file');
    URL.createObjectURL = createUrl;
    // The bytes of the file say what the mocked docx-preview draws.
    renderDocx.mockImplementation(async (blob: Blob, container: HTMLElement) => {
      const kind = await blob.text();
      if (kind === 'broken') throw new Error('bad docx');
      const pages =
        kind === 'two'
          ? '<section>Page one</section><section>Page two</section>'
          : kind === 'unmeasured'
            ? '<section>Unmeasured page</section>'
            : '';
      container.innerHTML = `<div class="docx-wrapper">${pages}</div>`;
    });
    server.use(
      getListWikiDocumentsMockHandler(({ request }) =>
        new URL(request.url).searchParams.get('folderId') === FOLDER
          ? files.map((item) => item.summary)
          : [],
      ),
      http.get('*/api/v1/wiki/documents/:documentId', ({ params }) => {
        const item = byId(params.documentId);
        if (!item) return undefined;
        if (item === gone) return goneStatus === 500 ? problem(500) : problem(404, 'MSG110');
        return HttpResponse.json({ ...detail(item.summary), fileName: item.fileName });
      }),
      http.get('*/api/v1/wiki/documents/:documentId/file', ({ params }) => {
        const item = byId(params.documentId);
        return !item || item.file === null
          ? problem(404, 'MSG110')
          : new HttpResponse(new TextEncoder().encode(item.file));
      }),
    );
    // jsdom measures every element as 0 wide; give "Page one" 1000 and the pane 500.
    const natural = vi
      .spyOn(HTMLElement.prototype, 'offsetWidth', 'get')
      .mockImplementation(function (this: HTMLElement) {
        return this.textContent === 'Page one' ? 1000 : 0;
      });
    const pane = vi.spyOn(Element.prototype, 'clientWidth', 'get').mockReturnValue(500);
    try {
      const { user } = await openHome();
      for (const [index, item] of files.entries()) {
        if (index > 0) await user.click(rowLink(item.title));
        const content = detail(item.summary).content;
        if (item.file === 'two') {
          const page = await within(preview()).findByLabelText(item.title);
          await waitFor(() => expect(page).toHaveTextContent('Page one'));
          expect(page).not.toHaveTextContent('Page two');
          expect(page.querySelector('section')?.style.zoom).toBe('0.5');
        } else if (item.file === 'unmeasured') {
          const page = await within(preview()).findByLabelText(item.title);
          await waitFor(() => expect(page).toHaveTextContent('Unmeasured page'));
          expect(page.querySelector('section')?.style.zoom).toBe('');
        } else if (item.file === 'empty') {
          const page = await within(preview()).findByLabelText(item.title);
          await waitFor(() => expect(page.querySelector('.docx-wrapper')).not.toBeNull());
          expect(page.querySelector('section')).toBeNull();
        } else if (item === gone) {
          expect(await within(preview()).findByRole('alert')).toHaveTextContent(msg('MSG06'));
          goneStatus = 404;
          await user.click(within(preview()).getByRole('button', { name: 'Try again' }));
          expect(await within(preview()).findByText(msg('MSG110'))).toBeInTheDocument();
          expect(msg('MSG110')).toBe('This document is no longer available.');
        } else {
          const excerpt = await within(preview()).findByText(content.slice(0, 420));
          expect(excerpt).toBeInTheDocument();
          expect(preview()).not.toHaveTextContent(content.slice(0, 421));
          expect(within(preview()).queryByTitle(item.title)).not.toBeInTheDocument();
          expect(within(preview()).queryByLabelText(item.title)).not.toBeInTheDocument();
        }
      }
      // A file without the %PDF- header never becomes a blob URL.
      expect(createUrl).not.toHaveBeenCalled();
    } finally {
      natural.mockRestore();
      pane.mockRestore();
    }
  });

  it('AC-003.15 AC-003.16 shows a new folder at once, keeps a nonempty folder with MSG87 and a disabled Delete, and cancels then confirms Delete and clears a deleted selection (BUG-386)', async () => {
    const NEW = '00000000-0000-4000-8000-0000000000f5';
    const deleted = vi.fn();
    let folders = [{ folderId: CHILD, parentId: null, name: 'Network', level: 1 }];
    server.use(
      getListWikiFoldersMockHandler(() => folders),
      getCreateWikiFolderMockHandler(() => {
        const created = { folderId: NEW, parentId: null, name: 'ST2 Network', level: 1 };
        folders = [...folders, created];
        return created;
      }),
      http.delete('*/api/v1/wiki/folders/:folderId', ({ params }) => {
        if (params.folderId === NEW)
          return problem(409, 'MSG87', { params: { folder_count: 2, document_count: 3 } });
        deleted(params.folderId);
        folders = folders.filter((folder) => folder.folderId !== CHILD);
        return new HttpResponse(null, { status: 204 });
      }),
    );
    const { user, search, queryClient } = await openHome(`?space=${IT}&folder=${CHILD}`);
    const tree = () => screen.getByRole('tree', { name: 'Folders' });
    expect(tree()).not.toHaveTextContent('ST2 Network');
    await user.click(screen.getByRole('button', { name: 'New folder' }));
    const form = await screen.findByRole('dialog', { name: 'Folder' });
    await user.click(within(form).getByRole('textbox', { name: 'Name' }));
    await user.paste('ST2 Network');
    await user.click(within(form).getByRole('button', { name: 'Save' }));
    await waitFor(() => expect(screen.getAllByText(msg('MSG05'))).toHaveLength(1));
    await waitFor(() => expect(tree()).toHaveTextContent('ST2 Network'));
    // The refreshed tree must settle before the two-click "⋯" menu is used.
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
    // MSG87: the folder stays, the server counts are shown and Delete is disabled.
    await folderAction(user, 'ST2 Network', 'Delete');
    // In tests antd gives every popup the id "test-id", so a later dialog is found by role alone.
    const blocked = await screen.findByRole('dialog');
    const confirm = within(blocked).getByRole('button', { name: 'Delete' });
    await user.click(confirm);
    expect(
      await within(blocked).findByText(msg('MSG87', { folder_count: 2, document_count: 3 })),
    ).toBeInTheDocument();
    expect(confirm).toBeDisabled();
    expect(tree()).toHaveTextContent('ST2 Network');
    await user.click(within(blocked).getByRole('button', { name: 'Cancel' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    // Cancel sends no request; confirming deletes the selected folder and clears the selection.
    await folderAction(user, 'Network', 'Delete');
    let dialog = await screen.findByRole('dialog');
    expect(dialog).toHaveTextContent('Network');
    expect(deleted).not.toHaveBeenCalled();
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(deleted).not.toHaveBeenCalled();
    await folderAction(user, 'Network', 'Delete');
    dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByRole('button', { name: 'Delete' }));
    await waitFor(() => expect(screen.getAllByText(msg('MSG05'))).toHaveLength(2));
    await waitFor(() => expect(within(tree()).queryByText('Network')).not.toBeInTheDocument());
    expect(deleted).toHaveBeenCalledExactlyOnceWith(CHILD);
    expect(search().has('folder')).toBe(false);
  });
});

// jsdom has no layout, so these read the style sheet.
describe('WikiHomePage layout', () => {
  const phone = homeCss.slice(homeCss.indexOf('@media (max-width: 575px)'));

  it('sets the list and preview titles in the heading font (BUG-705)', () => {
    expect(homeCss).toMatch(
      /\.listTitle h2,\s*h3\.previewTitle\.previewTitle \{[^}]*font-family: var\(--font-heading\);/,
    );
  });

  it('divides the panes with the navy line of the frame (BUG-706)', () => {
    for (const pane of ['navigator', 'listTitle', 'preview']) {
      expect(homeCss).toMatch(
        new RegExp(
          `\\n\\.${pane} \\{[^}]*border-(right|bottom|left): var\\(--ant-line-width\\) solid var\\(--ant-color-border\\);`,
        ),
      );
    }
  });

  it('gives the search its own row on a phone (BUG-707)', () => {
    expect(homeCss).toMatch(/\n\.toolbar \{[^}]*flex-wrap: wrap;/);
    expect(phone).toMatch(/\.search\.search \{\s*flex-basis: 100%;/);
  });

  it('wraps the title and details of a list row instead of cutting them (BUG-708)', () => {
    const rowRules = homeCss.match(/\.(rowTitle|rowSub|rowEnd)\b[^{]*\{[^}]*\}/g)?.join() ?? '';
    expect(rowRules).toContain('flex-wrap: wrap');
    expect(rowRules).not.toMatch(/nowrap|ellipsis/);
  });
});

describe('WikiHomePage with a Confluence-linked Space', () => {
  const page: WikiDocumentSummary = {
    ...document,
    owner: 'Page Author',
    source: 'CONFLUENCE',
    sourceUrl: 'https://acme.atlassian.net/wiki/pages/1',
  };

  it('AC-009.20 hides Upload documents, New folder and the folder actions of a linked Space', async () => {
    server.use(
      getGetWikiSpaceSettingsMockHandler({
        spaceId: IT,
        name: 'IT Space',
        departmentName: 'IT',
        knowledgeManagers: [],
        ownDepartment: {
          departmentId: '00000000-0000-4000-8000-0000000000d1',
          name: 'IT',
          locked: true,
        },
        departments: [],
        users: [],
        confluence: {
          spaceKey: 'SUP',
          email: 'bot@company.example',
          linkedAt: '2026-12-17T01:00:00Z',
          linkedBy: 'Lê Thu Hương',
          pagesChosen: true,
          lastSyncAt: null,
          lastSyncResult: null,
          lastSyncErrorCode: null,
        },
      }),
    );
    await openHome();
    expect(screen.getByRole('button', { name: 'Space Settings' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Upload documents' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'New folder' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Actions for Guides' })).not.toBeInTheDocument();
  });

  it('AC-009.23 shows the Confluence page tree deeper than three levels', async () => {
    const id = (level: number) => `00000000-0000-4000-8000-0000000000e${level}`;
    server.use(
      getListWikiFoldersMockHandler(
        [1, 2, 3, 4, 5].map((level) => ({
          folderId: id(level),
          parentId: level === 1 ? null : id(level - 1),
          name: `Level ${level}`,
          level,
        })),
      ),
    );
    await openHome();
    expect(await screen.findByText('Level 5')).toBeInTheDocument();
  });

  it('AC-009.19 tags a Confluence document in the list and previews its text with Open in Confluence and no Download', async () => {
    server.use(
      getListWikiDocumentsMockHandler([page]),
      getGetWikiDocumentMockHandler({
        ...detail(page),
        fileName: null,
        fileSize: null,
        content: 'Page text from Confluence',
      }),
    );
    await openHome();
    const row = screen.getByRole('link', { name: page.title });
    expect(within(row).getByText('Confluence')).toBeInTheDocument();
    const preview = screen.getByRole('complementary', { name: 'Preview' });
    expect(await within(preview).findByText('Page text from Confluence')).toBeInTheDocument();
    const open = within(preview).getByRole('link', { name: 'Open in Confluence' });
    expect(open).toHaveAttribute('href', page.sourceUrl);
    expect(open).toHaveAttribute('target', '_blank');
    expect(open).toHaveAttribute('rel', 'noopener noreferrer');
    expect(within(preview).queryByRole('link', { name: /Download/ })).not.toBeInTheDocument();
    expect(within(preview).queryByRole('button', { name: /Download/ })).not.toBeInTheDocument();
  });
});

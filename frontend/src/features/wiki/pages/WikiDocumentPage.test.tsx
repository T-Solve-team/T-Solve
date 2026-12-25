import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import type { WikiDocumentDetail } from '@/shared/api';
import { getGetWikiDocumentMockHandler } from '@/shared/api/generated/wiki/wiki.msw';
import { problem } from '@/shared/api/mocks';
import { formatDateTime } from '@/shared/lib';
import { msg } from '@/shared/messages';
import { paths } from '@/shared/routing';
import { renderApp } from '@/test/render';

const renderDocx = vi.hoisted(() => vi.fn());
vi.mock('docx-preview', () => ({ renderAsync: renderDocx }));

const ID = '00000000-0000-4000-8000-000000009001';
const document: WikiDocumentDetail = {
  documentId: ID,
  title: 'VPN guide',
  spaceId: '00000000-0000-4000-8000-0000000000a1',
  spaceName: 'IT Space',
  folderId: null,
  folderName: null,
  visibility: 'COMPANY_WIDE',
  documentType: 'GUIDE',
  owner: 'Dang Nhat Minh',
  updatedAt: '2026-11-13T08:00:00Z',
  content: '<script>alert("test")</script>\nVPN instructions\n  Keep indentation.',
  fileName: 'vpn.pdf',
  fileSize: 1024,
  canDelete: false,
  inTrash: false,
  indexStatus: 'INDEXED',
  source: 'UPLOAD',
  sourceUrl: null,
  notAtSource: false,
};

describe('WikiDocumentPage', () => {
  it('AC-005.13 asks MSG100, cancels without deleting, keeps the document and confirmation after a failed delete, then shows MSG101 and returns to 11.1 without refetching the trashed document (BUG-281, BUG-305)', async () => {
    const read = vi.fn();
    server.use(
      // Other GET routes of the same shape (Wiki Home's lists) fall through to the default mocks.
      http.get('*/api/v1/wiki/documents/:documentId', ({ params }) => {
        if (params.documentId !== ID) return undefined;
        read();
        return HttpResponse.json({ ...document, canDelete: true });
      }),
    );
    const remove = vi.fn();
    let release = () => {};
    const pending = new Promise<void>((resolve) => {
      release = resolve;
    });
    server.use(
      http.delete('*/api/v1/wiki/documents/:documentId', async ({ params }) => {
        remove(params.documentId);
        if (remove.mock.calls.length === 1) {
          await pending;
          return problem(500);
        }
        return new HttpResponse(null, { status: 204 });
      }),
    );
    const user = userEvent.setup();
    const view = renderApp(paths.wikiDocument(ID), { role: 'KNOWLEDGE_MANAGER' });
    await user.click(await screen.findByRole('button', { name: 'Delete' }, { timeout: 5000 }));
    const confirm = await screen.findByRole('dialog');
    expect(confirm).toHaveTextContent(msg('MSG100', { title: document.title }));
    expect(remove).not.toHaveBeenCalled();
    await user.click(within(confirm).getByRole('button', { name: 'Cancel' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(remove).not.toHaveBeenCalled();
    await user.click(screen.getByRole('button', { name: 'Delete' }));
    await user.dblClick(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Move to trash' }),
    );
    await waitFor(() => expect(remove).toHaveBeenCalledExactlyOnceWith(ID));
    expect(view.router.state.location.pathname).toBe(paths.wikiDocument(ID));
    release();
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    expect(view.router.state.location.pathname).toBe(paths.wikiDocument(ID));
    expect(screen.queryByText(msg('MSG101'))).not.toBeInTheDocument();
    const retry = within(screen.getByRole('dialog')).getByRole('button', { name: /Move to trash/ });
    await waitFor(() => expect(retry).toBeEnabled());
    await user.click(retry);
    expect(await screen.findByText(msg('MSG101'))).toBeInTheDocument();
    await waitFor(() => expect(view.router.state.location.pathname).toBe(paths.wikiHome));
    expect(view.router.state.location.search).toBe(`?space=${document.spaceId}`);
    await waitFor(() => expect(view.queryClient.isFetching()).toBe(0));
    expect(remove).toHaveBeenCalledTimes(2);
    // BUG-305: Wiki Home does not read the trashed document again first.
    expect(read).toHaveBeenCalledOnce();
  });

  it('AC-002.19 AC-002.20 AC-002.26 AC-005.13 AC-005.18 shows each document state: failed indexing (KAN-479), In trash, Department and folder, plain text when the file fails (BUG-255), PDF and DOCX viewers (BUG-356, BUG-357), MSG110, an invalid id without a request (BUG-256) and a retried error', async () => {
    URL.createObjectURL = vi.fn(() => 'blob:vpn');
    URL.revokeObjectURL = vi.fn();
    const uuid = (index: number) => `00000000-0000-4000-8000-00000000c00${index}`;
    const definitions: (Partial<WikiDocumentDetail> & { file?: string | null })[] = [
      // 0: indexing failed with a reason
      { indexStatus: 'FAILED', indexError: 'The AI embedding service is unavailable.' },
      // 1: indexing failed without a reason
      { indexStatus: 'FAILED' },
      // 2: in the trash
      { inTrash: true },
      // 3: Department visibility and a named folder
      { folderName: 'Guides', visibility: 'DEPARTMENT' },
      // 4: the file cannot be loaded
      { file: null },
      // 5: a DOCX that cannot be rendered
      { fileName: 'vpn.docx', file: 'bad' },
      // 6: a PDF after a failed DOCX
      {},
      // 7: a DOCX with a script link
      { fileName: 'vpn.docx', file: 'links' },
    ];
    const scenarios = definitions.map(({ file, ...extra }, index) => ({
      file: file === undefined ? '%PDF-1.1' : file,
      detail: { ...document, ...extra, documentId: uuid(index), title: `Doc ${index}` },
    }));
    const byId = (id: string | readonly string[] | undefined) =>
      scenarios.find((item) => item.detail.documentId === id);
    const RETRIED = '00000000-0000-4000-8000-00000000d001';
    const MISSING = '00000000-0000-4000-8000-00000000d002';
    let retried = false;
    let release = () => {};
    const pending = new Promise<void>((resolve) => {
      release = resolve;
    });
    const requested: string[] = [];
    renderDocx.mockImplementation(async (blob: Blob, container: HTMLElement) => {
      const kind = await blob.text();
      if (kind === 'bad') throw new Error('bad docx');
      container.innerHTML =
        '<a href="javascript:alert(1)">bad</a><a href="https://example.com">good</a>';
    });
    server.use(
      http.get('*/api/v1/wiki/documents/:documentId', async ({ params }) => {
        requested.push(String(params.documentId));
        const item = byId(params.documentId);
        if (item) return HttpResponse.json(item.detail);
        if (params.documentId === RETRIED) {
          if (retried) return HttpResponse.json({ ...document, documentId: RETRIED });
          await pending;
          return problem(500);
        }
        return problem(404, 'MSG110');
      }),
      http.get('*/api/v1/wiki/documents/:documentId/file', ({ params }) => {
        const item = byId(params.documentId);
        return !item || item.file === null
          ? problem(404, 'MSG110')
          : new HttpResponse(new TextEncoder().encode(item.file));
      }),
    );
    const view = renderApp(paths.wikiDocument(uuid(0)), { role: 'KNOWLEDGE_MANAGER' });
    const go = (id: string) => act(() => view.router.navigate(paths.wikiDocument(id)));
    // KAN-479: why indexing failed, and that it is retried.
    expect(await screen.findByText('Index failed', {}, { timeout: 5000 })).toBeInTheDocument();
    expect(screen.getByText('The AI embedding service is unavailable.')).toBeInTheDocument();
    expect(screen.getByText(/retries automatically/)).toBeInTheDocument();
    await go(uuid(1));
    expect(await screen.findByText('Indexing failed.')).toBeInTheDocument();
    // AC-005.18: the In trash tag, neither Download nor Delete, and the plain text.
    await go(uuid(2));
    await screen.findByRole('heading', { name: 'Doc 2' });
    expect(screen.getByText('In trash')).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Download' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Delete' })).not.toBeInTheDocument();
    expect(screen.getByRole('region', { name: 'Content' }).textContent).toBe(document.content);
    // AC-002.19: Department visibility and a named folder.
    await go(uuid(3));
    expect(await screen.findByText('Guides')).toBeInTheDocument();
    expect(screen.getByText('Department')).toBeInTheDocument();
    // AC-002.19 AC-002.26: the header, literal plain text when the file fails, and Download (BUG-255).
    await go(uuid(4));
    expect(await screen.findByRole('heading', { name: 'Doc 4' })).toBeInTheDocument();
    for (const value of [
      'IT Space',
      'Company-wide',
      'Dang Nhat Minh',
      formatDateTime(document.updatedAt),
    ]) {
      expect(screen.getByText(value)).toBeInTheDocument();
    }
    expect(screen.getByText('Folder')).toBeInTheDocument();
    expect(screen.getByText('Type')).toBeInTheDocument();
    expect(screen.getByText('Guide')).toBeInTheDocument();
    const content = await screen.findByRole('region', { name: 'Content' });
    expect(content.textContent).toBe(document.content);
    expect(content.querySelector('script')).toBeNull();
    expect(screen.getByRole('link', { name: 'Download' })).toHaveAttribute(
      'href',
      `/api/v1/wiki/documents/${uuid(4)}/file`,
    );
    expect(screen.getByRole('link', { name: 'Download' })).toHaveAttribute('download', 'vpn.pdf');
    expect(screen.queryByRole('button', { name: 'Delete' })).not.toBeInTheDocument();
    // AC-002.26: a DOCX that cannot be rendered falls back to plain text.
    await go(uuid(5));
    expect(
      (await screen.findByRole('region', { name: 'Content' }, { timeout: 5000 })).textContent,
    ).toBe(document.content);
    // AC-002.19: the next document renders after a failed DOCX (BUG-356); a PDF opens in the browser viewer.
    await go(uuid(6));
    expect(await screen.findByTitle('Doc 6', {}, { timeout: 5000 })).toHaveAttribute(
      'src',
      'blob:vpn',
    );
    expect(screen.queryByRole('region', { name: 'Content' })).not.toBeInTheDocument();
    // AC-005.13: Delete stays hidden when canDelete is false, even for a Knowledge Manager.
    expect(screen.queryByRole('button', { name: 'Delete' })).not.toBeInTheDocument();
    // AC-002.19: a DOCX is rendered with docx-preview and its script links are removed (BUG-357).
    await go(uuid(7));
    await waitFor(() => expect(screen.getByText('bad')).not.toHaveAttribute('href'), {
      timeout: 5000,
    });
    expect(screen.getByText('good')).toHaveAttribute('rel', 'noopener noreferrer');
    expect(screen.getByLabelText('Doc 7')).toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'Content' })).not.toBeInTheDocument();
    // AC-002.20: an unavailable document is replaced by MSG110 with no Download.
    await go(MISSING);
    expect(await screen.findByText(msg('MSG110'), {}, { timeout: 5000 })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Download' })).not.toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'Content' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Try again' })).not.toBeInTheDocument();
    // AC-002.20: an invalid id shows MSG110 without a request (BUG-256).
    await go('invalid-id');
    expect(await screen.findByText(msg('MSG110'))).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Download' })).not.toBeInTheDocument();
    await waitFor(() => expect(view.queryClient.isFetching()).toBe(0));
    expect(requested).not.toContain('invalid-id');
    // AC-002.19: loading while pending, then an error that a retry recovers from.
    await go(RETRIED);
    expect(await screen.findByText('Loading ...')).toBeInTheDocument();
    release();
    expect(await screen.findByRole('alert')).toHaveTextContent(msg('MSG06'));
    retried = true;
    await userEvent.setup().click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByRole('heading', { name: 'VPN guide' })).toBeInTheDocument();
    await waitFor(() => expect(view.queryClient.isFetching()).toBe(0));
  });

  it('AC-002.19 ignores a file that finishes after the viewer is closed', async () => {
    for (const kind of ['PDF', 'DOCX that renders', 'DOCX that fails'] as const) {
      renderDocx.mockClear();
      const createUrl = vi.fn(() => 'blob:late');
      URL.createObjectURL = createUrl;
      URL.revokeObjectURL = vi.fn();
      let finish: (value: string | Error) => void = () => {};
      const late = new Promise<string>((resolve, reject) => {
        finish = (value) => (typeof value === 'string' ? resolve(value) : reject(value));
      });
      late.catch(() => undefined);
      server.use(
        getGetWikiDocumentMockHandler({
          ...document,
          fileName: kind === 'PDF' ? 'vpn.pdf' : 'vpn.docx',
        }),
        http.get(
          '*/api/v1/wiki/documents/:documentId/file',
          () => new HttpResponse(new TextEncoder().encode(kind === 'PDF' ? '%PDF-1.1' : 'PK')),
        ),
      );
      renderDocx.mockReturnValue(late);
      const text = vi.spyOn(Blob.prototype, 'text').mockReturnValue(late);
      try {
        const view = renderApp(paths.wikiDocument(ID), { role: 'EMPLOYEE' });
        await waitFor(() => expect(kind === 'PDF' ? text : renderDocx).toHaveBeenCalled(), {
          timeout: 5000,
        });
        view.unmount();
        await act(async () => {
          finish(kind === 'DOCX that fails' ? new Error('bad docx') : '%PDF-');
          await late.catch(() => undefined);
        });
      } finally {
        text.mockRestore();
      }
      expect(createUrl).not.toHaveBeenCalled();
    }
  });
});

describe('WikiDocumentPage for a Confluence document', () => {
  it('AC-009.19 shows the Confluence tag, Open in Confluence in a new tab, the text and no Download', async () => {
    server.use(
      getGetWikiDocumentMockHandler({
        ...document,
        owner: 'Page Author',
        fileName: null,
        fileSize: null,
        content: 'Page text from Confluence',
        source: 'CONFLUENCE',
        sourceUrl: 'https://acme.atlassian.net/wiki/pages/1',
        notAtSource: false,
      }),
    );
    renderApp(paths.wikiDocument(ID));
    expect(
      await screen.findByText('Page text from Confluence', {}, { timeout: 5000 }),
    ).toBeInTheDocument();
    expect(screen.getByText('Confluence')).toBeInTheDocument();
    expect(screen.queryByText('No longer at the source')).not.toBeInTheDocument();
    const open = screen.getByRole('link', { name: 'Open in Confluence' });
    expect(open).toHaveAttribute('href', 'https://acme.atlassian.net/wiki/pages/1');
    expect(open).toHaveAttribute('target', '_blank');
    expect(open).toHaveAttribute('rel', 'noopener noreferrer');
    expect(screen.queryByRole('link', { name: 'Download' })).not.toBeInTheDocument();
    expect(screen.getByText('Page Author')).toBeInTheDocument();
  });

  it('AC-009.19 warns No longer at the source while notAtSource', async () => {
    server.use(
      getGetWikiDocumentMockHandler({
        ...document,
        fileName: null,
        fileSize: null,
        source: 'CONFLUENCE',
        sourceUrl: 'https://acme.atlassian.net/wiki/pages/1',
        notAtSource: true,
      }),
    );
    renderApp(paths.wikiDocument(ID));
    expect(
      await screen.findByText('No longer at the source', {}, { timeout: 5000 }),
    ).toBeInTheDocument();
  });
});

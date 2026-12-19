import { screen, waitFor, within } from '@testing-library/react';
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

/** The original file as bytes (msw cannot stream a jsdom Blob). */
function fileHandler(text: string) {
  return http.get(
    '*/api/v1/wiki/documents/:documentId/file',
    () =>
      new HttpResponse(new TextEncoder().encode(text), {
        headers: { 'Content-Type': 'application/octet-stream' },
      }),
  );
}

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
  it('KAN-479 shows why indexing failed and that it is retried', async () => {
    server.use(
      getGetWikiDocumentMockHandler({
        ...document,
        indexStatus: 'FAILED',
        indexError: 'The AI embedding service is unavailable.',
      }),
    );
    renderApp(paths.wikiDocument(ID));
    expect(await screen.findByText('Index failed', {}, { timeout: 5000 })).toBeInTheDocument();
    expect(screen.getByText('The AI embedding service is unavailable.')).toBeInTheDocument();
    expect(screen.getByText(/retries automatically/)).toBeInTheDocument();
  });

  it('AC-005.13 asks MSG100, cancels without deleting, then shows MSG101 and returns home (BUG-281)', async () => {
    server.use(getGetWikiDocumentMockHandler({ ...document, canDelete: true }));
    const remove = vi.fn();
    let release = () => {};
    const pending = new Promise<void>((resolve) => {
      release = resolve;
    });
    server.use(
      http.delete('*/api/v1/wiki/documents/:documentId', async ({ params }) => {
        remove(params.documentId);
        await pending;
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
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'OK' }),
    );
    await waitFor(() => expect(remove).toHaveBeenCalledExactlyOnceWith(ID));
    expect(view.router.state.location.pathname).toBe(paths.wikiDocument(ID));
    release();
    expect(await screen.findByText(msg('MSG101'))).toBeInTheDocument();
    await waitFor(() => expect(view.router.state.location.pathname).toBe(paths.wikiHome));
    expect(view.router.state.location.search).toBe(`?space=${document.spaceId}`);
    await waitFor(() => expect(view.queryClient.isFetching()).toBe(0));
  });

  it('AC-005.13 returns to 11.1 without refetching the trashed document first (BUG-305)', async () => {
    const read = vi.fn();
    server.use(
      // Other GET routes of the same shape (Wiki Home's lists) fall through to the default mocks.
      http.get('*/api/v1/wiki/documents/:documentId', ({ params }) => {
        if (params.documentId !== ID) return undefined;
        read();
        return HttpResponse.json({ ...document, canDelete: true });
      }),
      http.delete(
        '*/api/v1/wiki/documents/:documentId',
        () => new HttpResponse(null, { status: 204 }),
      ),
    );
    const user = userEvent.setup();
    const view = renderApp(paths.wikiDocument(ID), { role: 'KNOWLEDGE_MANAGER' });
    await user.click(await screen.findByRole('button', { name: 'Delete' }, { timeout: 5000 }));
    await user.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'OK' }));
    await waitFor(() => expect(view.router.state.location.pathname).toBe(paths.wikiHome));
    await waitFor(() => expect(view.queryClient.isFetching()).toBe(0));
    expect(read).toHaveBeenCalledOnce();
  });

  it('AC-005.18 shows the In trash tag and neither Download nor Delete for a trashed document', async () => {
    server.use(getGetWikiDocumentMockHandler({ ...document, inTrash: true }));
    renderApp(paths.wikiDocument(ID), { role: 'KNOWLEDGE_MANAGER' });
    await screen.findByRole('heading', { name: document.title }, { timeout: 5000 });
    expect(screen.getByText('In trash')).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Download' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Delete' })).not.toBeInTheDocument();
    expect(screen.getByRole('region', { name: 'Content' }).textContent).toBe(document.content);
  });

  it('AC-005.13 keeps the document and confirmation after a failed delete and allows retry', async () => {
    server.use(getGetWikiDocumentMockHandler({ ...document, canDelete: true }));
    server.use(http.delete('*/api/v1/wiki/documents/:documentId', () => problem(500)));
    const user = userEvent.setup();
    const view = renderApp(paths.wikiDocument(ID), { role: 'KNOWLEDGE_MANAGER' });
    await user.click(await screen.findByRole('button', { name: 'Delete' }, { timeout: 5000 }));
    await user.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'OK' }));
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    expect(view.router.state.location.pathname).toBe(paths.wikiDocument(ID));
    expect(screen.queryByText(msg('MSG101'))).not.toBeInTheDocument();
    server.use(
      http.delete(
        '*/api/v1/wiki/documents/:documentId',
        () => new HttpResponse(null, { status: 204 }),
      ),
    );
    const retry = within(screen.getByRole('dialog')).getByRole('button', { name: 'OK' });
    await waitFor(() => expect(retry).toBeEnabled());
    await user.click(retry);
    expect(await screen.findByText(msg('MSG101'))).toBeInTheDocument();
    await waitFor(() => expect(view.router.state.location.pathname).toBe(paths.wikiHome));
    await waitFor(() => expect(view.queryClient.isFetching()).toBe(0));
  });

  it('AC-005.13 hides Delete when canDelete is false even for a Knowledge Manager', async () => {
    server.use(getGetWikiDocumentMockHandler(document));
    renderApp(paths.wikiDocument(ID), { role: 'KNOWLEDGE_MANAGER' });
    await screen.findByRole('heading', { name: document.title }, { timeout: 5000 });
    expect(screen.queryByRole('button', { name: 'Delete' })).not.toBeInTheDocument();
  });

  it('AC-002.19 shows a PDF in the browser viewer from a blob URL', async () => {
    URL.createObjectURL = vi.fn(() => 'blob:vpn');
    URL.revokeObjectURL = vi.fn();
    server.use(getGetWikiDocumentMockHandler(document), fileHandler('%PDF-1.1'));
    renderApp(paths.wikiDocument(ID), { role: 'EMPLOYEE' });
    expect(await screen.findByTitle('VPN guide', {}, { timeout: 5000 })).toHaveAttribute(
      'src',
      'blob:vpn',
    );
    expect(screen.queryByRole('region', { name: 'Content' })).not.toBeInTheDocument();
  });

  it('AC-002.19 renders a DOCX with docx-preview', async () => {
    renderDocx.mockResolvedValue(undefined);
    server.use(
      getGetWikiDocumentMockHandler({ ...document, fileName: 'vpn.docx' }),
      fileHandler('PK'),
    );
    renderApp(paths.wikiDocument(ID), { role: 'EMPLOYEE' });
    await waitFor(() => expect(renderDocx).toHaveBeenCalled(), { timeout: 5000 });
    expect(renderDocx.mock.calls[0]?.[1]).toBe(screen.getByLabelText('VPN guide'));
    expect(screen.queryByRole('region', { name: 'Content' })).not.toBeInTheDocument();
  });

  it('AC-002.26 falls back to plain text when the DOCX cannot be rendered', async () => {
    renderDocx.mockRejectedValue(new Error('bad docx'));
    server.use(
      getGetWikiDocumentMockHandler({ ...document, fileName: 'vpn.docx' }),
      fileHandler('not a zip'),
    );
    renderApp(paths.wikiDocument(ID), { role: 'EMPLOYEE' });
    expect(
      (await screen.findByRole('region', { name: 'Content' }, { timeout: 5000 })).textContent,
    ).toBe(document.content);
  });

  it('AC-002.19 renders the next document after a failed DOCX on the previous one (BUG-356)', async () => {
    URL.createObjectURL = vi.fn(() => 'blob:next');
    URL.revokeObjectURL = vi.fn();
    renderDocx.mockRejectedValue(new Error('bad docx'));
    const NEXT = '00000000-0000-4000-8000-000000009002';
    server.use(
      http.get('*/api/v1/wiki/documents/:documentId', ({ params }) =>
        HttpResponse.json(
          params.documentId === NEXT
            ? { ...document, documentId: NEXT, title: 'Next guide' }
            : { ...document, fileName: 'vpn.docx' },
        ),
      ),
      http.get(
        '*/api/v1/wiki/documents/:documentId/file',
        ({ params }) =>
          new HttpResponse(
            new TextEncoder().encode(params.documentId === NEXT ? '%PDF-1.1' : 'PK'),
          ),
      ),
    );
    const { router } = renderApp(paths.wikiDocument(ID), { role: 'EMPLOYEE' });
    await screen.findByRole('region', { name: 'Content' }, { timeout: 5000 });
    await router.navigate(paths.wikiDocument(NEXT));
    expect(await screen.findByTitle('Next guide', {}, { timeout: 5000 })).toHaveAttribute(
      'src',
      'blob:next',
    );
  });

  it('AC-002.19 removes script links from a rendered DOCX (BUG-357)', async () => {
    renderDocx.mockImplementation((_blob: Blob, container: HTMLElement) => {
      container.innerHTML =
        '<a href="javascript:alert(1)">bad</a><a href="https://example.com">good</a>';
      return Promise.resolve();
    });
    server.use(
      getGetWikiDocumentMockHandler({ ...document, fileName: 'vpn.docx' }),
      fileHandler('PK'),
    );
    renderApp(paths.wikiDocument(ID), { role: 'EMPLOYEE' });
    await waitFor(() => expect(screen.getByText('bad')).not.toHaveAttribute('href'), {
      timeout: 5000,
    });
    expect(screen.getByText('good')).toHaveAttribute('rel', 'noopener noreferrer');
  });

  it('AC-002.19 AC-002.26 shows the header, literal plain text when the file fails, and Download (BUG-255)', async () => {
    server.use(
      getGetWikiDocumentMockHandler(document),
      http.get('*/api/v1/wiki/documents/:documentId/file', () => problem(404, 'MSG110')),
    );
    const view = renderApp(paths.wikiDocument(ID), { role: 'EMPLOYEE' });
    expect(
      await screen.findByRole('heading', { name: 'VPN guide' }, { timeout: 5000 }),
    ).toBeInTheDocument();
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
      `/api/v1/wiki/documents/${ID}/file`,
    );
    expect(screen.getByRole('link', { name: 'Download' })).toHaveAttribute('download', 'vpn.pdf');
    expect(screen.queryByRole('button', { name: 'Delete' })).not.toBeInTheDocument();
    await waitFor(() => expect(view.queryClient.isFetching()).toBe(0));
  });

  it('AC-002.19 shows Department visibility and a named folder', async () => {
    server.use(
      getGetWikiDocumentMockHandler({
        ...document,
        folderName: 'Guides',
        visibility: 'DEPARTMENT',
      }),
    );
    renderApp(paths.wikiDocument(ID), { role: 'EMPLOYEE' });
    expect(await screen.findByText('Guides', {}, { timeout: 5000 })).toBeInTheDocument();
    expect(screen.getByText('Department')).toBeInTheDocument();
  });

  it('AC-002.20 replaces an unavailable document with MSG110 and no Download', async () => {
    server.use(http.get('*/api/v1/wiki/documents/:documentId', () => problem(404, 'MSG110')));
    renderApp(paths.wikiDocument(ID), { role: 'EMPLOYEE' });
    expect(await screen.findByText(msg('MSG110'), {}, { timeout: 5000 })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Download' })).not.toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'Content' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Try again' })).not.toBeInTheDocument();
  });

  it('AC-002.20 shows MSG110 for an invalid document id without requesting it (BUG-256)', async () => {
    const requests = vi.fn();
    server.use(
      http.get('*/api/v1/wiki/documents/:documentId', () => {
        requests();
        return problem(400);
      }),
    );
    const { queryClient } = renderApp(paths.wikiDocument('invalid-id'), { role: 'EMPLOYEE' });
    expect(await screen.findByText(msg('MSG110'), {}, { timeout: 5000 })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Download' })).not.toBeInTheDocument();
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
    expect(requests).not.toHaveBeenCalled();
  });

  it('AC-002.19 shows loading while pending and retries a failed document request', async () => {
    let release = () => {};
    const pending = new Promise<void>((resolve) => {
      release = resolve;
    });
    server.use(
      http.get('*/api/v1/wiki/documents/:documentId', async () => {
        await pending;
        return problem(500);
      }),
    );
    const user = userEvent.setup();
    renderApp(paths.wikiDocument(ID), { role: 'EMPLOYEE' });
    expect(await screen.findByText('Loading ...', {}, { timeout: 5000 })).toBeInTheDocument();
    release();
    expect(await screen.findByRole('alert')).toHaveTextContent(msg('MSG06'));
    server.use(getGetWikiDocumentMockHandler(document));
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByRole('heading', { name: 'VPN guide' })).toBeInTheDocument();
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

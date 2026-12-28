import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http } from 'msw';
import { server } from '@/mocks/server';
import type { WikiUploadPreview } from '@/shared/api';
import {
  getListWikiDocumentsQueryKey,
  getListCompanyWideDocumentsQueryKey,
  getSearchWikiDocumentsQueryKey,
} from '@/shared/api';
import {
  getExtractWikiUploadsMockHandler,
  getListWikiFoldersMockHandler,
  getPublishWikiDocumentsMockHandler,
} from '@/shared/api/generated/wiki/wiki.msw';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { paths } from '@/shared/routing';
import { renderApp } from '@/test/render';

const IT = '00000000-0000-4000-8000-0000000000a1';
const GUIDES = '00000000-0000-4000-8000-0000000000f1';
const NETWORK = '00000000-0000-4000-8000-0000000000f2';
const preview: WikiUploadPreview = {
  fileName: 'guide.PDF',
  title: 'guide',
  excerpt: 'Connect to the company VPN.',
  wordCount: 5,
  result: 'READY',
  documentType: 'GUIDE',
};

function file(name = 'guide.PDF', content = '%PDF-1.7\nReadable text') {
  return new File([content], name, {
    type: name.toLowerCase().endsWith('.pdf')
      ? 'application/pdf'
      : 'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
  });
}

async function openUpload(folder = GUIDES) {
  const view = renderApp(`${paths.wikiUpload}?space=${IT}${folder ? `&folder=${folder}` : ''}`, {
    role: 'KNOWLEDGE_MANAGER',
  });
  await screen.findByRole('combobox', { name: 'Folder' }, { timeout: 5000 });
  const user = userEvent.setup({ applyAccept: false });
  return { ...view, user, input: () => screen.getByLabelText('Files', { selector: 'input' }) };
}

async function addReadyFile(previews = [preview]) {
  server.use(getExtractWikiUploadsMockHandler(previews));
  const view = await openUpload();
  await view.user.upload(
    view.input(),
    previews.map((item) => file(item.fileName)),
  );
  await screen.findByRole('textbox', { name: 'Title for guide.PDF' });
  return view;
}

describe('UploadDocumentsPage', () => {
  it('keeps every upload column inside a 1366 px screen (BUG-720)', async () => {
    await addReadyFile();
    const table = screen.getByRole('table', { name: 'Documents to publish' });
    const widths = Array.from(table.querySelectorAll('col'), (col) => parseInt(col.style.width));
    // 1366 minus the side menu (224), the content and card padding and a scrollbar.
    expect(widths.reduce((sum, width) => sum + width, 0)).toBeLessThanOrEqual(1000);
    expect(parseInt(table.style.width)).toBeLessThanOrEqual(1000);
  });

  it('AC-004.18 lets the Folder list grow beyond the field within the viewport (BUG-640)', async () => {
    const { user } = await openUpload('');
    const folder = screen.getByRole('combobox', { name: 'Folder' });
    const field = folder.closest('.ant-select');
    if (!field) throw new Error('Missing Folder field');
    // The trigger skips both width and minWidth when jsdom reports a zero-width field.
    vi.spyOn(field, 'getBoundingClientRect').mockReturnValue(new DOMRect(0, 0, 100, 32));

    await user.click(folder);
    const tree = await screen.findByRole('tree');
    const popup = tree.closest<HTMLElement>('.ant-select-dropdown');
    await waitFor(() => expect(popup?.style.minWidth).toBe('100px'));
    expect(popup?.style.width).toBe('');
    expect(popup?.style.maxWidth).toBe('calc(100vw - 32px)');
  });

  it('AC-004.18 retries a failed Space list and a failed folder list, shows MSG08 for a missing Space and MSG04 for an unknown folder, and offers Top level', async () => {
    server.use(http.get('*/api/v1/wiki/spaces', () => problem(500, 'MSG06')));
    const { router } = renderApp(paths.wikiUpload, { role: 'KNOWLEDGE_MANAGER' });
    expect(await screen.findByText(msg('MSG06'), {}, { timeout: 5000 })).toBeInTheDocument();
    const user = userEvent.setup();
    server.resetHandlers();
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByText(msg('MSG08'))).toBeInTheDocument();
    server.use(http.get('*/api/v1/wiki/spaces/:spaceId/folders', () => problem(500, 'MSG06')));
    await act(() => router.navigate(`${paths.wikiUpload}?space=${IT}`));
    expect(await screen.findByText(msg('MSG06'), {}, { timeout: 5000 })).toBeInTheDocument();
    server.use(getListWikiFoldersMockHandler([]));
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByRole('combobox', { name: 'Folder' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe(paths.wikiUpload);
    expect(screen.getByText('Top level')).toBeInTheDocument();
    await act(() =>
      router.navigate(
        `${paths.wikiUpload}?space=${IT}&folder=00000000-0000-4000-8000-0000000000ee`,
      ),
    );
    expect(await screen.findByText(msg('MSG04'), {}, { timeout: 5000 })).toBeInTheDocument();
    expect(screen.queryByRole('combobox', { name: 'Folder' })).not.toBeInTheDocument();
  });

  it('AC-004.18 AC-004.22 AC-004.23 BUG-278 opens from Wiki Home with the selected folder and Department visibility, cancels back without publishing, and publishes through the stateful mocks with the chosen default visibility in the target folder', async () => {
    const publishes = vi.fn();
    server.use(
      http.post('*/api/v1/wiki/spaces/:spaceId/documents', () => {
        publishes();
        return undefined;
      }),
    );
    const { user, input, router } = await openUpload();
    expect(
      screen.getByRole('combobox', { name: 'Folder' }).closest('.ant-select'),
    ).toHaveTextContent('Guides');
    expect(
      screen.getByRole('combobox', { name: 'Visibility' }).closest('.ant-select'),
    ).toHaveTextContent('Department');
    expect(screen.getByRole('button', { name: 'Publish' })).toBeDisabled();
    // Top level removes the folder from the URL; Cancel then returns to the Space root without publishing.
    await user.click(screen.getByRole('combobox', { name: 'Folder' }));
    const tree = await screen.findByRole('tree');
    expect(within(tree).getByText('VPN')).toBeInTheDocument();
    await user.click(within(tree).getByText('Top level'));
    await waitFor(() => expect(router.state.location.search).toBe(`?space=${IT}`));
    await user.upload(input(), file('cancelled.pdf'));
    await screen.findByRole('textbox', { name: 'Title for cancelled.pdf' });
    await user.click(screen.getByRole('button', { name: 'Cancel' }));
    await waitFor(() => expect(router.state.location.pathname).toBe(paths.wikiHome));
    expect(router.state.location.search).toBe(`?space=${IT}`);
    expect(publishes).not.toHaveBeenCalled();
    await act(() => router.navigate(`${paths.wikiHome}?space=${IT}&folder=${NETWORK}`));
    await user.click(await screen.findByRole('button', { name: 'Upload documents' }));
    expect(router.state.location.search).toContain(`folder=${NETWORK}`);
    await screen.findByRole('combobox', { name: 'Folder' });
    // Choosing a folder in the tree puts it in the URL.
    for (const [folder, id] of [
      ['Guides', GUIDES],
      ['Network', NETWORK],
    ] as const) {
      await user.click(screen.getByRole('combobox', { name: 'Folder' }));
      await user.click(within(await screen.findByRole('tree')).getByText(folder));
      await waitFor(() =>
        expect(new URLSearchParams(router.state.location.search).get('folder')).toBe(id),
      );
    }
    await user.click(screen.getByRole('combobox', { name: 'Visibility' }));
    await user.click(screen.getByRole('option', { name: 'Company-wide' }));
    await user.upload(input(), file('selected-folder.pdf'));
    await screen.findByRole('textbox', { name: 'Title for selected-folder.pdf' });
    expect(
      screen
        .getByRole('combobox', { name: 'Visibility for selected-folder.pdf' })
        .closest('.ant-select'),
    ).toHaveTextContent('Company-wide');
    await user.click(screen.getByRole('button', { name: 'Publish' }));
    expect(await screen.findByText(msg('MSG95', { count: 1 }))).toBeInTheDocument();
    await waitFor(() => expect(router.state.location.pathname).toBe(paths.wikiHome));
    expect(new URLSearchParams(router.state.location.search).get('folder')).toBe(NETWORK);
    // Wiki Home is a lazy page and loads its Space, folders and documents in turn: give it more time (BUG-278).
    expect(
      await within(
        await screen.findByRole('list', { name: /Network$/ }, { timeout: 5000 }),
      ).findByRole('link', { name: 'selected-folder' }, { timeout: 5000 }),
    ).toBeInTheDocument();
    expect(publishes).toHaveBeenCalledTimes(1);
  });

  it('AC-004.19 rejects unsupported extensions, files above 10 MB and selections over ten files without extracting them, accepts exactly 10 MB, and counts existing rows', async () => {
    const extracted = vi.fn();
    server.use(
      getExtractWikiUploadsMockHandler(() => {
        extracted();
        return [{ ...preview, fileName: 'boundary.pdf', title: 'boundary' }];
      }),
    );
    const { user, input } = await openUpload();
    const oversized = file('large.pdf');
    Object.defineProperty(oversized, 'size', { value: 10 * 1024 * 1024 + 1 });
    await user.upload(input(), [file('notes.txt'), oversized]);
    expect(await screen.findByText(msg('MSG89', { file_name: 'notes.txt' }))).toBeInTheDocument();
    expect(screen.getByText(msg('MSG89', { file_name: 'large.pdf' }))).toBeInTheDocument();
    expect(screen.queryByRole('textbox', { name: /Title for/ })).not.toBeInTheDocument();
    expect(extracted).not.toHaveBeenCalled();
    // Exactly 10 MB is accepted, and only the valid file of a mixed selection is extracted.
    const boundary = new File(['%PDF-', new Uint8Array(10 * 1024 * 1024 - 5)], 'boundary.pdf', {
      type: 'application/pdf',
    });
    await user.upload(input(), [file('notes.txt'), boundary]);
    expect(
      await screen.findByRole('textbox', { name: 'Title for boundary.pdf' }),
    ).toBeInTheDocument();
    expect(screen.getByText(msg('MSG89', { file_name: 'notes.txt' }))).toBeInTheDocument();
    expect(screen.queryByText(msg('MSG89', { file_name: 'large.pdf' }))).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Publish' })).toBeEnabled();
    expect(extracted).toHaveBeenCalledTimes(1);
    // More than ten files are rejected whole; existing rows count towards the ten and stay.
    await user.upload(
      input(),
      Array.from({ length: 11 }, (_, index) => file(`${index}.pdf`)),
    );
    expect(await screen.findByText(msg('MSG88'))).toBeInTheDocument();
    await user.upload(input(), file('notes.txt'));
    expect(await screen.findByText(msg('MSG89', { file_name: 'notes.txt' }))).toBeInTheDocument();
    expect(screen.queryByText(msg('MSG88'))).not.toBeInTheDocument();
    await user.upload(
      input(),
      Array.from({ length: 10 }, (_, index) => file(`more-${index}.pdf`)),
    );
    expect(await screen.findByText(msg('MSG88'))).toBeInTheDocument();
    expect(screen.queryByText(msg('MSG89', { file_name: 'notes.txt' }))).not.toBeInTheDocument();
    expect(screen.getAllByRole('textbox', { name: /Title for/ })).toHaveLength(1);
    expect(extracted).toHaveBeenCalledTimes(1);
  });

  it('AC-004.20 extracts originals in order and shows editable rows, excerpts, counts and Remove, keeps earlier edits after another extraction and retries a failed batch', async () => {
    let names: string[] = [];
    server.use(
      getExtractWikiUploadsMockHandler(async ({ request }) => {
        names = (await request.formData())
          .getAll('files')
          .map((entry) => (typeof entry === 'string' ? entry : entry.name));
        // A third preview has no uploaded file behind it and is dropped.
        return [
          preview,
          { ...preview, fileName: 'handbook.DoCx', title: 'handbook' },
          { ...preview, fileName: 'ghost.pdf', title: 'ghost' },
        ];
      }),
    );
    const { user, input } = await openUpload();
    await user.upload(input(), [file(), file('handbook.DoCx')]);
    const title = await screen.findByRole('textbox', { name: 'Title for guide.PDF' });
    expect(names).toEqual(['guide.PDF', 'handbook.DoCx']);
    expect(screen.queryByRole('textbox', { name: 'Title for ghost.pdf' })).not.toBeInTheDocument();
    expect(title).toHaveValue('guide');
    const table = screen.getByRole('table', { name: 'Documents to publish' });
    for (const name of [
      'File name',
      'Visibility',
      'Title',
      'Type',
      'Extracted text',
      'Words',
      'Result',
    ])
      expect(within(table).getByRole('columnheader', { name })).toBeInTheDocument();
    expect(within(table).getAllByText(preview.excerpt)).toHaveLength(2);
    expect(within(table).getAllByText(String(preview.wordCount))).toHaveLength(2);
    expect(within(table).getAllByText('Ready')).toHaveLength(2);
    await user.clear(title);
    await user.type(title, 'Edited title');
    await user.click(screen.getByRole('button', { name: 'Remove handbook.DoCx' }));
    expect(
      screen.queryByRole('textbox', { name: 'Title for handbook.DoCx' }),
    ).not.toBeInTheDocument();
    expect(title).toHaveValue('Edited title');
    server.use(
      http.post('*/api/v1/wiki/spaces/:spaceId/uploads/extract', () => problem(500, 'MSG06')),
    );
    await user.upload(input(), file('second.pdf'));
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    expect(title).toHaveValue('Edited title');
    server.use(getExtractWikiUploadsMockHandler([{ ...preview, fileName: 'second.pdf' }]));
    await user.upload(input(), file('second.pdf'));
    await screen.findByRole('textbox', { name: 'Title for second.pdf' });
    expect(title).toHaveValue('Edited title');
  });

  it('AC-004.21 disables Publish for unreadable, blank, overlong and removed rows', async () => {
    server.use(
      getExtractWikiUploadsMockHandler([
        { ...preview, result: 'UNREADABLE', wordCount: 0, excerpt: '' },
      ]),
    );
    const { user, input } = await openUpload();
    await user.upload(input(), file());
    expect(
      await screen.findByText(msg('MSG90', { file_name: preview.fileName })),
    ).toBeInTheDocument();
    const publish = screen.getByRole('button', { name: 'Publish' });
    expect(publish).toBeDisabled();
    await user.click(screen.getByRole('button', { name: 'Remove guide.PDF' }));
    server.use(getExtractWikiUploadsMockHandler([preview]));
    await user.upload(input(), file());
    const title = await screen.findByRole('textbox', { name: 'Title for guide.PDF' });
    expect(publish).toBeEnabled();
    await user.clear(title);
    await user.type(title, '   ');
    expect(publish).toBeDisabled();
    await user.clear(title);
    await user.paste('a'.repeat(201));
    expect(title).toHaveValue('a'.repeat(201));
    expect(publish).toBeDisabled();
    expect(
      await screen.findByText(msg('MSG02', { field_name: 'Title', max_length: 200 })),
    ).toBeInTheDocument();
    await user.clear(title);
    await user.paste('a'.repeat(200));
    expect(publish).toBeEnabled();
    await user.click(screen.getByRole('button', { name: 'Remove guide.PDF' }));
    expect(publish).toBeDisabled();
    expect(screen.getByText(msg('MSG04'))).toBeInTheDocument();
  });

  it('AC-007.11 AC-004.22 selects the suggested type per row, offers contract labels in order, publishes the edited metadata and originals once while locking edits, refreshes lists and returns to the target folder', async () => {
    let body: FormData | undefined;
    let complete: (() => void) | undefined;
    const pending = new Promise<void>((resolve) => {
      complete = resolve;
    });
    const submitted = vi.fn();
    server.use(
      getPublishWikiDocumentsMockHandler(async ({ request }) => {
        submitted();
        body = await request.formData();
        await pending;
        return [
          { documentId: crypto.randomUUID(), title: 'Edited title' },
          { documentId: crypto.randomUUID(), title: 'reference' },
        ];
      }),
    );
    const { user, router, queryClient } = await addReadyFile([
      preview,
      { ...preview, fileName: 'reference.pdf', title: 'reference', documentType: 'REFERENCE' },
    ]);
    const invalidate = vi.spyOn(queryClient, 'invalidateQueries');
    const guide = screen.getByRole('combobox', { name: 'Type for guide.PDF' });
    const reference = screen.getByRole('combobox', { name: 'Type for reference.pdf' });
    expect(guide.closest('.ant-select')).toHaveTextContent('Guide');
    expect(reference.closest('.ant-select')).toHaveTextContent('Reference');

    await user.click(guide);
    const options = await screen.findAllByRole('option');
    expect(options.map((option) => option.textContent)).toEqual([
      'Policy',
      'Runbook',
      'Guide',
      'FAQ',
      'Reference',
      'Spec',
      'Record',
      'Announcement',
      'Form',
      'Other',
    ]);
    await user.click(screen.getByRole('option', { name: 'Runbook' }));
    expect(guide.closest('.ant-select')).toHaveTextContent('Runbook');
    expect(reference.closest('.ant-select')).toHaveTextContent('Reference');

    const title = screen.getByRole('textbox', { name: 'Title for guide.PDF' });
    await user.clear(title);
    await user.paste('Edited title');
    await user.click(screen.getByRole('combobox', { name: 'Visibility for guide.PDF' }));
    await user.click(screen.getByRole('option', { name: 'Company-wide' }));
    expect(
      screen.getByRole('combobox', { name: 'Visibility for guide.PDF' }).closest('.ant-select'),
    ).toHaveTextContent('Company-wide');
    const publish = screen.getByRole('button', { name: 'Publish' });
    await user.dblClick(publish);
    await waitFor(() => expect(submitted).toHaveBeenCalledTimes(1));
    expect(title).toBeDisabled();
    expect(publish).toBeDisabled();
    expect(screen.getByRole('button', { name: 'Remove guide.PDF' })).toBeDisabled();
    await act(async () => {
      complete?.();
      await pending;
    });
    expect(await screen.findByText(msg('MSG95', { count: 2 }))).toBeInTheDocument();
    await waitFor(() => expect(router.state.location.pathname).toBe(paths.wikiHome));
    expect(new URLSearchParams(router.state.location.search).get('folder')).toBe(GUIDES);
    expect(submitted).toHaveBeenCalledTimes(1);
    expect(body?.get('metadata')).toBe(
      JSON.stringify({
        folderId: GUIDES,
        documents: [
          { title: 'Edited title', visibility: 'COMPANY_WIDE', documentType: 'RUNBOOK' },
          { title: 'reference', visibility: 'DEPARTMENT', documentType: 'REFERENCE' },
        ],
      }),
    );
    const originals = body?.getAll('files') ?? [];
    expect(originals).toHaveLength(2);
    const [original] = originals;
    expect(original).toBeInstanceOf(File);
    if (original instanceof File) expect(await original.text()).toContain('%PDF-1.7');
    for (const queryKey of [
      getListWikiDocumentsQueryKey(IT),
      getListCompanyWideDocumentsQueryKey(),
      getSearchWikiDocumentsQueryKey(),
    ])
      expect(invalidate).toHaveBeenCalledWith({ queryKey });
  });

  it('AC-004.22 AC-007.11 keeps every row and shows MSG84, MSG01 and MSG02 on the affected title as "Title" (BUG-277), a Type error on its row, ignores unmatched field errors, and falls back to the message', async () => {
    const { user, router } = await addReadyFile([
      preview,
      { ...preview, fileName: 'second.pdf', title: 'Second title' },
    ]);
    // The loading icon of the previous publish can linger in the button's name.
    const attempt = async () => {
      const publish = screen.getByRole('button', { name: /Publish/ });
      await waitFor(() => expect(publish).toBeEnabled());
      await user.click(publish);
    };
    const title = screen.getByRole('textbox', { name: 'Title for guide.PDF' });
    const second = screen.getByRole('textbox', { name: 'Title for second.pdf' }).closest('tr');
    const row = title.closest('tr');
    expect(row).not.toBeNull();
    expect(second).not.toBeNull();
    if (!row || !second) return;
    for (const code of ['MSG84', 'MSG01', 'MSG02'] as const) {
      server.use(
        http.post('*/api/v1/wiki/spaces/:spaceId/documents', () =>
          problem(code === 'MSG84' ? 409 : 400, code, {
            fieldErrors: [
              {
                field: 'documents[0].title',
                code,
                params: { field_name: 'documents[0].title', max_length: 200 },
              },
            ],
          }),
        ),
      );
      await attempt();
      expect(
        await within(row).findByText(msg(code, { field_name: 'Title', max_length: 200 })),
      ).toBeInTheDocument();
      expect(title).toHaveValue('guide');
      expect(screen.getByRole('textbox', { name: 'Title for second.pdf' })).toHaveValue(
        'Second title',
      );
      expect(router.state.location.pathname).toBe(paths.wikiUpload);
    }
    server.use(
      http.post('*/api/v1/wiki/spaces/:spaceId/documents', () =>
        problem(400, 'MSG01', {
          fieldErrors: [
            { field: 'documents[1].documentType', code: 'MSG01' },
            { field: 'documents[9].title', code: 'MSG84' },
          ],
        }),
      ),
    );
    await attempt();
    expect(
      await within(second).findByText(msg('MSG01', { field_name: 'Type' })),
    ).toBeInTheDocument();
    expect(screen.queryByText(msg('MSG84', { field_name: 'Title' }))).not.toBeInTheDocument();
    server.use(
      http.post('*/api/v1/wiki/spaces/:spaceId/documents', () =>
        problem(400, 'MSG06', { fieldErrors: [{ field: 'files', code: 'MSG06' }] }),
      ),
    );
    await attempt();
    expect((await screen.findAllByText(msg('MSG06'))).length).toBeGreaterThan(0);
    expect(screen.queryByText(msg('MSG01', { field_name: 'Type' }))).not.toBeInTheDocument();
  });

  it('AC-004.20 AC-004.22 wraps MSG84 and MSG90 in their cells instead of cutting them off (BUG-604)', async () => {
    const { user } = await addReadyFile([
      preview,
      { ...preview, fileName: 'scan.pdf', result: 'UNREADABLE', excerpt: '', wordCount: 0 },
    ]);
    const ellipsis = 'ant-table-cell-ellipsis';
    const unreadable = screen.getByText(msg('MSG90', { file_name: 'scan.pdf' }));
    expect(unreadable.closest('td')).not.toHaveClass(ellipsis);
    expect(screen.getByText(preview.excerpt).closest('td')).toHaveClass(ellipsis);

    const publish = screen.getByRole('button', { name: 'Publish' });
    expect(publish).toBeDisabled();
    await user.click(screen.getByRole('button', { name: 'Remove scan.pdf' }));
    server.use(
      http.post('*/api/v1/wiki/spaces/:spaceId/documents', () =>
        problem(409, 'MSG84', {
          fieldErrors: [{ field: 'documents[0].title', code: 'MSG84' }],
        }),
      ),
    );
    await user.click(publish);
    expect((await screen.findByText(msg('MSG84'))).closest('td')).not.toHaveClass(ellipsis);
  });
});

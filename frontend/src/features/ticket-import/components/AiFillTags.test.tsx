import { QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, renderHook, screen, waitFor, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import {
  createQueryClient,
  getImportPreview,
  startImportPreviewAiFill,
  type ImportPreviewRowResponse,
} from '@/shared/api';
import { renderApp } from '@/test/render';
import { useImportPreviewRow } from '../hooks/useImportPreview';
import { seedJiraPreview } from '../mocks/handlers';
import { AiFillTags, AiFindings } from './AiFillTags';

const NOT_CHECKED = 'AI could not check this text; only the patterns were checked.';

describe('AiFillTags', () => {
  it('AC-019.5 shows AI drafted and Not opened until the row is opened', () => {
    const { rerender } = render(<AiFillTags row={{ aiDrafted: true, opened: false }} />);
    expect(screen.getByText('AI drafted')).toBeInTheDocument();
    expect(screen.getByText('Not opened')).toBeInTheDocument();

    rerender(<AiFillTags row={{ aiDrafted: true, opened: true }} />);
    expect(screen.getByText('AI drafted')).toBeInTheDocument();
    expect(screen.queryByText('Not opened')).toBeNull();
  });

  it.each([
    ['DRAFTING', 'Drafting…'],
    ['FAILED', 'AI could not draft'],
  ] as const)('AC-019.5 shows a %s row as "%s"', (aiFillStatus, label) => {
    render(<AiFillTags row={{ aiFillStatus, aiDrafted: false, opened: false }} />);
    expect(screen.getByText(label)).toBeInTheDocument();
    expect(screen.queryByText('Not opened')).toBeNull();
  });

  it('AC-019.5 shows the warning icon with the number of findings', () => {
    render(<AiFillTags row={{ aiDrafted: true, opened: true, findingCount: 2 }} />);
    expect(
      screen.getByRole('img', { name: 'Possible sensitive data' }).parentElement,
    ).toHaveTextContent('2');
  });

  it('AC-019.5 shows nothing on a row AI fill did not touch', () => {
    const { container } = render(
      <AiFillTags row={{ aiFillStatus: null, aiDrafted: false, opened: false, findingCount: 0 }} />,
    );
    expect(container).toBeEmptyDOMElement();
  });
});

describe('AiFindings', () => {
  it('AC-019.6 names the kind and the section of each finding', () => {
    render(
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
  });

  it('AC-019.6 says when AI could not check the draft, also without a finding', () => {
    render(<AiFindings row={{ aiDrafted: true, aiChecked: false, findings: [] }} />);
    expect(screen.getByText(NOT_CHECKED)).toBeVisible();
  });

  it.each([
    ['a checked draft without findings', { aiDrafted: true, aiChecked: true, findings: [] }],
    ['a row AI did not draft', { aiDrafted: false, aiChecked: null, findings: [] }],
  ])('AC-019.6 shows nothing for %s', (_, row) => {
    const { container } = render(<AiFindings row={row} />);
    expect(container).toBeEmptyDOMElement();
  });
});

describe('AI drafts on the Import Preview', () => {
  beforeAll(async () => {
    await import('../pages/ImportPreviewPage');
  });

  beforeEach(() => seedJiraPreview());

  async function openPreview() {
    renderApp('/import/preview?previewId=1', { role: 'PROJECT_MANAGER' });
    await screen.findByLabelText('Select row 1', undefined, { timeout: 5000 });
  }

  function rowOf(rowNo: number): HTMLElement {
    const row = screen.getByLabelText(`Select row ${rowNo}`).closest('tr');
    if (!row) throw new Error(`no row ${rowNo}`);
    return row;
  }

  async function openRow(rowNo: number) {
    fireEvent.click(within(rowOf(rowNo)).getByRole('button', { name: 'Preview' }));
    return screen.findByRole('dialog', { name: 'Import Ticket Preview' });
  }

  /** The mock AI drafts one row per read of the Summary. */
  async function draftAllRows() {
    await startImportPreviewAiFill(1);
    for (let i = 0; i < 3; i += 1) await getImportPreview(1);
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

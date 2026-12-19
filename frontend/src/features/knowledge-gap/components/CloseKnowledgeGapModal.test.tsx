import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import {
  getGetKnowledgeGapQueryKey,
  getListKnowledgeGapsQueryKey,
  SolutionScope,
  TicketSearchResultStatus,
  WikiDocumentSummaryVisibility,
  WikiDocumentType,
  WikiIndexStatus,
  type CloseKnowledgeGapRequest,
  type KnowledgeGapDetail,
  type TicketSearchResult,
  type WikiDocumentSummary,
} from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { SESSION_QUERY_KEY, setDevUser } from '@/shared/auth';
import { msg } from '@/shared/messages';
import { renderWithProviders } from '@/test/render';
import { GAP_IDS, LINK_IDS } from '../mocks/data';
import { knowledgeGapStore } from '../mocks/state';
import { CloseKnowledgeGapModal } from './CloseKnowledgeGapModal';

const COMPANY_SOLUTION_LABEL = 'VPN disconnects every 10 minutes on home Wi-Fi (ITSUP)';
const COMPANY_WIKI_LABEL = 'VPN connection guide (IT Space)';

type User = ReturnType<typeof userEvent.setup>;
type Respond = () => Response | undefined;

function seededGap(id: string): KnowledgeGapDetail {
  const gap = knowledgeGapStore.gaps.find((item) => item.id === id);
  if (!gap) throw new Error(`Missing seeded Knowledge gap ${id}`);
  return gap;
}

function recordRequests(match: (url: URL) => string | null): (string | null)[] {
  const recorded: (string | null)[] = [];
  const onRequest = ({ request }: { request: Request }) => {
    const url = new URL(request.url);
    const entry = match(url);
    if (entry !== null) recorded.push(entry);
  };
  server.events.on('request:start', onRequest);
  onTestFinished(() => {
    server.events.removeListener('request:start', onRequest);
  });
  return recorded;
}

/** Answers every close request with `respond()`, counting the requests; `undefined` keeps the seeded handler. */
function recordCloseRequests() {
  const state: { bodies: CloseKnowledgeGapRequest[]; respond: Respond } = {
    bodies: [],
    respond: () => undefined,
  };
  server.use(
    http.post('*/api/v1/knowledge-gaps/:gapId/close', async ({ request }) => {
      state.bodies.push((await request.clone().json()) as CloseKnowledgeGapRequest);
      return state.respond();
    }),
  );
  return state;
}

// A popup that is closing in jsdom keeps pointer-events: none, so an option is chosen with a plain click event.
async function chooseOption(select: HTMLElement, label: string) {
  await waitFor(() => {
    const popup = document
      .querySelector(`[id^="${select.id}_list"]`)
      ?.closest('.ant-select-dropdown');
    expect(popup).not.toBeNull();
    expect(popup).not.toHaveClass('ant-select-dropdown-hidden');
    expect(popup).not.toHaveClass('ant-select-dropdown-empty');
  });
  fireEvent.click(await screen.findByText(label));
}

async function search(user: User, select: HTMLElement, text: string) {
  await user.click(select);
  await user.type(select, text);
}

async function pickSolution(user: User, dialog: HTMLElement) {
  const select = await within(dialog).findByRole('combobox', { name: 'Solution' });
  await search(user, select, 'vpn');
  await chooseOption(select, COMPANY_SOLUTION_LABEL);
}

async function pasteLink(user: User, dialog: HTMLElement, link: string) {
  const input = within(dialog).getByRole('textbox', { name: 'Paste a link' });
  await user.clear(input);
  await user.paste(link);
  await user.tab();
  return input;
}

function clearSelection(dialog: HTMLElement) {
  const icon = dialog.querySelector('.ant-select-clear');
  if (!icon) throw new Error('Missing clear icon of the Select');
  fireEvent.click(icon);
}

// antd closes a search Select's popup once it has no options (notFoundContent is null), but its leave
// motion never ends in jsdom, so the closing popup keeps the old option nodes. Check what the user sees
// instead: the combobox is collapsed and the popup it owns renders no options.
async function expectSearchResultsCleared(combobox: HTMLElement) {
  await waitFor(() => expect(combobox).toHaveAttribute('aria-expanded', 'false'));
  const popup = document
    .querySelector(`[id^="${combobox.id}_list"]`)
    ?.closest('.ant-select-dropdown');
  expect(popup).toHaveClass('ant-select-dropdown-empty');
}

function ticket(title: string, projectName: string): TicketSearchResult {
  return {
    ticketId: LINK_IDS.companySolution,
    title,
    project: { projectId: '00000000-0000-4000-8000-000000000101', name: projectName },
    department: { departmentId: '00000000-0000-4000-8000-0000000000d1', name: 'IT' },
    status: TicketSearchResultStatus.PUBLISHED,
    solutionScope: SolutionScope.COMPANY,
    excerpt: '',
    helpfulRate: null,
    ratingCount: 0,
    resolvedAt: null,
  };
}

function wikiDocument(title: string, spaceName: string): WikiDocumentSummary {
  return {
    documentId: LINK_IDS.companyWiki,
    title,
    spaceId: '00000000-0000-4000-8000-0000000000a1',
    spaceName,
    folderId: null,
    folderName: null,
    visibility: WikiDocumentSummaryVisibility.COMPANY_WIDE,
    documentType: WikiDocumentType.GUIDE,
    owner: 'Lê Thu Hương',
    updatedAt: '2026-12-01T10:00:00Z',
    indexStatus: WikiIndexStatus.INDEXED,
    source: 'UPLOAD',
    sourceUrl: null,
    notAtSource: false,
  };
}

describe('CloseKnowledgeGapModal', () => {
  it('AC-010.6 lets a PM search Published Solutions with a debounce, keeps the chosen one while the search changes, clears it, closes once, shows MSG05, invalidates list and detail, and closes on Cancel', async () => {
    const user = userEvent.setup();
    const gap = seededGap(GAP_IDS.itUnassigned);
    const solutionRequests = recordRequests((url) =>
      url.pathname.endsWith('/search/tickets')
        ? `${url.searchParams.get('q')}|${url.searchParams.get('status')}`
        : null,
    );
    const close = recordCloseRequests();

    const onClose = vi.fn();
    const { queryClient } = renderWithProviders(
      <CloseKnowledgeGapModal gap={gap} isOpen onClose={onClose} />,
      { role: 'PROJECT_MANAGER' },
    );
    const invalidateSpy = vi.spyOn(queryClient, 'invalidateQueries');

    const dialog = await screen.findByRole('dialog', { name: 'Close' });
    const saveButton = within(dialog).getByRole('button', { name: 'Save' });
    expect(saveButton).toBeDisabled();

    // Rapid typing sends one debounced request; emptying the search clears the old results.
    const select = await within(dialog).findByRole('combobox', { name: 'Solution' });
    await search(user, select, 'vpn');
    expect(await screen.findByText(COMPANY_SOLUTION_LABEL)).toBeInTheDocument();
    expect(solutionRequests).toEqual(['vpn|PUBLISHED']);
    await user.clear(select);
    await expectSearchResultsCleared(select);

    await search(user, select, 'vpn');
    await chooseOption(select, COMPANY_SOLUTION_LABEL);
    await waitFor(() => expect(saveButton).toBeEnabled());

    // The chosen Solution stays an option while a later search does not return it.
    await search(user, select, 'zzz');
    await waitFor(() => expect(solutionRequests).toContain('zzz|PUBLISHED'));
    await waitFor(() => expect(screen.getAllByRole('option')).toHaveLength(1));
    expect(screen.getByRole('option', { name: COMPANY_SOLUTION_LABEL })).toBeInTheDocument();
    await user.tab();

    // Clearing the selection disables Save again.
    clearSelection(dialog);
    await waitFor(() => expect(saveButton).toBeDisabled());

    await search(user, select, 'vpn');
    await chooseOption(select, COMPANY_SOLUTION_LABEL);
    await user.click(saveButton);

    await waitFor(() => expect(onClose).toHaveBeenCalledTimes(1));
    expect(close.bodies).toEqual([{ linkType: 'SOLUTION', linkId: LINK_IDS.companySolution }]);
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: getListKnowledgeGapsQueryKey() });
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: getGetKnowledgeGapQueryKey(gap.id) });

    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    expect(onClose).toHaveBeenCalledTimes(2);
  });

  it('AC-010.6 lets a Ticket Resolver search Wiki pages with a debounce, keeps the chosen one while the search changes, clears it, and closes with a Wiki page link', async () => {
    const user = userEvent.setup();
    const wikiRequests = recordRequests((url) =>
      url.pathname.endsWith('/wiki/documents/search') ? url.searchParams.get('q') : null,
    );
    const close = recordCloseRequests();

    const onClose = vi.fn();
    renderWithProviders(
      <CloseKnowledgeGapModal gap={seededGap(GAP_IDS.itOverdue)} isOpen onClose={onClose} />,
      { role: 'TICKET_RESOLVER' },
    );

    const dialog = await screen.findByRole('dialog', { name: 'Close' });
    await within(dialog).findByRole('tab', { name: 'Solution' });
    await user.click(within(dialog).getByRole('tab', { name: 'Wiki page' }));

    const select = await within(dialog).findByRole('combobox', { name: 'Wiki page' });
    const saveButton = within(dialog).getByRole('button', { name: 'Save' });
    expect(saveButton).toBeDisabled();

    await search(user, select, 'vpn');
    expect(await screen.findByText(COMPANY_WIKI_LABEL)).toBeInTheDocument();
    expect(wikiRequests).toEqual(['vpn']);

    // Emptying or blanking the search clears the results without a new request.
    await user.clear(select);
    await user.type(select, '   ');
    await expectSearchResultsCleared(select);
    expect(wikiRequests).toEqual(['vpn']);

    await user.clear(select);
    await user.type(select, 'vpn');
    await chooseOption(select, COMPANY_WIKI_LABEL);
    await waitFor(() => expect(saveButton).toBeEnabled());

    await search(user, select, 'zzz');
    await waitFor(() => expect(wikiRequests).toContain('zzz'));
    await waitFor(() => expect(screen.getAllByRole('option')).toHaveLength(1));
    expect(screen.getByRole('option', { name: COMPANY_WIKI_LABEL })).toBeInTheDocument();
    await user.tab();

    clearSelection(dialog);
    await waitFor(() => expect(saveButton).toBeDisabled());

    await search(user, select, 'vpn');
    await chooseOption(select, COMPANY_WIKI_LABEL);
    await user.click(saveButton);

    await waitFor(() => expect(onClose).toHaveBeenCalledTimes(1));
    expect(close.bodies).toEqual([{ linkType: 'WIKI_PAGE', linkId: LINK_IDS.companyWiki }]);
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
  });

  it('AC-010.6 hides Solution search from a KM without PM/TR, never calls searchTickets, rejects unrecognised pasted links with MSG_NEW_KG_3, and closes with a pasted Solution or Wiki link', async () => {
    const user = userEvent.setup();
    const solutionRequests = recordRequests((url) =>
      url.pathname.endsWith('/search/tickets') ? 'search' : null,
    );
    const close = recordCloseRequests();
    // The seeded handler would refuse the second and third close of the same topic (409).
    close.respond = () => HttpResponse.json(seededGap(GAP_IDS.noDepartment));

    const onClose = vi.fn();
    const { queryClient } = renderWithProviders(
      <CloseKnowledgeGapModal gap={seededGap(GAP_IDS.noDepartment)} isOpen onClose={onClose} />,
      { role: 'KNOWLEDGE_MANAGER' },
    );

    const dialog = await screen.findByRole('dialog', { name: 'Close' });
    await waitFor(() => expect(queryClient.getQueryData(SESSION_QUERY_KEY)).toBeTruthy());
    expect(within(dialog).queryByRole('tab', { name: 'Solution' })).not.toBeInTheDocument();
    expect(within(dialog).getByRole('tab', { name: 'Wiki page' })).toBeInTheDocument();

    await user.click(within(dialog).getByRole('tab', { name: 'Paste a link' }));
    const saveButton = within(dialog).getByRole('button', { name: 'Save' });
    expect(saveButton).toBeDisabled();

    // A blank link is required.
    await pasteLink(user, dialog, '   ');
    expect(
      await within(dialog).findByText(msg('MSG01', { field_name: 'Paste a link' })),
    ).toBeInTheDocument();
    expect(saveButton).toBeDisabled();

    const origin = window.location.origin;
    for (const link of [
      `https://evil.example/tickets/${LINK_IDS.companySolution}`,
      `//evil.example/tickets/${LINK_IDS.companySolution}`,
      '/\\evil.example/tickets/x',
      '/\\[',
      'javascript:alert(1)',
      `ftp://evil.example/tickets/${LINK_IDS.companySolution}`,
      'not a link',
      `${origin}/tickets/not-a-uuid`,
      `/tickets/${LINK_IDS.companySolution}/x`,
      `/wiki/${LINK_IDS.companyWiki}`,
    ]) {
      await pasteLink(user, dialog, link);
      expect(await within(dialog).findByText(msg('MSG_NEW_KG_3')), link).toBeInTheDocument();
      expect(saveButton, link).toBeDisabled();
    }
    fireEvent.click(saveButton);
    expect(close.bodies).toHaveLength(0);
    expect(onClose).not.toHaveBeenCalled();

    // A same-origin absolute Solution URL, a relative Wiki path and an absolute Wiki URL are accepted.
    const accepted: [string, CloseKnowledgeGapRequest][] = [
      [
        `${origin}/tickets/${LINK_IDS.companySolution}`,
        { linkType: 'SOLUTION', linkId: LINK_IDS.companySolution },
      ],
      [
        `/wiki/documents/${LINK_IDS.companyWiki}`,
        { linkType: 'WIKI_PAGE', linkId: LINK_IDS.companyWiki },
      ],
      [
        `${origin}/wiki/documents/${LINK_IDS.companyWiki}`,
        { linkType: 'WIKI_PAGE', linkId: LINK_IDS.companyWiki },
      ],
    ];
    for (const [index, [link, body]] of accepted.entries()) {
      if (index > 0) await user.click(within(dialog).getByRole('tab', { name: 'Paste a link' }));
      await pasteLink(user, dialog, link);
      expect(saveButton, link).toBeEnabled();
      await user.click(saveButton);
      await waitFor(() => expect(close.bodies, link).toHaveLength(index + 1));
      await waitFor(() => expect(onClose).toHaveBeenCalledTimes(index + 1));
      expect(close.bodies.at(-1)).toEqual(body);
      await waitFor(() =>
        expect(within(dialog).queryByRole('textbox', { name: 'Paste a link' })).toBeNull(),
      );
    }
    expect(solutionRequests).toHaveLength(0);
  });

  it('AC-010.6 disables Save while pending and sends only one request on duplicate clicks, submits and closes', async () => {
    const user = userEvent.setup();
    let calls = 0;
    let release = () => {};
    const pending = new Promise<void>((resolve) => {
      release = resolve;
    });
    server.use(
      http.post('*/api/v1/knowledge-gaps/:gapId/close', async () => {
        calls += 1;
        await pending;
        return undefined;
      }),
    );

    const onClose = vi.fn();
    renderWithProviders(
      <CloseKnowledgeGapModal gap={seededGap(GAP_IDS.itUnassigned)} isOpen onClose={onClose} />,
      { role: 'PROJECT_MANAGER' },
    );

    const dialog = await screen.findByRole('dialog', { name: 'Close' });
    await pickSolution(user, dialog);

    const saveButton = within(dialog).getByRole('button', { name: 'Save' });
    await user.click(saveButton);

    await waitFor(() => expect(saveButton).toBeDisabled());
    expect(saveButton).toHaveAttribute('aria-busy', 'true');
    fireEvent.click(saveButton);
    const form = document.querySelector('form');
    if (!form) throw new Error('Missing form of the dialog');
    fireEvent.submit(form);
    fireEvent.keyDown(dialog, { key: 'Escape', keyCode: 27 });
    expect(onClose).not.toHaveBeenCalled();

    release();
    await waitFor(() => expect(onClose).toHaveBeenCalledTimes(1));
    expect(calls).toBe(1);
  });

  it('AC-010.7 shows the catalog message of every server error on each tab and keeps the chosen link (Edge 36)', async () => {
    const user = userEvent.setup();
    const close = recordCloseRequests();
    const onClose = vi.fn();
    renderWithProviders(
      <CloseKnowledgeGapModal gap={seededGap(GAP_IDS.itClosed)} isOpen onClose={onClose} />,
      { role: 'PROJECT_MANAGER' },
    );

    const dialog = await screen.findByRole('dialog', { name: 'Close' });
    const saveButton = within(dialog).getByRole('button', { name: 'Save' });
    const submitWith = async (response?: Respond) => {
      if (response) close.respond = response;
      await waitFor(() => expect(saveButton).toBeEnabled());
      await user.click(saveButton);
      await waitFor(() => expect(saveButton).toBeEnabled());
    };
    const fieldError = () =>
      problem(400, 'MSG01', {
        fieldErrors: [{ field: 'linkId', code: 'MSG01', params: { field_name: 'Link' } }],
      });

    // Solution tab. The seeded handler refuses an already closed topic (409 MSG_NEW_KG_2).
    await pickSolution(user, dialog);
    await submitWith();
    expect(await screen.findByText(msg('MSG_NEW_KG_2'))).toBeInTheDocument();
    expect(close.bodies).toHaveLength(1);

    await submitWith(fieldError);
    expect(
      await within(dialog).findByText(msg('MSG01', { field_name: 'Link' })),
    ).toBeInTheDocument();
    await submitWith(() => problem(400, 'MSG_NEW_KG_3'));
    expect(await within(dialog).findByText(msg('MSG_NEW_KG_3'))).toBeInTheDocument();
    for (const [status, code] of [
      [403, 'MSG08'],
      [404, 'MSG04'],
      [500, 'MSG06'],
    ] as const) {
      await submitWith(() => problem(status, code));
      expect(await screen.findByText(msg(code))).toBeInTheDocument();
    }
    expect(close.bodies).toHaveLength(6);
    expect(within(dialog).getByText(COMPANY_SOLUTION_LABEL)).toBeInTheDocument();

    // Wiki page tab.
    await user.click(within(dialog).getByRole('tab', { name: 'Wiki page' }));
    const wikiSelect = await within(dialog).findByRole('combobox', { name: 'Wiki page' });
    await search(user, wikiSelect, 'vpn');
    await chooseOption(wikiSelect, COMPANY_WIKI_LABEL);
    await submitWith(fieldError);
    expect(
      await within(dialog).findByText(msg('MSG01', { field_name: 'Link' })),
    ).toBeInTheDocument();
    expect(within(dialog).getByText(COMPANY_WIKI_LABEL)).toBeInTheDocument();

    // Paste a link tab.
    await user.click(within(dialog).getByRole('tab', { name: 'Paste a link' }));
    const unknownLink = `/tickets/${LINK_IDS.unknown}`;
    const input = await pasteLink(user, dialog, unknownLink);
    await submitWith(() => problem(400, 'MSG_NEW_KG_3'));
    expect(await within(dialog).findByText(msg('MSG_NEW_KG_3'))).toBeInTheDocument();
    expect(input).toHaveValue(unknownLink);
    expect(onClose).not.toHaveBeenCalled();

    // A 401 is left to the session handler (the MSG07 dialog): the dialog shows no message of its own.
    await submitWith(() => problem(401, 'MSG07'));
    await waitFor(() => expect(screen.getAllByText(msg('MSG07')).length).toBeGreaterThan(0));
    expect(close.bodies).toHaveLength(9);
    expect(onClose).not.toHaveBeenCalled();
  });

  it('AC-010.7 shows MSG06 with Try again when searching Solutions or Wiki pages fails, recovers on retry, labels results without a Project or Space by the title, and falls back to the Wiki tab when the Solution tab disappears', async () => {
    const user = userEvent.setup();
    let solutionsFail = true;
    let wikiFails = true;
    server.use(
      http.get('*/api/v1/search/tickets', () =>
        solutionsFail
          ? problem(500, 'MSG06')
          : HttpResponse.json({
              content: [ticket('Solution without a Project', '')],
              page: { size: 20, number: 0, totalElements: 1, totalPages: 1 },
            }),
      ),
      http.get('*/api/v1/wiki/documents/search', () =>
        wikiFails
          ? problem(500, 'MSG06')
          : HttpResponse.json([wikiDocument('Wiki page without a Space', '')]),
      ),
    );

    const { queryClient } = renderWithProviders(
      <CloseKnowledgeGapModal gap={seededGap(GAP_IDS.itUnassigned)} isOpen onClose={vi.fn()} />,
      { role: 'PROJECT_MANAGER' },
    );

    const dialog = await screen.findByRole('dialog', { name: 'Close' });
    const solutionSelect = await within(dialog).findByRole('combobox', { name: 'Solution' });
    await search(user, solutionSelect, 'vpn');
    const solutionAlert = await within(dialog).findByRole('alert');
    expect(solutionAlert).toHaveTextContent(msg('MSG06'));
    solutionsFail = false;
    await user.click(within(solutionAlert).getByRole('button', { name: 'Try again' }));
    await waitFor(() => expect(within(dialog).queryByRole('alert')).not.toBeInTheDocument());
    await user.click(solutionSelect);
    expect(await screen.findByText('Solution without a Project')).toBeInTheDocument();

    await user.click(within(dialog).getByRole('tab', { name: 'Wiki page' }));
    const wikiSelect = await within(dialog).findByRole('combobox', { name: 'Wiki page' });
    await search(user, wikiSelect, 'vpn');
    const wikiAlert = await within(dialog).findByRole('alert');
    expect(wikiAlert).toHaveTextContent(msg('MSG06'));
    wikiFails = false;
    await user.click(within(wikiAlert).getByRole('button', { name: 'Try again' }));
    await waitFor(() => expect(within(dialog).queryByRole('alert')).not.toBeInTheDocument());
    await user.click(wikiSelect);
    expect(await screen.findByText('Wiki page without a Space')).toBeInTheDocument();

    // The user chose the Solution tab, then loses the roles that may search Solutions.
    await user.click(within(dialog).getByRole('tab', { name: 'Solution' }));
    expect(await within(dialog).findByRole('combobox', { name: 'Solution' })).toBeInTheDocument();
    setDevUser('km');
    await queryClient.invalidateQueries({ queryKey: SESSION_QUERY_KEY });
    await waitFor(() =>
      expect(within(dialog).queryByRole('tab', { name: 'Solution' })).not.toBeInTheDocument(),
    );
    expect(await within(dialog).findByRole('combobox', { name: 'Wiki page' })).toBeInTheDocument();
  });
});

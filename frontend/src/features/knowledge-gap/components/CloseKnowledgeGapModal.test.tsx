import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http } from 'msw';
import { server } from '@/mocks/server';
import {
  getGetKnowledgeGapQueryKey,
  getListKnowledgeGapsQueryKey,
  type CloseKnowledgeGapRequest,
  type KnowledgeGapDetail,
} from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { SESSION_QUERY_KEY } from '@/shared/auth';
import { msg } from '@/shared/messages';
import { renderWithProviders } from '@/test/render';
import { GAP_IDS, LINK_IDS } from '../mocks/data';
import { knowledgeGapStore } from '../mocks/state';
import { CloseKnowledgeGapModal } from './CloseKnowledgeGapModal';

const COMPANY_SOLUTION_LABEL = 'VPN disconnects every 10 minutes on home Wi-Fi (ITSUP)';
const COMPANY_WIKI_LABEL = 'VPN connection guide (IT Space)';

function seededGap(id: string): KnowledgeGapDetail {
  const gap = knowledgeGapStore.gaps.find((item) => item.id === id);
  if (!gap) throw new Error(`Missing seeded Knowledge gap ${id}`);
  return gap;
}

async function pickCompanySolution(user: ReturnType<typeof userEvent.setup>, dialog: HTMLElement) {
  const solutionSelect = await within(dialog).findByRole('combobox', { name: 'Solution' });
  await user.click(solutionSelect);
  await user.type(solutionSelect, 'vpn');
  await user.click(await screen.findByText(COMPANY_SOLUTION_LABEL));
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

describe('CloseKnowledgeGapModal', () => {
  it('AC-010.6 lets a PM search Published Solutions, close once, show MSG05 and invalidate list and detail', async () => {
    const user = userEvent.setup();
    const gap = seededGap(GAP_IDS.itUnassigned);
    const searchParams: { q: string | null; status: string | null }[] = [];
    const submittedBodies: CloseKnowledgeGapRequest[] = [];
    const onRequest = ({ request }: { request: Request }) => {
      const url = new URL(request.url);
      if (url.pathname.endsWith('/search/tickets')) {
        searchParams.push({
          q: url.searchParams.get('q'),
          status: url.searchParams.get('status'),
        });
      }
    };
    server.events.on('request:start', onRequest);
    onTestFinished(() => {
      server.events.removeListener('request:start', onRequest);
    });
    server.use(
      http.post('*/api/v1/knowledge-gaps/:gapId/close', async ({ request }) => {
        submittedBodies.push((await request.clone().json()) as CloseKnowledgeGapRequest);
        return undefined;
      }),
    );

    const onClose = vi.fn();
    const { queryClient } = renderWithProviders(
      <CloseKnowledgeGapModal gap={gap} isOpen onClose={onClose} />,
      { role: 'PROJECT_MANAGER' },
    );
    const invalidateSpy = vi.spyOn(queryClient, 'invalidateQueries');

    const dialog = await screen.findByRole('dialog', { name: 'Close' });
    expect(within(dialog).getByRole('button', { name: 'Save' })).toBeDisabled();

    await pickCompanySolution(user, dialog);
    expect(searchParams).toContainEqual({ q: 'vpn', status: 'PUBLISHED' });

    const saveButton = within(dialog).getByRole('button', { name: 'Save' });
    expect(saveButton).toBeEnabled();
    await user.click(saveButton);

    await waitFor(() => expect(onClose).toHaveBeenCalledTimes(1));
    expect(submittedBodies).toEqual([
      {
        linkType: 'SOLUTION',
        linkId: LINK_IDS.companySolution,
      },
    ]);
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: getListKnowledgeGapsQueryKey() });
    expect(invalidateSpy).toHaveBeenCalledWith({
      queryKey: getGetKnowledgeGapQueryKey(gap.id),
    });
  });

  it('AC-010.6 lets an assignee search Wiki pages and close with a Wiki page link', async () => {
    const user = userEvent.setup();
    const gap = seededGap(GAP_IDS.itOverdue);
    const wikiQueries: (string | null)[] = [];
    const submittedBodies: CloseKnowledgeGapRequest[] = [];
    const onRequest = ({ request }: { request: Request }) => {
      const url = new URL(request.url);
      if (url.pathname.endsWith('/wiki/documents/search')) {
        wikiQueries.push(url.searchParams.get('q'));
      }
    };
    server.events.on('request:start', onRequest);
    onTestFinished(() => {
      server.events.removeListener('request:start', onRequest);
    });
    server.use(
      http.post('*/api/v1/knowledge-gaps/:gapId/close', async ({ request }) => {
        submittedBodies.push((await request.clone().json()) as CloseKnowledgeGapRequest);
        return undefined;
      }),
    );

    const onClose = vi.fn();
    renderWithProviders(<CloseKnowledgeGapModal gap={gap} isOpen onClose={onClose} />, {
      role: 'TICKET_RESOLVER',
    });

    const dialog = await screen.findByRole('dialog', { name: 'Close' });
    await within(dialog).findByRole('tab', { name: 'Solution' });
    await user.click(within(dialog).getByRole('tab', { name: 'Wiki page' }));

    const wikiSelect = await within(dialog).findByRole('combobox', { name: 'Wiki page' });
    expect(within(dialog).getByRole('button', { name: 'Save' })).toBeDisabled();

    await user.click(wikiSelect);
    await user.type(wikiSelect, 'vpn');
    expect(await screen.findByText(COMPANY_WIKI_LABEL)).toBeInTheDocument();
    expect(wikiQueries).toContain('vpn');

    await user.click(screen.getByText(COMPANY_WIKI_LABEL));
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));

    await waitFor(() => expect(onClose).toHaveBeenCalledTimes(1));
    expect(submittedBodies).toEqual([
      {
        linkType: 'WIKI_PAGE',
        linkId: LINK_IDS.companyWiki,
      },
    ]);
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
  });

  it('AC-010.6 hides Solution search from a KM without PM/TR, never calls searchTickets, and closes by pasting a Solution link', async () => {
    const user = userEvent.setup();
    const gap = seededGap(GAP_IDS.noDepartment);
    let solutionSearchCalls = 0;
    const submittedBodies: CloseKnowledgeGapRequest[] = [];
    const onRequest = ({ request }: { request: Request }) => {
      if (new URL(request.url).pathname.endsWith('/search/tickets')) {
        solutionSearchCalls += 1;
      }
    };
    server.events.on('request:start', onRequest);
    onTestFinished(() => {
      server.events.removeListener('request:start', onRequest);
    });
    server.use(
      http.post('*/api/v1/knowledge-gaps/:gapId/close', async ({ request }) => {
        submittedBodies.push((await request.clone().json()) as CloseKnowledgeGapRequest);
        return undefined;
      }),
    );

    const onClose = vi.fn();
    const { queryClient } = renderWithProviders(
      <CloseKnowledgeGapModal gap={gap} isOpen onClose={onClose} />,
      { role: 'KNOWLEDGE_MANAGER' },
    );

    const dialog = await screen.findByRole('dialog', { name: 'Close' });
    await waitFor(() => expect(queryClient.getQueryData(SESSION_QUERY_KEY)).toBeTruthy());

    expect(within(dialog).queryByRole('tab', { name: 'Solution' })).not.toBeInTheDocument();
    expect(within(dialog).getByRole('tab', { name: 'Wiki page' })).toBeInTheDocument();
    expect(within(dialog).getByRole('tab', { name: 'Paste a link' })).toBeInTheDocument();

    await user.click(within(dialog).getByRole('tab', { name: 'Paste a link' }));
    const linkInput = within(dialog).getByRole('textbox', { name: 'Paste a link' });
    await user.click(linkInput);
    await user.paste(`${window.location.origin}/tickets/${LINK_IDS.companySolution}`);
    await user.tab();

    await user.click(within(dialog).getByRole('button', { name: 'Save' }));

    await waitFor(() => expect(onClose).toHaveBeenCalledTimes(1));
    expect(solutionSearchCalls).toBe(0);
    expect(submittedBodies).toEqual([
      {
        linkType: 'SOLUTION',
        linkId: LINK_IDS.companySolution,
      },
    ]);
  });

  it('AC-010.6 accepts a relative Wiki page path in Paste a link', async () => {
    const user = userEvent.setup();
    const gap = seededGap(GAP_IDS.noDepartment);
    const submittedBodies: CloseKnowledgeGapRequest[] = [];
    server.use(
      http.post('*/api/v1/knowledge-gaps/:gapId/close', async ({ request }) => {
        submittedBodies.push((await request.clone().json()) as CloseKnowledgeGapRequest);
        return undefined;
      }),
    );

    const onClose = vi.fn();
    renderWithProviders(<CloseKnowledgeGapModal gap={gap} isOpen onClose={onClose} />, {
      role: 'KNOWLEDGE_MANAGER',
    });

    const dialog = await screen.findByRole('dialog', { name: 'Close' });
    await user.click(within(dialog).getByRole('tab', { name: 'Paste a link' }));
    const linkInput = within(dialog).getByRole('textbox', { name: 'Paste a link' });
    await user.click(linkInput);
    await user.paste(`/wiki/documents/${LINK_IDS.companyWiki}`);
    await user.tab();

    await user.click(within(dialog).getByRole('button', { name: 'Save' }));

    await waitFor(() => expect(onClose).toHaveBeenCalledTimes(1));
    expect(submittedBodies).toEqual([
      {
        linkType: 'WIKI_PAGE',
        linkId: LINK_IDS.companyWiki,
      },
    ]);
  });

  it('AC-010.6 accepts a same-origin absolute URL in Paste a link', async () => {
    const user = userEvent.setup();
    const gap = seededGap(GAP_IDS.noDepartment);
    const submittedBodies: CloseKnowledgeGapRequest[] = [];
    server.use(
      http.post('*/api/v1/knowledge-gaps/:gapId/close', async ({ request }) => {
        submittedBodies.push((await request.clone().json()) as CloseKnowledgeGapRequest);
        return undefined;
      }),
    );

    const onClose = vi.fn();
    renderWithProviders(<CloseKnowledgeGapModal gap={gap} isOpen onClose={onClose} />, {
      role: 'KNOWLEDGE_MANAGER',
    });

    const dialog = await screen.findByRole('dialog', { name: 'Close' });
    await user.click(within(dialog).getByRole('tab', { name: 'Paste a link' }));
    const linkInput = within(dialog).getByRole('textbox', { name: 'Paste a link' });
    await user.click(linkInput);
    await user.paste(`${window.location.origin}/wiki/documents/${LINK_IDS.companyWiki}`);
    await user.tab();

    await user.click(within(dialog).getByRole('button', { name: 'Save' }));

    await waitFor(() => expect(onClose).toHaveBeenCalledTimes(1));
    expect(submittedBodies).toEqual([
      {
        linkType: 'WIKI_PAGE',
        linkId: LINK_IDS.companyWiki,
      },
    ]);
  });

  it('AC-010.6 blocks closing without a valid link and shows MSG_NEW_KG_3 for an unrecognised pasted link', async () => {
    const user = userEvent.setup();
    let calls = 0;
    server.use(
      http.post('*/api/v1/knowledge-gaps/:gapId/close', () => {
        calls += 1;
        return undefined;
      }),
    );

    const onClose = vi.fn();
    renderWithProviders(
      <CloseKnowledgeGapModal gap={seededGap(GAP_IDS.itUnassigned)} isOpen onClose={onClose} />,
      { role: 'PROJECT_MANAGER' },
    );

    const dialog = await screen.findByRole('dialog', { name: 'Close' });
    const saveButton = within(dialog).getByRole('button', { name: 'Save' });
    expect(saveButton).toBeDisabled();

    await user.click(within(dialog).getByRole('tab', { name: 'Paste a link' }));
    expect(saveButton).toBeDisabled();

    const linkInput = within(dialog).getByRole('textbox', { name: 'Paste a link' });
    await user.click(linkInput);
    await user.paste(`${window.location.origin}/tickets/not-a-uuid`);
    await user.tab();

    expect(await within(dialog).findByText(msg('MSG_NEW_KG_3'))).toBeInTheDocument();
    expect(saveButton).toBeDisabled();
    fireEvent.click(saveButton);
    expect(calls).toBe(0);
    expect(onClose).not.toHaveBeenCalled();
  });

  it.each([
    ['another host', `https://evil.example/tickets/${LINK_IDS.companySolution}`],
    ['a protocol-relative URL', `//evil.example/tickets/${LINK_IDS.companySolution}`],
    ['a javascript: URL', 'javascript:alert(1)'],
    ['an ftp: URL', `ftp://evil.example/tickets/${LINK_IDS.companySolution}`],
    ['an extra path segment', `/tickets/${LINK_IDS.companySolution}/x`],
    ['a wrong Wiki prefix', `/wiki/${LINK_IDS.companyWiki}`],
  ] as const)(
    'AC-010.6 rejects %s in Paste a link with MSG_NEW_KG_3 and sends no close request',
    async (_label, link) => {
      const user = userEvent.setup();
      let calls = 0;
      server.use(
        http.post('*/api/v1/knowledge-gaps/:gapId/close', () => {
          calls += 1;
          return undefined;
        }),
      );

      const onClose = vi.fn();
      renderWithProviders(
        <CloseKnowledgeGapModal gap={seededGap(GAP_IDS.noDepartment)} isOpen onClose={onClose} />,
        { role: 'KNOWLEDGE_MANAGER' },
      );

      const dialog = await screen.findByRole('dialog', { name: 'Close' });
      await user.click(within(dialog).getByRole('tab', { name: 'Paste a link' }));
      const linkInput = within(dialog).getByRole('textbox', { name: 'Paste a link' });
      await user.click(linkInput);
      await user.paste(link);
      await user.tab();

      expect(await within(dialog).findByText(msg('MSG_NEW_KG_3'))).toBeInTheDocument();
      const saveButton = within(dialog).getByRole('button', { name: 'Save' });
      expect(saveButton).toBeDisabled();
      fireEvent.click(saveButton);
      expect(calls).toBe(0);
      expect(onClose).not.toHaveBeenCalled();
    },
  );

  it('AC-010.6 debounces link searches and clears old results when emptied', async () => {
    const user = userEvent.setup();
    const solutionQueries: (string | null)[] = [];
    const wikiQueries: (string | null)[] = [];
    const onRequest = ({ request }: { request: Request }) => {
      const url = new URL(request.url);
      if (url.pathname.endsWith('/search/tickets')) {
        solutionQueries.push(url.searchParams.get('q'));
      }
      if (url.pathname.endsWith('/wiki/documents/search')) {
        wikiQueries.push(url.searchParams.get('q'));
      }
    };
    server.events.on('request:start', onRequest);
    onTestFinished(() => {
      server.events.removeListener('request:start', onRequest);
    });

    renderWithProviders(
      <CloseKnowledgeGapModal gap={seededGap(GAP_IDS.itUnassigned)} isOpen onClose={vi.fn()} />,
      { role: 'PROJECT_MANAGER' },
    );

    const dialog = await screen.findByRole('dialog', { name: 'Close' });
    const solutionSelect = await within(dialog).findByRole('combobox', { name: 'Solution' });
    await user.click(solutionSelect);
    await user.type(solutionSelect, 'vpn');
    expect(await screen.findByText(COMPANY_SOLUTION_LABEL)).toBeInTheDocument();
    expect(solutionQueries).toEqual(['vpn']);

    await user.clear(solutionSelect);
    await expectSearchResultsCleared(solutionSelect);

    await user.click(within(dialog).getByRole('tab', { name: 'Wiki page' }));
    const wikiSelect = await within(dialog).findByRole('combobox', { name: 'Wiki page' });
    await user.click(wikiSelect);
    await user.type(wikiSelect, 'vpn');
    expect(await screen.findByText(COMPANY_WIKI_LABEL)).toBeInTheDocument();
    expect(wikiQueries).toEqual(['vpn']);

    await user.clear(wikiSelect);
    await user.type(wikiSelect, '   ');
    await expectSearchResultsCleared(wikiSelect);
    expect(wikiQueries).toEqual(['vpn']);
  });

  it('AC-010.6 disables Save while pending and sends only one request on duplicate clicks', async () => {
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
    await pickCompanySolution(user, dialog);

    const saveButton = within(dialog).getByRole('button', { name: 'Save' });
    await user.click(saveButton);

    await waitFor(() => expect(saveButton).toBeDisabled());
    expect(saveButton).toHaveAttribute('aria-busy', 'true');
    fireEvent.click(saveButton);
    fireEvent.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    expect(onClose).not.toHaveBeenCalled();

    release();
    await waitFor(() => expect(onClose).toHaveBeenCalledTimes(1));
    expect(calls).toBe(1);
  });

  it('AC-010.7 shows MSG_NEW_KG_3 from the server and keeps the pasted link (Edge 36)', async () => {
    const user = userEvent.setup();
    const onClose = vi.fn();
    const unknownLink = `/tickets/${LINK_IDS.unknown}`;

    renderWithProviders(
      <CloseKnowledgeGapModal gap={seededGap(GAP_IDS.noDepartment)} isOpen onClose={onClose} />,
      { role: 'KNOWLEDGE_MANAGER' },
    );

    const dialog = await screen.findByRole('dialog', { name: 'Close' });
    await user.click(within(dialog).getByRole('tab', { name: 'Paste a link' }));
    const linkInput = within(dialog).getByRole('textbox', { name: 'Paste a link' });
    await user.click(linkInput);
    await user.paste(unknownLink);
    await user.tab();
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));

    expect(await within(dialog).findByText(msg('MSG_NEW_KG_3'))).toBeInTheDocument();
    expect(onClose).not.toHaveBeenCalled();
    expect(linkInput).toHaveValue(unknownLink);
  });

  it('AC-010.7 shows MSG_NEW_KG_2 when the topic is already closed and keeps the chosen link (Edge 36)', async () => {
    const user = userEvent.setup();
    const onClose = vi.fn();
    renderWithProviders(
      <CloseKnowledgeGapModal gap={seededGap(GAP_IDS.itClosed)} isOpen onClose={onClose} />,
      { role: 'PROJECT_MANAGER' },
    );

    const dialog = await screen.findByRole('dialog', { name: 'Close' });
    await pickCompanySolution(user, dialog);
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));

    expect(await screen.findByText(msg('MSG_NEW_KG_2'))).toBeInTheDocument();
    expect(onClose).not.toHaveBeenCalled();
    expect(within(dialog).getByText(COMPANY_SOLUTION_LABEL)).toBeInTheDocument();
  });

  it('AC-010.7 shows server MSG01, keeps the dialog open and sends one request', async () => {
    const user = userEvent.setup();
    let calls = 0;
    server.use(
      http.post('*/api/v1/knowledge-gaps/:gapId/close', () => {
        calls += 1;
        return problem(400, 'MSG01', {
          fieldErrors: [{ field: 'linkId', code: 'MSG01', params: { field_name: 'Link' } }],
        });
      }),
    );

    const onClose = vi.fn();
    renderWithProviders(
      <CloseKnowledgeGapModal gap={seededGap(GAP_IDS.itUnassigned)} isOpen onClose={onClose} />,
      { role: 'PROJECT_MANAGER' },
    );

    const dialog = await screen.findByRole('dialog', { name: 'Close' });
    await pickCompanySolution(user, dialog);
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));

    expect(
      await within(dialog).findByText(msg('MSG01', { field_name: 'Link' })),
    ).toBeInTheDocument();
    expect(calls).toBe(1);
    expect(screen.getByRole('dialog', { name: 'Close' })).toBeInTheDocument();
    expect(onClose).not.toHaveBeenCalled();
    expect(within(dialog).getByText(COMPANY_SOLUTION_LABEL)).toBeInTheDocument();
  });

  it('AC-010.7 shows server MSG_NEW_KG_3 on HTTP 400 and sends one request', async () => {
    const user = userEvent.setup();
    let calls = 0;
    server.use(
      http.post('*/api/v1/knowledge-gaps/:gapId/close', () => {
        calls += 1;
        return problem(400, 'MSG_NEW_KG_3');
      }),
    );

    const onClose = vi.fn();
    renderWithProviders(
      <CloseKnowledgeGapModal gap={seededGap(GAP_IDS.itUnassigned)} isOpen onClose={onClose} />,
      { role: 'PROJECT_MANAGER' },
    );

    const dialog = await screen.findByRole('dialog', { name: 'Close' });
    await pickCompanySolution(user, dialog);
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));

    expect(await within(dialog).findByText(msg('MSG_NEW_KG_3'))).toBeInTheDocument();
    expect(calls).toBe(1);
    expect(screen.getByRole('dialog', { name: 'Close' })).toBeInTheDocument();
    expect(onClose).not.toHaveBeenCalled();
    expect(within(dialog).getByText(COMPANY_SOLUTION_LABEL)).toBeInTheDocument();
  });

  it.each([
    { status: 403, code: 'MSG08' as const },
    { status: 404, code: 'MSG04' as const },
    { status: 409, code: 'MSG_NEW_KG_2' as const },
    { status: 500, code: 'MSG06' as const },
  ])(
    'AC-010.7 shows $code on HTTP $status, keeps the dialog open and sends one request (Edge 36)',
    async ({ status, code }) => {
      const user = userEvent.setup();
      let calls = 0;
      server.use(
        http.post('*/api/v1/knowledge-gaps/:gapId/close', () => {
          calls += 1;
          return problem(status, code);
        }),
      );

      const onClose = vi.fn();
      renderWithProviders(
        <CloseKnowledgeGapModal gap={seededGap(GAP_IDS.itUnassigned)} isOpen onClose={onClose} />,
        { role: 'PROJECT_MANAGER' },
      );

      const dialog = await screen.findByRole('dialog', { name: 'Close' });
      await pickCompanySolution(user, dialog);
      await user.click(within(dialog).getByRole('button', { name: 'Save' }));

      expect(await screen.findByText(msg(code))).toBeInTheDocument();
      expect(calls).toBe(1);
      expect(screen.getByRole('dialog', { name: 'Close' })).toBeInTheDocument();
      expect(onClose).not.toHaveBeenCalled();
      expect(within(dialog).getByText(COMPANY_SOLUTION_LABEL)).toBeInTheDocument();
    },
  );

  it('AC-010.7 shows MSG06 with Try again when searching Solutions fails and recovers on retry', async () => {
    const user = userEvent.setup();
    let fails = true;
    server.use(
      http.get('*/api/v1/search/tickets', () => (fails ? problem(500, 'MSG06') : undefined)),
    );

    renderWithProviders(
      <CloseKnowledgeGapModal gap={seededGap(GAP_IDS.itUnassigned)} isOpen onClose={vi.fn()} />,
      { role: 'PROJECT_MANAGER' },
    );

    const dialog = await screen.findByRole('dialog', { name: 'Close' });
    const solutionSelect = await within(dialog).findByRole('combobox', { name: 'Solution' });
    await user.click(solutionSelect);
    await user.type(solutionSelect, 'vpn');

    const alert = await within(dialog).findByRole('alert');
    expect(alert).toHaveTextContent(msg('MSG06'));

    fails = false;
    await user.click(within(alert).getByRole('button', { name: 'Try again' }));
    await waitFor(() => expect(within(dialog).queryByRole('alert')).not.toBeInTheDocument());

    await user.click(solutionSelect);
    expect(await screen.findByText(COMPANY_SOLUTION_LABEL)).toBeInTheDocument();
  });
});

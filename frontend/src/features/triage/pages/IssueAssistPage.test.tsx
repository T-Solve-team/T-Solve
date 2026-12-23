import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import type { IssueAssistDetail, IssueAssistPage } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { paths } from '@/shared/routing';
import { renderApp } from '@/test/render';

const LIST = '*/api/v1/issue-assist';
const DETAIL = `${LIST}/:issueKey`;
const ISSUE = 'ITSUP-1001';
const LEGACY = 'ITSUP-1002';
const PROJECT = '00000000-0000-4000-8000-000000000101';
const emptyPage: IssueAssistPage = {
  content: [],
  page: { number: 0, size: 20, totalElements: 0, totalPages: 0 },
};

const detail: IssueAssistDetail = {
  issueKey: ISSUE,
  jiraIssueUrl: `https://jira.example/browse/${ISSUE}`,
  project: { projectId: PROJECT, key: 'ITSUP' },
  createdAt: '2026-12-10T02:14:00Z',
  classification: 'COMPLEX',
  complexReason: 'BELOW_THRESHOLD',
  confidence: 0.636,
  possibleDuplicateKey: 'ITSUP-990',
  outcome: 'HANDED_TO_PERSON',
  resolverName: 'Alex Nguyen',
  possibleDuplicate: { issueKey: 'ITSUP-990', similarity: 0.91, jiraIssueUrl: null },
  suggestedSolution: 'Reset the VPN credential cache.',
  sources: [
    { type: 'TICKET', id: 'ticket-id', title: 'VPN login fix', similarity: 0.83 },
    { type: 'WIKI', id: 'wiki-id', title: 'VPN guide', similarity: null },
  ],
  restrictedSourceCount: 2,
  wrongMarks: [
    {
      resolverName: 'Sam Tran',
      reason: 'OUTDATED',
      text: 'The menu moved.',
      markedAt: '2026-12-10T03:02:00Z',
    },
  ],
  timeline: [
    { type: 'HANDED_OVER', at: '2026-12-10T02:16:00Z', actorName: 'Alex Nguyen', reason: null },
    { type: 'COMMENTED', at: '2026-12-10T02:15:00Z', actorName: null, reason: null },
  ],
  actions: { canDecideDuplicate: true, canMarkWrong: true },
};

function listPane() {
  return within(screen.getByRole('region', { name: 'Issue Assist' }));
}

function detailPane() {
  return within(screen.getByRole('region', { name: 'Issue details' }));
}

describe('Issue Assist', () => {
  it('AC-009.9 opens Issue Assist for every supported role with the menu entry selected', async () => {
    for (const role of ['EMPLOYEE', 'TICKET_RESOLVER', 'PROJECT_MANAGER'] as const) {
      const app = renderApp('/issue-assist', { role });
      expect(
        await screen.findByRole('heading', { name: 'Issue Assist', level: 2 }, { timeout: 5000 }),
      ).toBeVisible();
      expect(screen.getByRole('menuitem', { name: /Issue Assist/ })).toHaveClass(
        'ant-menu-item-selected',
      );
      expect(detailPane().getByText('Select an issue to view its details.')).toBeVisible();
      app.unmount();
    }
  });

  it('AC-009.9 keeps filters and paging in the URL when selecting an issue and resets paging on filter changes', async () => {
    const requests: URLSearchParams[] = [];
    server.use(
      http.get(LIST, ({ request }) => {
        requests.push(new URL(request.url).searchParams);
        return HttpResponse.json<IssueAssistPage>({
          content: [{ ...detail, issueKey: '<b>ITSUP-1001</b>' }, detail],
          page: { ...emptyPage.page, totalElements: 45, totalPages: 3 },
        });
      }),
      http.get(DETAIL, () => HttpResponse.json(detail)),
    );
    const user = userEvent.setup();
    const { router } = renderApp(
      `/issue-assist?outcome=HANDED_TO_PERSON&projectId=${PROJECT}&classification=COMPLEX&from=2026-12-01&to=2026-12-10&page=2`,
      { role: 'TICKET_RESOLVER' },
    );
    const row = await screen.findByRole('link', { name: /^ITSUP-1001/ }, { timeout: 5000 });
    expect(listPane().getByText('<b>ITSUP-1001</b>').querySelector('b')).toBeNull();
    expect(row).toHaveTextContent('64%');
    expect(row).toHaveTextContent('dup ITSUP-990');
    for (const name of ['Outcome', 'Project', 'Classification', 'Date']) {
      expect(screen.getByLabelText(name)).toBeVisible();
    }
    expect(Object.fromEntries(requests[0] ?? [])).toEqual({
      outcome: 'HANDED_TO_PERSON',
      projectId: PROJECT,
      classification: 'COMPLEX',
      from: '2026-12-01',
      to: '2026-12-10',
      page: '1',
      size: '20',
    });
    const search = router.state.location.search;
    await user.click(row);
    expect(router.state.location.pathname).toBe(paths.issueAssistDetail(ISSUE));
    expect(router.state.location.search).toBe(search);
    await waitFor(() =>
      expect(listPane().getByRole('link', { name: /^ITSUP-1001/ })).toHaveAttribute(
        'aria-current',
        'page',
      ),
    );
    await user.click(screen.getByRole('combobox', { name: 'Project' }));
    expect(await screen.findByRole('option', { name: 'ITSUP' })).toBeInTheDocument();
    expect(screen.queryByRole('option', { name: 'ITNET' })).toBeNull();
    await user.click(screen.getByRole('option', { name: 'All Projects' }));
    expect(router.state.location.pathname).toBe(paths.issueAssistDetail(ISSUE));
    const changed = new URLSearchParams(router.state.location.search);
    expect(changed.has('page')).toBe(false);
    expect(changed.has('projectId')).toBe(false);
    expect(changed.get('classification')).toBe('COMPLEX');
    await act(() => router.navigate(-1));
    expect(router.state.location.search).toBe(search);
    await user.click(listPane().getByTitle('3'));
    expect(new URLSearchParams(router.state.location.search).get('page')).toBe('3');
  });

  it('AC-009.9 shows an issue recorded before Issue Assist without a confidence or outcome', async () => {
    renderApp('/issue-assist', { role: 'TICKET_RESOLVER' });
    const row = await screen.findByRole(
      'link',
      { name: new RegExp(`^${LEGACY}`) },
      { timeout: 5000 },
    );
    expect(row).toHaveTextContent('Recorded before Issue Assist');
    expect(row).not.toHaveTextContent('%');
  });

  it('AC-009.9 hides the Project filter without visible Projects (BUG-450)', async () => {
    renderApp('/issue-assist', { role: 'EMPLOYEE' });

    expect(await screen.findByLabelText('Outcome', {}, { timeout: 5000 })).toBeVisible();
    expect(listPane().queryByLabelText('Project')).not.toBeInTheDocument();
  });

  it('AC-009.10 renders the deep-linked detail, source links, wrong marks and oldest-first timeline', async () => {
    server.use(http.get(DETAIL, () => HttpResponse.json(detail)));
    renderApp(paths.issueAssistDetail(ISSUE), { role: 'TICKET_RESOLVER' });
    expect(await screen.findByRole('heading', { name: ISSUE }, { timeout: 5000 })).toBeVisible();
    const pane = detailPane();
    expect(pane.getByRole('link', { name: 'Open in Jira' })).toHaveAttribute(
      'href',
      detail.jiraIssueUrl,
    );
    for (const text of [
      'Below the confidence threshold',
      '64%',
      '2 restricted sources',
      'The menu moved.',
      detail.suggestedSolution ?? '',
    ]) {
      expect(pane.getByText(text)).toBeVisible();
    }
    expect(pane.getByRole('link', { name: 'VPN login fix' })).toHaveAttribute(
      'href',
      paths.ticketDetail('ticket-id'),
    );
    expect(pane.getByRole('link', { name: 'VPN guide' })).toHaveAttribute(
      'href',
      paths.wikiDocument('wiki-id'),
    );
    expect(pane.getByText(/Possible duplicate of/)).toHaveTextContent('ITSUP-990');
    expect(pane.getByRole('button', { name: 'Confirm' })).toBeVisible();
    expect(pane.getByRole('button', { name: 'Not a duplicate' })).toBeVisible();
    const entries = within(pane.getByRole('list', { name: 'Timeline' })).getAllByRole('listitem');
    expect(entries[0]).toHaveTextContent('Suggestion posted');
    expect(entries[1]).toHaveTextContent('Handed to a Resolver');
  });

  it('AC-009.13 AC-009.14 lets a Project Manager reassign the Resolver and reloads the issue', async () => {
    const user = userEvent.setup();
    const sent: unknown[] = [];
    let details = 0;
    server.events.on('request:start', async ({ request }) => {
      const { pathname } = new URL(request.url);
      if (request.method === 'GET' && pathname.endsWith(`/issue-assist/${ISSUE}`)) details += 1;
      if (request.method === 'PUT') sent.push([pathname, await request.clone().json()]);
    });
    renderApp(paths.issueAssistDetail(ISSUE), { role: 'PROJECT_MANAGER' });
    await user.click(await screen.findByRole('button', { name: 'Reassign' }, { timeout: 5000 }));
    const dialog = await screen.findByRole('dialog', { name: 'Reassign Resolver' });
    const confirm = within(dialog).getByRole('button', { name: 'Reassign' });

    await user.click(confirm);
    expect(
      await within(dialog).findByText(msg('MSG01', { field_name: 'Resolver' })),
    ).toBeInTheDocument();

    // A refusal keeps the dialog open with the server's message.
    server.use(
      http.put('*/api/v1/issue-assist/:issueKey/resolver', () => problem(503, 'MSG06'), {
        once: true,
      }),
    );
    await user.click(within(dialog).getByRole('combobox', { name: 'Resolver' }));
    await user.click(await screen.findByTitle('Trần Thị Lan'));
    expect(screen.queryByTitle('Đỗ Minh Quân')).not.toBeInTheDocument();
    await user.click(confirm);
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    expect(dialog).toBeInTheDocument();

    const before = details;
    await user.click(confirm);
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    await waitFor(() => expect(details).toBeGreaterThan(before));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(sent).toHaveLength(2);
    expect(sent[1]).toEqual([
      `/api/v1/issue-assist/${ISSUE}/resolver`,
      { resolverId: '00000000-0000-4000-8000-000000000002' },
    ]);
    server.events.removeAllListeners();
  });

  it('AC-009.13 shows no Reassign button to anyone but a Project Manager of the Project', async () => {
    renderApp(paths.issueAssistDetail(ISSUE), { role: 'TICKET_RESOLVER' });
    await screen.findByRole('heading', { name: ISSUE }, { timeout: 5000 });
    expect(screen.queryByRole('button', { name: 'Reassign' })).not.toBeInTheDocument();
  });

  it('labels the auto-assigned event (BUG-547)', async () => {
    server.use(
      http.get(DETAIL, () =>
        HttpResponse.json<IssueAssistDetail>({
          ...detail,
          timeline: [
            {
              type: 'AUTO_ASSIGNED',
              at: '2026-12-10T02:16:00Z',
              actorName: null,
              reason: '1.25',
            },
          ],
        }),
      ),
    );
    renderApp(paths.issueAssistDetail(ISSUE), { role: 'TICKET_RESOLVER' });
    expect(await screen.findByRole('heading', { name: ISSUE }, { timeout: 5000 })).toBeVisible();
    const pane = detailPane();
    const entry = within(pane.getByRole('list', { name: 'Timeline' })).getByRole('listitem');
    expect(entry).toHaveTextContent('Auto-assigned by similar tickets');
    expect(entry).not.toHaveTextContent('AUTO_ASSIGNED');
  });

  it('AC-008.7 validates Other, reloads the recorded wrong mark after 201, and hides the action', async () => {
    const user = userEvent.setup();
    renderApp(paths.issueAssistDetail(ISSUE), { role: 'TICKET_RESOLVER' });
    await user.click(
      await screen.findByRole('button', { name: 'Mark as wrong' }, { timeout: 5000 }),
    );
    const dialog = within(await screen.findByRole('dialog', { name: 'Mark as wrong' }));
    await user.click(dialog.getByRole('combobox', { name: 'Reason' }));
    for (const name of ['Not relevant', 'Outdated', 'Incorrect', 'Other']) {
      expect(await screen.findByRole('option', { name })).toBeInTheDocument();
    }
    await user.click(screen.getByRole('option', { name: 'Other' }));
    const submit = dialog.getByRole('button', { name: 'Mark as wrong' });
    await user.click(submit);
    expect(await dialog.findByText(msg('MSG01', { field_name: 'Details' }))).toBeInTheDocument();
    const details = dialog.getByRole('textbox', { name: 'Details' });
    expect(details).toHaveAttribute('aria-invalid', 'true');
    await user.type(details, 'The VPN screen has changed.');
    await user.click(submit);
    expect(
      await detailPane().findByText('The VPN screen has changed.', {}, { timeout: 5000 }),
    ).toBeVisible();
    expect(detailPane().queryByRole('button', { name: 'Mark as wrong' })).toBeNull();
  });

  it('AC-008.7 refreshes the detail and hides Mark as wrong after a 409 (BUG-451)', async () => {
    let marked = false;
    const note = 'Already marked from another tab.';
    server.use(
      http.get(LIST, () => HttpResponse.json(emptyPage)),
      http.get(DETAIL, () =>
        HttpResponse.json<IssueAssistDetail>(
          marked
            ? {
                ...detail,
                actions: { ...detail.actions, canMarkWrong: false },
                wrongMarks: [
                  {
                    resolverName: 'Alex Nguyen',
                    reason: 'OUTDATED',
                    text: note,
                    markedAt: detail.createdAt,
                  },
                ],
              }
            : detail,
        ),
      ),
      http.post(`${DETAIL}/wrong-mark`, () => {
        marked = true;
        return problem(409, 'MSG06');
      }),
    );
    const user = userEvent.setup();
    renderApp(paths.issueAssistDetail(ISSUE), { role: 'TICKET_RESOLVER' });

    await user.click(
      await screen.findByRole('button', { name: 'Mark as wrong' }, { timeout: 5000 }),
    );
    const dialog = within(await screen.findByRole('dialog', { name: 'Mark as wrong' }));
    await user.click(dialog.getByRole('combobox', { name: 'Reason' }));
    await user.click(await screen.findByRole('option', { name: 'Outdated' }));
    await user.click(dialog.getByRole('button', { name: 'Mark as wrong' }));

    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    expect(await detailPane().findByText(note)).toBeVisible();
    expect(detailPane().queryByRole('button', { name: 'Mark as wrong' })).not.toBeInTheDocument();
  });

  it.each([
    ['Confirm', 'Duplicate linked', 'MSG_NEW_TRIAGE_1'],
    ['Not a duplicate', 'Duplicate dismissed', 'MSG_NEW_TRIAGE_2'],
  ] as const)(
    'AC-009.10 asks for confirmation before %s and reloads the timeline',
    async (action, event, code) => {
      const user = userEvent.setup();
      renderApp(paths.issueAssistDetail(ISSUE), { role: 'TICKET_RESOLVER' });
      const button = await screen.findByRole('button', { name: action }, { timeout: 5000 });
      await user.click(button);
      const name = msg(code, { issue_key: ISSUE, candidate_key: 'ITSUP-990' });
      const dialog = within(await screen.findByRole('dialog', { name }));
      await user.click(dialog.getByRole('button', { name: action }));
      expect(await detailPane().findByText(event, {}, { timeout: 5000 })).toBeVisible();
      expect(detailPane().queryByRole('button', { name: action })).toBeNull();
    },
  );

  it('AC-009.10 cancels the duplicate decision without posting it', async () => {
    const postDecision = vi.fn(() => new HttpResponse(null, { status: 204 }));
    server.use(http.post(`${DETAIL}/duplicate`, postDecision));
    const user = userEvent.setup();
    renderApp(paths.issueAssistDetail(ISSUE), { role: 'TICKET_RESOLVER' });
    await user.click(await screen.findByRole('button', { name: 'Confirm' }, { timeout: 5000 }));
    const dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    await waitFor(() => expect(dialog).toHaveClass('ant-zoom-leave-active'));
    expect(postDecision).not.toHaveBeenCalled();
    expect(detailPane().getByRole('button', { name: 'Confirm' })).toBeEnabled();
  });

  it('AC-008.7 keeps a previous wrong mark visible and prevents the same Resolver from marking again', async () => {
    renderApp(paths.issueAssistDetail(ISSUE), { user: 'tr-two-departments' });
    await screen.findByRole('heading', { name: ISSUE }, { timeout: 5000 });
    const pane = detailPane();
    expect(pane.getByText('The GlobalProtect menu moved in v6.')).toBeVisible();
    expect(pane.queryByRole('button', { name: 'Mark as wrong' })).toBeNull();
  });

  it('AC-009.10 and AC-008.7 hide Resolver actions when the API disallows them', async () => {
    renderApp(paths.issueAssistDetail(ISSUE), { role: 'EMPLOYEE' });
    await screen.findByRole('heading', { name: ISSUE }, { timeout: 5000 });
    const pane = detailPane();
    expect(pane.getByText(/Possible duplicate of/)).toBeVisible();
    expect(pane.queryByRole('button', { name: 'Confirm' })).toBeNull();
    expect(pane.queryByRole('button', { name: 'Not a duplicate' })).toBeNull();
    expect(pane.queryByRole('button', { name: 'Mark as wrong' })).toBeNull();
  });

  it('AC-009.11 loads and retries each pane separately, then shows MSG04 for an empty list', async () => {
    let failList = true;
    let failDetail = true;
    let release: (() => void) | undefined;
    const pending = new Promise<void>((resolve) => {
      release = resolve;
    });
    server.use(
      http.get(LIST, async () => {
        await pending;
        return failList ? problem(500) : HttpResponse.json(emptyPage);
      }),
      http.get(DETAIL, async () => {
        await pending;
        return failDetail ? problem(500) : HttpResponse.json(detail);
      }),
    );
    renderApp(paths.issueAssistDetail(ISSUE));
    try {
      await screen.findByRole('heading', { name: 'Issue Assist', level: 2 }, { timeout: 5000 });
      expect(listPane().getByText('Loading ...')).toBeVisible();
      expect(detailPane().getByText('Loading ...')).toBeVisible();
    } finally {
      release?.();
    }
    const listRetry = await listPane().findByRole('button', { name: 'Try again' });
    const detailRetry = await detailPane().findByRole('button', { name: 'Try again' });
    failDetail = false;
    await userEvent.click(detailRetry);
    expect(await detailPane().findByRole('heading', { name: ISSUE })).toBeVisible();
    expect(listRetry).toBeVisible();
    failList = false;
    await userEvent.click(listRetry);
    expect(await listPane().findByText(msg('MSG04'))).toBeVisible();
  });

  it.each([403, 404])('AC-009.11 shows MSG04 for an unavailable issue (%s)', async (status) => {
    server.use(http.get(DETAIL, () => problem(status)));
    renderApp(paths.issueAssistDetail('ITSUP-404'));
    await screen.findByRole('heading', { name: 'Issue Assist', level: 2 }, { timeout: 5000 });
    expect(await detailPane().findByText(msg('MSG04'))).toBeVisible();
    expect(detailPane().queryByRole('button', { name: 'Try again' })).toBeNull();
  });

  it('E23 keeps B selected when the request for A completes later', async () => {
    let started = false;
    let release: (() => void) | undefined;
    const pending = new Promise<void>((resolve) => {
      release = resolve;
    });
    server.use(
      http.get(DETAIL, async ({ params }) => {
        if (params.issueKey === ISSUE) {
          started = true;
          await pending;
          return HttpResponse.json(detail);
        }
        return HttpResponse.json({
          ...detail,
          issueKey: LEGACY,
          suggestedSolution: 'Second issue details',
        });
      }),
    );
    renderApp(paths.issueAssistDetail(ISSUE), { role: 'TICKET_RESOLVER' });
    try {
      await waitFor(() => expect(started).toBe(true), { timeout: 5000 });
      const second = await screen.findByRole('link', { name: new RegExp(`^${LEGACY}`) });
      await userEvent.click(second);
      expect(await detailPane().findByText('Second issue details')).toBeVisible();
    } finally {
      await act(() => {
        release?.();
        return pending;
      });
    }
    expect(detailPane().getByRole('heading', { name: LEGACY })).toBeVisible();
    expect(detailPane().queryByRole('heading', { name: ISSUE })).toBeNull();
  });

  it('E24 displays HTML in the suggested solution and wrong-mark text literally', async () => {
    const solution = '<strong>Reset the cache.</strong>';
    const note = '<img src=x onerror=alert(1)>';
    server.use(
      http.get(DETAIL, () =>
        HttpResponse.json<IssueAssistDetail>({
          ...detail,
          jiraIssueUrl: 'javascript:alert(1)',
          suggestedSolution: solution,
          wrongMarks: [
            { resolverName: null, reason: 'OTHER', text: note, markedAt: detail.createdAt },
          ],
        }),
      ),
    );
    renderApp(paths.issueAssistDetail(ISSUE));
    const literal = await screen.findByText(solution, {}, { timeout: 5000 });
    expect(literal.querySelector('strong')).toBeNull();
    expect(detailPane().getByText(note).querySelector('img')).toBeNull();
    expect(detailPane().queryByRole('link', { name: 'Open in Jira' })).toBeNull();
  });
});

import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import type { IssueAssistDetail, IssueAssistPage } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { paths } from '@/shared/routing';
import { renderApp } from '@/test/render';
import issueAssistCss from '../components/IssueAssist.module.css?raw';

const LIST = '*/api/v1/issue-assist';
const DETAIL = `${LIST}/:issueKey`;
const ISSUE = 'ITSUP-1001';
const LEGACY = 'ITSUP-1002';
/** The mock title of ISSUE; the mock LEGACY issue has none, so its key stands in. */
const TITLE = 'VPN disconnects every 10 minutes when I work from home';
const PROJECT = '00000000-0000-4000-8000-000000000101';
const emptyPage: IssueAssistPage = {
  content: [],
  page: { number: 0, size: 20, totalElements: 0, totalPages: 0 },
};

const detail: IssueAssistDetail = {
  issueKey: ISSUE,
  issueSummary: null,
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
    {
      type: 'HANDED_OVER',
      at: '2026-12-10T02:16:00Z',
      actorName: 'Alex Nguyen',
      reason: null,
      previousResolverName: null,
      resolverName: null,
    },
    {
      type: 'COMMENTED',
      at: '2026-12-10T02:15:00Z',
      actorName: null,
      reason: null,
      previousResolverName: null,
      resolverName: null,
    },
  ],
  actions: { canDecideDuplicate: true, canMarkWrong: true },
};

function listPane() {
  return within(screen.getByRole('region', { name: 'Issue Assist' }));
}

function detailPane() {
  return within(screen.getByRole('region', { name: 'Issue details' }));
}

const issueHeading = (name: string) => screen.findByRole('heading', { name }, { timeout: 5000 });

describe('Issue Assist', () => {
  it('AC-009.2 AC-009.10 names each issue by its title with the key beside it, or by its key without one', async () => {
    renderApp(`/issue-assist/${ISSUE}`);
    expect(await issueHeading(TITLE)).toBeVisible();
    expect(detailPane().getByText(ISSUE)).toBeVisible();
    expect(
      await listPane().findByRole('link', { name: new RegExp(`^${TITLE}.*${ISSUE}`) }),
    ).toBeVisible();
    expect(listPane().getByRole('link', { name: new RegExp(`^${LEGACY}`) })).toBeVisible();
  });

  it('AC-009.9 opens Issue Assist for every supported role with the menu entry selected', async () => {
    for (const role of ['EMPLOYEE', 'TICKET_RESOLVER', 'PROJECT_MANAGER'] as const) {
      const app = renderApp('/issue-assist', { role });
      expect(
        await screen.findByRole('region', { name: 'Issue Assist' }, { timeout: 5000 }),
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
    const query = () => new URLSearchParams(router.state.location.search);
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
    expect(query().has('page')).toBe(false);
    expect(query().has('projectId')).toBe(false);
    expect(query().get('classification')).toBe('COMPLEX');
    await act(() => router.navigate(-1));
    expect(router.state.location.search).toBe(search);
    await user.click(listPane().getByTitle('3'));
    expect(query().get('page')).toBe('3');
    await user.click(await listPane().findByTitle('1'));
    expect(query().has('page')).toBe(false);

    await user.click(screen.getByRole('combobox', { name: 'Outcome' }));
    await user.click(await screen.findByRole('option', { name: 'Reopened' }));
    await user.click(screen.getByRole('combobox', { name: 'Classification' }));
    await user.click(await screen.findByRole('option', { name: 'Simple' }));
    await user.click(screen.getByLabelText('Date'));
    await user.click(await screen.findByTitle('2026-12-03'));
    await user.click(await screen.findByTitle('2026-12-05'));
    await waitFor(() => expect(requests.at(-1)?.get('to')).toBe('2026-12-05'));
    for (const [name, value] of [
      ['outcome', 'REOPENED'],
      ['classification', 'SIMPLE'],
      ['from', '2026-12-03'],
      ['to', '2026-12-05'],
    ] as const) {
      expect(query().get(name)).toBe(value);
      expect(requests.at(-1)?.get(name)).toBe(value);
    }
    // The clear icon takes pointer events only on CSS hover, which jsdom does not apply.
    fireEvent.click(screen.getByRole('button', { name: 'Clear' }));
    await waitFor(() => expect(query().has('from')).toBe(false));
    expect(query().has('to')).toBe(false);

    const sent = requests.length;
    await act(() => router.navigate('/issue-assist?from=2026-12-02&to=2026-12-01'));
    const message = screen.getByRole('alert');
    expect(message).toHaveTextContent(msg('MSG39'));
    expect(screen.getByLabelText('Date')).toHaveAttribute('aria-describedby', message.id);
    expect(listPane().queryByRole('link')).toBeNull();
    expect(requests).toHaveLength(sent);
    await user.click(screen.getByRole('button', { name: 'Clear date range' }));
    expect(router.state.location.search).toBe('');
    expect(await listPane().findByRole('link', { name: /^ITSUP-1001/ })).toBeVisible();
    expect(screen.queryByRole('alert')).toBeNull();
  });

  it('AC-009.9 AC-009.10 shows a new unclassified issue as processing in both panes (BUG-686)', async () => {
    const pending: IssueAssistDetail = {
      ...detail,
      createdAt: new Date(Date.now() - 10_000).toISOString(),
      classification: null,
      complexReason: null,
      confidence: null,
      possibleDuplicateKey: null,
      outcome: null,
      resolverName: null,
      possibleDuplicate: null,
      suggestedSolution: null,
      sources: [],
      restrictedSourceCount: 0,
      wrongMarks: [],
      timeline: [],
      actions: { canDecideDuplicate: false, canMarkWrong: false },
    };
    server.use(
      http.get(LIST, () =>
        HttpResponse.json<IssueAssistPage>({
          content: [pending],
          page: { ...emptyPage.page, totalElements: 1, totalPages: 1 },
        }),
      ),
      http.get(DETAIL, () => HttpResponse.json(pending)),
    );
    renderApp(paths.issueAssistDetail(ISSUE));
    await issueHeading(ISSUE);
    expect(await listPane().findByText('Processing')).toBeVisible();
    expect(detailPane().getByText('Processing')).toBeVisible();
    expect(screen.queryByText('Recorded before Issue Assist')).toBeNull();
  });

  it('AC-009.9 shows an issue recorded before Issue Assist without a confidence or outcome', async () => {
    server.use(
      http.get(DETAIL, () =>
        HttpResponse.json<IssueAssistDetail>({
          ...detail,
          issueKey: LEGACY,
          issueSummary: null,
          jiraIssueUrl: null,
          classification: null,
          complexReason: null,
          confidence: null,
          possibleDuplicateKey: null,
          outcome: null,
          resolverName: null,
          possibleDuplicate: null,
          suggestedSolution: null,
          sources: [],
          restrictedSourceCount: 0,
          wrongMarks: [],
          timeline: [],
          actions: { canDecideDuplicate: false, canMarkWrong: false },
        }),
      ),
    );
    const user = userEvent.setup();
    renderApp('/issue-assist', { role: 'TICKET_RESOLVER' });
    const row = await screen.findByRole(
      'link',
      { name: new RegExp(`^${LEGACY}`) },
      { timeout: 5000 },
    );
    expect(row).toHaveTextContent('Recorded before Issue Assist');
    expect(row).not.toHaveTextContent('%');

    await user.click(row);
    await issueHeading(LEGACY);
    const pane = detailPane();
    expect(pane.getByText('Recorded before Issue Assist')).toBeVisible();
    // Classification, confidence, solution, sources, wrong marks and timeline are all empty.
    expect(pane.getAllByText('—')).toHaveLength(6);
    expect(pane.queryByRole('link')).toBeNull();
    expect(pane.queryByRole('list')).toBeNull();
    expect(pane.queryByText(/Possible duplicate of/)).toBeNull();
  });

  it('AC-009.9 hides the Project filter without visible Projects (BUG-450)', async () => {
    renderApp('/issue-assist', { role: 'EMPLOYEE' });

    expect(await screen.findByLabelText('Outcome', {}, { timeout: 5000 })).toBeVisible();
    expect(listPane().queryByLabelText('Project')).not.toBeInTheDocument();
  });

  it('AC-009.10 renders the deep-linked detail with its sources and oldest-first timeline, and cancels without posting', async () => {
    const post = vi.fn(() => new HttpResponse(null, { status: 204 }));
    server.use(
      http.get(DETAIL, () => HttpResponse.json(detail)),
      http.post(`${DETAIL}/duplicate`, post),
      http.post(`${DETAIL}/wrong-mark`, post),
    );
    const user = userEvent.setup();
    renderApp(paths.issueAssistDetail(ISSUE), { role: 'TICKET_RESOLVER' });
    expect(await issueHeading(ISSUE)).toBeVisible();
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
      'Reset the VPN credential cache.',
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
    const confirm = pane.getByRole('button', { name: 'Confirm' });
    expect(confirm).toBeVisible();
    expect(pane.getByRole('button', { name: 'Not a duplicate' })).toBeVisible();
    const entries = within(pane.getByRole('list', { name: 'Timeline' })).getAllByRole('listitem');
    expect(entries[0]).toHaveTextContent('Suggestion posted');
    expect(entries[1]).toHaveTextContent('Handed to a Resolver');

    await user.click(confirm);
    const question = await screen.findByRole('dialog');
    await user.click(within(question).getByRole('button', { name: 'Cancel' }));
    await waitFor(() => expect(question).toHaveClass('ant-zoom-leave-active'));
    expect(confirm).toBeEnabled();

    await user.click(pane.getByRole('button', { name: 'Mark as wrong' }));
    // Both popups share one title id in jsdom, so this one is found by its field, not by its name.
    const reason = await screen.findByRole('combobox', { name: 'Reason' });
    const form = reason.closest<HTMLElement>('[role="dialog"]');
    if (!form) throw new Error('The Reason field is not in a dialog');
    await user.click(within(form).getByRole('button', { name: 'Cancel' }));
    await waitFor(() => expect(form).toHaveClass('ant-zoom-leave-active'));
    expect(post).not.toHaveBeenCalled();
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
    await screen.findByRole('heading', { name: TITLE }, { timeout: 5000 });
    expect(screen.queryByRole('button', { name: 'Reassign' })).not.toBeInTheDocument();
  });

  it('AC-009.10 AC-021.3 names the previous and new Resolvers on reassignment (BUG-677)', async () => {
    const event = {
      type: 'REASSIGNED',
      at: detail.createdAt,
      actorName: 'Minh',
      reason: null,
      previousResolverName: 'Alice',
      resolverName: '<b>Bob</b>',
    };
    server.use(
      http.get(DETAIL, () =>
        HttpResponse.json<IssueAssistDetail>({
          ...detail,
          timeline: [
            event,
            { ...event, previousResolverName: null },
            { ...event, resolverName: null },
            { ...event, previousResolverName: null, resolverName: null },
          ],
        }),
      ),
    );
    renderApp(paths.issueAssistDetail(ISSUE));
    await issueHeading(ISSUE);
    const timeline = detailPane().getByRole('list', { name: 'Timeline' });
    const [both, to, from, legacy] = within(timeline).getAllByRole('listitem');
    expect(both).toHaveTextContent('Reassigned from Alice to <b>Bob</b> · Minh');
    expect(to).toHaveTextContent('Reassigned to <b>Bob</b> · Minh');
    expect(from).toHaveTextContent('Reassigned from Alice · Minh');
    expect(legacy).toHaveTextContent('Reassigned · Minh');
  });

  it('AC-009.10 shows reporter answers and reasons in words on the timeline (BUG-685)', async () => {
    server.use(
      http.get(DETAIL, () =>
        HttpResponse.json<IssueAssistDetail>({
          ...detail,
          timeline: ['NOT_SOLVED', 'REPORTER_REASON', 'SOLVED'].map((reason) => ({
            type: 'ANSWERED',
            at: detail.createdAt,
            actorName: 'Reporter',
            reason,
            previousResolverName: null,
            resolverName: null,
          })),
        }),
      ),
    );
    renderApp(paths.issueAssistDetail(ISSUE));
    await issueHeading(ISSUE);
    const timeline = detailPane().getByRole('list', { name: 'Timeline' });
    expect(within(timeline).getByText('Not solved')).toBeVisible();
    expect(within(timeline).getByText('Reason provided')).toBeVisible();
    expect(within(timeline).getByText('Solved')).toBeVisible();
    expect(timeline).not.toHaveTextContent(/SOLVED|REPORTER_REASON/);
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
              previousResolverName: null,
              resolverName: null,
            },
            // A type this build has no label for is shown as it is.
            {
              type: 'ESCALATED',
              at: '2026-12-10T02:17:00Z',
              actorName: null,
              reason: null,
              previousResolverName: null,
              resolverName: null,
            },
          ],
        }),
      ),
    );
    renderApp(paths.issueAssistDetail(ISSUE), { role: 'TICKET_RESOLVER' });
    expect(await issueHeading(ISSUE)).toBeVisible();
    const [assigned, unknown] = within(
      detailPane().getByRole('list', { name: 'Timeline' }),
    ).getAllByRole('listitem');
    expect(assigned).toHaveTextContent('Auto-assigned by similar tickets');
    expect(assigned).not.toHaveTextContent('AUTO_ASSIGNED');
    expect(unknown).toHaveTextContent('ESCALATED');
  });

  it('AC-023.16 says why an issue was auto-assigned, without the code', async () => {
    const at = '2026-12-28T02:16:00Z';
    server.use(
      http.get(DETAIL, () =>
        HttpResponse.json<IssueAssistDetail>({
          ...detail,
          timeline: ['SIMILAR_TICKETS:3:PRIORITY', 'LEAST_WORK:5:SLA'].map((reason) => ({
            type: 'AUTO_ASSIGNED',
            at,
            actorName: null,
            reason,
            previousResolverName: null,
            resolverName: null,
          })),
        }),
      ),
    );
    renderApp(paths.issueAssistDetail(ISSUE), { role: 'TICKET_RESOLVER' });
    expect(await issueHeading(ISSUE)).toBeVisible();
    const timeline = detailPane().getByRole('list', { name: 'Timeline' });
    const [similar, least] = within(timeline).getAllByRole('listitem');
    expect(similar).toHaveTextContent('Auto-assigned: solved similar tickets');
    expect(least).toHaveTextContent('Auto-assigned: least work');
    expect(timeline).not.toHaveTextContent(/SIMILAR_TICKETS|LEAST_WORK/);
  });

  it('AC-008.7 validates Other, keeps the popup on a refused submit, reloads the wrong mark after 201, and hides the action', async () => {
    const refusal = { field_name: 'Details', max_length: 500 };
    server.use(
      http.post(
        `${DETAIL}/wrong-mark`,
        () =>
          problem(400, 'MSG02', {
            fieldErrors: [{ field: 'text', code: 'MSG02', params: refusal }],
          }),
        { once: true },
      ),
    );
    const user = userEvent.setup();
    renderApp(paths.issueAssistDetail(ISSUE), { role: 'TICKET_RESOLVER' });
    await user.click(
      await screen.findByRole('button', { name: 'Mark as wrong' }, { timeout: 5000 }),
    );
    const popup = await screen.findByRole('dialog', { name: 'Mark as Wrong' });
    const dialog = within(popup);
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
    expect(await dialog.findByText(msg('MSG02', refusal))).toBeInTheDocument();
    await waitFor(() => expect(submit).not.toHaveClass('ant-btn-loading'));
    await user.click(submit);
    expect(
      await detailPane().findByText('The VPN screen has changed.', {}, { timeout: 5000 }),
    ).toBeVisible();
    expect(detailPane().queryByRole('button', { name: 'Mark as wrong' })).toBeNull();
  });

  it('AC-008.7 refreshes the detail and hides Mark as wrong after a 409 (BUG-451)', async () => {
    let sent: unknown;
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
      http.post(`${DETAIL}/wrong-mark`, async ({ request }) => {
        sent = await request.json();
        marked = true;
        return problem(409, 'MSG06');
      }),
    );
    const user = userEvent.setup();
    renderApp(paths.issueAssistDetail(ISSUE), { role: 'TICKET_RESOLVER' });

    await user.click(
      await screen.findByRole('button', { name: 'Mark as wrong' }, { timeout: 5000 }),
    );
    const dialog = within(await screen.findByRole('dialog', { name: 'Mark as Wrong' }));
    await user.click(dialog.getByRole('combobox', { name: 'Reason' }));
    await user.click(await screen.findByRole('option', { name: 'Outdated' }));
    await user.click(dialog.getByRole('button', { name: 'Mark as wrong' }));

    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    expect(sent).toMatchObject({ reason: 'OUTDATED' });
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

  it('AC-009.10 and AC-008.7 hide the Resolver actions the API disallows, keeping a previous wrong mark visible', async () => {
    // A Resolver who already marked this suggestion cannot mark it again.
    const marker = renderApp(paths.issueAssistDetail(ISSUE), { user: 'tr-two-departments' });
    await issueHeading(TITLE);
    expect(detailPane().getByText('The GlobalProtect menu moved in v6.')).toBeVisible();
    expect(detailPane().queryByRole('button', { name: 'Mark as wrong' })).toBeNull();
    marker.unmount();

    renderApp(paths.issueAssistDetail(ISSUE), { role: 'EMPLOYEE' });
    await issueHeading(TITLE);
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
      await screen.findByRole('region', { name: 'Issue Assist' }, { timeout: 5000 });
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
    await screen.findByRole('region', { name: 'Issue Assist' }, { timeout: 5000 });
    expect(await detailPane().findByText(msg('MSG04'))).toBeVisible();
    expect(detailPane().queryByRole('button', { name: 'Try again' })).toBeNull();
  });

  // jsdom has no layout, so this reads the style sheet.
  it('outlines both panes as the cards of the kit (BUG-710)', () => {
    expect(issueAssistCss).toMatch(
      /\.listPane,\s*\.detailPane \{[^}]*box-shadow: var\(--ant-box-shadow-tertiary\);/,
    );
    expect(issueAssistCss).not.toMatch(/\.detailPane \{[^}]*border:/);
  });

  it('shows the outcome as the Status Tag of the kit in the list and the detail (BUG-711)', async () => {
    renderApp(paths.issueAssistDetail(ISSUE));
    await issueHeading(TITLE);
    const row = await listPane().findByRole('link', { name: new RegExp(`^${TITLE}`) });
    for (const pane of [within(row), detailPane()]) {
      expect(pane.getByText('Handed to a Resolver', { selector: '.ant-tag' })).toBeVisible();
    }
  });

  it('names the list without repeating the screen title (BUG-712)', async () => {
    renderApp('/issue-assist');
    await screen.findByRole('region', { name: 'Issue Assist' }, { timeout: 5000 });
    expect(screen.queryByRole('heading', { name: 'Issue Assist', level: 2 })).toBeNull();
  });

  it('scrolls to the chosen issue on a phone, not when a filter changes (BUG-713)', async () => {
    const matchMedia = window.matchMedia.bind(window);
    window.matchMedia = (query) => ({
      ...matchMedia(query),
      matches: query === '(max-width: 760px)',
    });
    // jsdom has no scrollIntoView.
    const scroll = vi.fn();
    Object.defineProperty(Element.prototype, 'scrollIntoView', {
      configurable: true,
      value: scroll,
    });
    onTestFinished(() => {
      window.matchMedia = matchMedia;
      Reflect.deleteProperty(Element.prototype, 'scrollIntoView');
    });
    const scrolledPanes = () =>
      scroll.mock.contexts.filter(
        (element) => (element as Element).getAttribute('aria-label') === 'Issue details',
      ).length;
    const user = userEvent.setup();
    const { router, unmount } = renderApp('/issue-assist');
    const row = await screen.findByRole(
      'link',
      { name: new RegExp(`^${TITLE}`) },
      { timeout: 5000 },
    );
    expect(scrolledPanes()).toBe(0);

    await user.click(row);
    await issueHeading(TITLE);
    expect(scrolledPanes()).toBeGreaterThan(0);

    // The same row again, after scrolling back up to the list.
    scroll.mockClear();
    await user.click(row);
    expect(scrolledPanes()).toBe(1);

    scroll.mockClear();
    await act(() => router.navigate(`${paths.issueAssistDetail(ISSUE)}?classification=COMPLEX`));
    expect(scrolledPanes()).toBe(0);

    // A deep link opens with the issue already chosen, with no click.
    unmount();
    renderApp(paths.issueAssistDetail(ISSUE));
    await issueHeading(TITLE);
    expect(scrolledPanes()).toBeGreaterThan(0);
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
    expect(detailPane().queryByRole('heading', { name: TITLE })).toBeNull();
  });

  it('E24 displays HTML in the suggested solution and wrong-mark text literally, and links no unsafe URL', async () => {
    const solution = '<strong>Reset the cache.</strong>';
    const note = '<img src=x onerror=alert(1)>';
    server.use(
      http.get(DETAIL, () =>
        HttpResponse.json<IssueAssistDetail>({
          ...detail,
          jiraIssueUrl: 'javascript:alert(1)',
          outcome: null,
          possibleDuplicate: { issueKey: 'ITSUP-990', similarity: null, jiraIssueUrl: 'not a url' },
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
    expect(detailPane().getByText(/Possible duplicate of/)).toHaveTextContent('ITSUP-990');
    expect(detailPane().queryByRole('link', { name: 'ITSUP-990' })).toBeNull();
    // A classified issue with no outcome yet shows a dash before the Resolver.
    const outcome = detailPane().getByText('Outcome', { selector: 'dt' }).nextElementSibling;
    expect(outcome).toHaveTextContent('— · Alex Nguyen');
  });
});

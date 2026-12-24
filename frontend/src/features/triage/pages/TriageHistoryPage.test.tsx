import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import type { SuggestionResultPage, SuggestionResultProject } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';

// Triage History is hidden as shipped (fe-foundation AC-004.5, KAN-491); these tests cover it switched on.
vi.mock('../lib/triageHistoryEnabled', () => ({ TRIAGE_HISTORY_ENABLED: true }));

const LIST = '*/api/v1/suggestion-results';
const PROJECT_OPTIONS = `${LIST}/projects`;
const ITSUP_ID = '00000000-0000-4000-8000-000000000101';
const ITNET_ID = '00000000-0000-4000-8000-000000000102';
const OPS_ID = '00000000-0000-4000-8000-000000000105';
const VPN_SUGGESTION = 'Check the VPN configuration, then retry the connection.';
const SCRIPT_SUGGESTION = '<script>alert(1)</script> Follow the documented VPN reset steps.';

const emptyPage: SuggestionResultPage = {
  content: [],
  page: { number: 0, size: 20, totalElements: 0, totalPages: 0 },
};

/** Records each list request. Without `answer` the request goes on to the next handler. */
function spyOnHistory(answer?: () => Response | Promise<Response>) {
  const requests: URL[] = [];
  server.use(
    http.get(LIST, ({ request }) => {
      requests.push(new URL(request.url));
      return answer?.();
    }),
  );
  return requests;
}

const answerEmpty = () => HttpResponse.json(emptyPage);

function deferred() {
  let release = () => {};
  const promise = new Promise<void>((resolve) => {
    release = resolve;
  });
  return { promise, release };
}

async function issueRow(issueKey: string): Promise<HTMLTableRowElement> {
  const row = (await screen.findByText(issueKey, {}, { timeout: 5000 })).closest('tr');
  if (!row) throw new Error(`Missing table row for ${issueKey}`);
  return row;
}

const optionTexts = () => screen.getAllByRole('option').map((option) => option.textContent);

async function openDetail(user: ReturnType<typeof userEvent.setup>, issueKey: string) {
  const row = await issueRow(issueKey);
  await user.click(within(row).getByRole('button', { name: 'View details' }));
  return screen.findByRole('dialog', { name: 'Triage Result Detail' });
}

async function closeDetail(user: ReturnType<typeof userEvent.setup>, dialog: HTMLElement) {
  const closeButton = within(dialog).getAllByRole('button', { name: 'Close' }).at(-1);
  if (!closeButton) throw new Error('Close button was not found');
  await user.click(closeButton);
  await waitFor(() =>
    expect(screen.queryByRole('dialog', { name: 'Triage Result Detail' })).not.toBeInTheDocument(),
  );
}

describe('TriageHistoryPage', () => {
  beforeAll(async () => {
    await import('./TriageHistoryPage');
  });

  afterEach(() => vi.unstubAllEnvs());

  it('AC-001.1/AC-001.2/AC-001.7 renders 10.1 newest first with Jira links from a default request (BUG-121)', async () => {
    const requests = spyOnHistory();
    renderApp('/triage-history');
    const table = await screen.findByRole(
      'table',
      { name: 'Suggestion history' },
      { timeout: 5000 },
    );
    expect(screen.queryByText(/not built yet/)).not.toBeInTheDocument();
    for (const column of ['Issue', 'Sources', 'Suggested solution', "Reporter's answer"]) {
      expect(within(table).getByRole('columnheader', { name: column })).toBeInTheDocument();
    }
    const row = await issueRow('ITSUP-1001');
    expect(within(table).getAllByRole('row')[1]).toHaveTextContent('ITNET-2002');
    expect([...(requests[0]?.searchParams.entries() ?? [])].sort()).toEqual([
      ['page', '0'],
      ['size', '20'],
      ['sort', 'createdAt,desc'],
    ]);
    // 25 ITSUP and 2 ITNET results: the unmanaged HRHELP result is not in the history.
    expect(screen.getByText('Total 27 items')).toBeInTheDocument();
    expect(screen.queryByText('HRHELP-3001')).not.toBeInTheDocument();

    expect(within(row).getByText('ITSUP')).toBeInTheDocument();
    expect(within(row).getByRole('link', { name: 'ITSUP-1001' })).toHaveAttribute(
      'href',
      'https://jira.example/browse/ITSUP-1001',
    );
    expect(within(row).getByRole('button', { name: 'View details' })).toBeInTheDocument();
    // A Workspace without a Jira site URL gives a null URL: the key stays, unlinked.
    const noUrlRow = await issueRow('ITNET-2002');
    expect(within(noUrlRow).queryByRole('link', { name: 'ITNET-2002' })).not.toBeInTheDocument();
    expect(within(noUrlRow).getByText('ITNET-2002')).toBeInTheDocument();
  });

  it('AC-001.3 offers managed Projects and all answer choices', async () => {
    const user = userEvent.setup();
    renderApp('/triage-history', { user: 'pm-km' });
    await screen.findByRole('table', { name: 'Suggestion history' }, { timeout: 5000 });
    await user.click(screen.getByRole('combobox', { name: 'Project' }));
    expect(await screen.findByRole('option', { name: 'HRHELP' })).toBeInTheDocument();
    expect(screen.queryByRole('option', { name: 'ITSUP' })).not.toBeInTheDocument();
    await user.click(screen.getByRole('combobox', { name: 'Answer' }));
    for (const choice of ['All answers', 'Solved', 'Not solved', 'No answer']) {
      expect(await screen.findByRole('option', { name: choice })).toBeInTheDocument();
    }
  });

  it('AC-001.3 keeps only All managed Projects while options load, then offers exactly the history API keys', async () => {
    const user = userEvent.setup();
    const options = deferred();
    server.use(
      http.get(PROJECT_OPTIONS, async () => {
        await options.promise;
        return HttpResponse.json<SuggestionResultProject[]>([
          { projectId: ITSUP_ID, key: 'HELP' },
          { projectId: OPS_ID, key: 'OPS' },
        ]);
      }),
    );
    renderApp('/triage-history');
    try {
      await user.click(await screen.findByRole('combobox', { name: 'Project' }, { timeout: 5000 }));
      expect(optionTexts()).toEqual(['All managed Projects']);
    } finally {
      options.release();
    }
    await screen.findByRole('option', { name: 'HELP' });
    expect(optionTexts()).toEqual(['All managed Projects', 'HELP', 'OPS']);
  });

  it('AC-001.3 excludes the Removed Project ITNET still in the session (BUG-321)', async () => {
    const user = userEvent.setup();
    renderApp('/triage-history', { user: 'pm' });
    await user.click(await screen.findByRole('combobox', { name: 'Project' }, { timeout: 5000 }));
    expect(await screen.findByRole('option', { name: 'ITSUP' })).toBeInTheDocument();
    expect(screen.queryByRole('option', { name: 'ITNET' })).not.toBeInTheDocument();
  });

  it('AC-001.4 combines URL filters in one request, resets the page, and restores browser Back', async () => {
    const user = userEvent.setup();
    const requests = spyOnHistory(answerEmpty);
    const { router } = renderApp('/triage-history?page=2&answer=YES');
    await screen.findByText(msg('MSG04'), {}, { timeout: 5000 });
    await user.click(screen.getByRole('combobox', { name: 'Project' }));
    await user.click(await screen.findByRole('option', { name: 'ITSUP' }));
    await waitFor(() =>
      expect(new URLSearchParams(router.state.location.search).has('page')).toBe(false),
    );
    expect(router.state.location.search).toContain('answer=YES');
    expect(router.state.location.search).toContain('projectId=');
    await act(() => router.navigate(-1));
    expect(new URLSearchParams(router.state.location.search).get('page')).toBe('2');
    await act(() => router.navigate(1));

    await user.click(screen.getByRole('combobox', { name: 'Answer' }));
    await user.click(await screen.findByRole('option', { name: 'Not solved' }));
    await waitFor(() => expect(requests.at(-1)?.searchParams.get('answer')).toBe('NO'));
    expect(requests.at(-1)?.searchParams.get('projectId')).toBe(ITSUP_ID);
    expect(requests.at(-1)?.searchParams.get('page')).toBe('0');
    const params = new URLSearchParams(router.state.location.search);
    expect(params.get('projectId')).toBe(ITSUP_ID);
    expect(params.get('answer')).toBe('NO');
    expect(params.has('page')).toBe(false);
  });

  it('AC-001.3 sends the picked calendar days and clears both dates from the URL and request', async () => {
    // Midnight in UTC+7 is the previous UTC day: ISO conversion would shift these dates.
    vi.stubEnv('TZ', 'Asia/Ho_Chi_Minh');
    expect(new Date(2026, 10, 1).getTimezoneOffset()).toBe(-420);
    const user = userEvent.setup();
    const requests = spyOnHistory(answerEmpty);
    const { router } = renderApp('/triage-history?page=2&from=2026-11-05&to=2026-11-06');
    await screen.findByText(msg('MSG04'), {}, { timeout: 5000 });
    await user.click(screen.getByLabelText('Date range'));
    await user.click(await screen.findByTitle('2026-11-01'));
    await user.click(await screen.findByTitle('2026-11-03'));

    await waitFor(() => expect(requests.at(-1)?.searchParams.get('to')).toBe('2026-11-03'));
    const picked = new URLSearchParams(router.state.location.search);
    expect(picked.get('from')).toBe('2026-11-01');
    expect(picked.get('to')).toBe('2026-11-03');
    expect(picked.has('page')).toBe(false);
    expect(requests.at(-1)?.searchParams.get('from')).toBe('2026-11-01');
    expect(screen.getByLabelText('Date range')).toHaveValue('01/11/2026');
    expect(screen.getByLabelText('To date')).toHaveValue('03/11/2026');

    const beforeClear = requests.length;
    await user.click(screen.getByRole('button', { name: 'Clear date range' }));
    await waitFor(() => expect(requests).toHaveLength(beforeClear + 1));
    const cleared = new URLSearchParams(router.state.location.search);
    expect(cleared.has('from')).toBe(false);
    expect(cleared.has('to')).toBe(false);
    expect(requests.at(-1)?.searchParams.has('from')).toBe(false);
    expect(requests.at(-1)?.searchParams.has('to')).toBe(false);
    expect(screen.getByLabelText('Date range')).toHaveValue('');
    expect(screen.getByLabelText('To date')).toHaveValue('');

    // The picker's own clear icon removes both dates too.
    await act(() => router.navigate(-1));
    expect(screen.getByLabelText('Date range')).toHaveValue('01/11/2026');
    // The clear icon takes pointer events only on CSS hover, which jsdom does not apply.
    fireEvent.click(screen.getByRole('button', { name: 'Clear' }));
    await waitFor(() =>
      expect(new URLSearchParams(router.state.location.search).has('from')).toBe(false),
    );
    expect(new URLSearchParams(router.state.location.search).has('to')).toBe(false);
    expect(screen.getByLabelText('Date range')).toHaveValue('');
  });

  it('AC-001.4 keeps a newly managed Project missing from the session (BUG-545)', async () => {
    const user = userEvent.setup();
    server.use(
      http.get(PROJECT_OPTIONS, () =>
        HttpResponse.json<SuggestionResultProject[]>([{ projectId: OPS_ID, key: 'OPS' }]),
      ),
    );
    const requests = spyOnHistory(answerEmpty);
    const { router } = renderApp('/triage-history', { user: 'pm' });
    await screen.findByText(msg('MSG04'), {}, { timeout: 5000 });
    await user.click(screen.getByRole('combobox', { name: 'Project' }));
    await user.click(await screen.findByRole('option', { name: 'OPS' }));
    await waitFor(() => expect(requests.at(-1)?.searchParams.get('projectId')).toBe(OPS_ID));
    expect(new URLSearchParams(router.state.location.search).get('projectId')).toBe(OPS_ID);
  });

  it('AC-001.3/AC-003.3 replaces a link to the Removed Project ITNET (BUG-545)', async () => {
    const requests = spyOnHistory(answerEmpty);
    const { router } = renderApp(`/triage-history?projectId=${ITNET_ID}`, { user: 'pm' });
    await screen.findByText(msg('MSG04'), {}, { timeout: 5000 });
    expect(router.state.historyAction).toBe('REPLACE');
    expect(new URLSearchParams(router.state.location.search).has('projectId')).toBe(false);
    expect(screen.getByText('All managed Projects')).toBeInTheDocument();
    expect(requests).toHaveLength(1);
    expect(requests[0]?.searchParams.has('projectId')).toBe(false);
  });

  it('AC-001.4 waits for Project options before loading linked history (BUG-545)', async () => {
    const options = deferred();
    let started = false;
    server.use(
      http.get(PROJECT_OPTIONS, async () => {
        started = true;
        await options.promise;
        return HttpResponse.json<SuggestionResultProject[]>([
          { projectId: ITSUP_ID, key: 'ITSUP' },
        ]);
      }),
    );
    const requests = spyOnHistory(answerEmpty);
    const { router } = renderApp(`/triage-history?projectId=${ITSUP_ID}`);
    try {
      await waitFor(() => expect(started).toBe(true), { timeout: 5000 });
      expect(screen.getByText('Loading ...')).toBeInTheDocument();
      expect(new URLSearchParams(router.state.location.search).get('projectId')).toBe(ITSUP_ID);
      expect(requests).toHaveLength(0);
    } finally {
      options.release();
    }
    await screen.findByText(msg('MSG04'), {}, { timeout: 5000 });
    expect(requests).toHaveLength(1);
    expect(requests[0]?.searchParams.get('projectId')).toBe(ITSUP_ID);
  });

  it('AC-001.3/AC-003.3 shows MSG08 from history and only All managed Projects when options fail (BUG-545)', async () => {
    const user = userEvent.setup();
    server.use(http.get(PROJECT_OPTIONS, () => problem(500, 'MSG06')));
    const requests = spyOnHistory(() => problem(403, 'MSG08'));
    const { router } = renderApp(`/triage-history?projectId=${OPS_ID}`);
    expect(await screen.findByText(msg('MSG08'), {}, { timeout: 5000 })).toBeInTheDocument();
    expect(new URLSearchParams(router.state.location.search).get('projectId')).toBe(OPS_ID);
    expect(requests).toHaveLength(1);
    expect(requests[0]?.searchParams.get('projectId')).toBe(OPS_ID);
    await user.click(screen.getByRole('combobox', { name: 'Project' }));
    expect(optionTexts()).toEqual(['All managed Projects']);
  });

  it.each([
    [
      'projectId=00000000-0000-4000-8000-000000000201&answer=NO',
      '00000000-0000-4000-8000-000000000201',
      'All managed Projects',
      'Not solved',
    ],
    [`projectId=${ITSUP_ID}&answer=STALE`, 'STALE', 'ITSUP', 'All answers'],
    [
      'projectId=stale-project&answer=STALE',
      'stale-project',
      'All managed Projects',
      'All answers',
    ],
  ])(
    'AC-001.4 replaces stale filters before requesting history: %s',
    async (filters, stale, projectLabel, answerLabel) => {
      const requests = spyOnHistory(answerEmpty);
      const { router } = renderApp(`/triage-history?page=3&${filters}`);
      await screen.findByText(msg('MSG04'), {}, { timeout: 5000 });
      const params = new URLSearchParams(router.state.location.search);
      expect(params.has('page')).toBe(false);
      expect(params.get('projectId')).toBe(projectLabel === 'ITSUP' ? ITSUP_ID : null);
      expect(params.get('answer')).toBe(answerLabel === 'Not solved' ? 'NO' : null);
      expect(router.state.historyAction).toBe('REPLACE');
      expect(screen.queryByText(stale)).not.toBeInTheDocument();
      expect(await screen.findByText(projectLabel)).toBeInTheDocument();
      expect(screen.getByText(answerLabel)).toBeInTheDocument();
      expect(requests).toHaveLength(1);
      expect(requests[0]?.searchParams.get('page')).toBe('0');
      expect(requests[0]?.searchParams.get('projectId')).toBe(params.get('projectId'));
      expect(requests[0]?.searchParams.get('answer')).toBe(params.get('answer'));
    },
  );

  it('AC-001.5 rejects an invalid URL date range without requesting it', async () => {
    const requests = spyOnHistory(answerEmpty);
    renderApp('/triage-history?from=2026-11-02&to=2026-11-01');
    const message = await screen.findByText(msg('MSG39'), {}, { timeout: 5000 });
    expect(message).toHaveAttribute('id', 'triage-date-error');
    expect(screen.getByLabelText('Date range')).toHaveAttribute('aria-describedby', message.id);
    expect(screen.getByLabelText('To date')).toHaveAttribute('aria-describedby', message.id);
    expect(requests).toHaveLength(0);
  });

  it('AC-001.6/AC-001.8/AC-001.12 pages twenty filtered rows, then shows plain excerpts, counts, answers and safe links', async () => {
    const user = userEvent.setup();
    const { router } = renderApp(`/triage-history?projectId=${ITSUP_ID}`);
    expect(await screen.findByText('Total 25 items', {}, { timeout: 5000 })).toBeInTheDocument();
    expect(within(screen.getByRole('table')).getAllByRole('row').slice(1)).toHaveLength(20);
    await user.click(screen.getByTitle('Next Page'));
    await waitFor(() =>
      expect(within(screen.getByRole('table')).getAllByRole('row').slice(1)).toHaveLength(5),
    );
    expect(router.state.location.search).toContain('page=2');
    expect(router.state.location.search).toContain('projectId=');

    const noSuggestion = await issueRow('ITSUP-1003');
    expect(noSuggestion).toHaveTextContent('2 Tickets');
    expect(noSuggestion).toHaveTextContent('1 Wiki');
    expect(noSuggestion).toHaveTextContent('No answer');
    expect(noSuggestion).toHaveTextContent('—');
    const unsafeUrlRow = await issueRow('ITSUP-1004');
    expect(unsafeUrlRow).toHaveTextContent('Solved');
    expect(
      within(unsafeUrlRow).queryByRole('link', { name: 'ITSUP-1004' }),
    ).not.toBeInTheDocument();
    const htmlRow = await issueRow('ITSUP-1002');
    expect(htmlRow).toHaveTextContent('Not solved');
    expect(htmlRow).toHaveTextContent(SCRIPT_SUGGESTION);
    const excerpt = within(htmlRow).getByText(SCRIPT_SUGGESTION);
    expect(excerpt.childNodes).toHaveLength(1);
    expect(excerpt.firstChild?.nodeType).toBe(Node.TEXT_NODE);
    expect(excerpt.firstChild?.textContent).toBe(SCRIPT_SUGGESTION);
    expect(htmlRow.querySelector('script')).toBeNull();
  });

  it('AC-001.9 shows loading, error with retry, and empty states with filters and the old table retained', async () => {
    const user = userEvent.setup();
    let fail = true;
    server.use(http.get(LIST, () => (fail ? problem(500, 'MSG06') : undefined)));
    const requests = spyOnHistory();
    renderApp('/triage-history?answer=NONE');
    expect(await screen.findByText('Loading ...', {}, { timeout: 5000 })).toBeInTheDocument();
    await screen.findByText(msg('MSG06'));
    fail = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    const row = await issueRow('ITNET-2002');
    expect(requests).toHaveLength(2);
    expect(requests[0]?.href).toBe(requests[1]?.href);

    const next = deferred();
    let started = false;
    server.use(
      http.get(LIST, async () => {
        started = true;
        await next.promise;
        return HttpResponse.json(emptyPage);
      }),
    );
    try {
      await user.click(screen.getByRole('combobox', { name: 'Answer' }));
      await user.click(await screen.findByRole('option', { name: 'Not solved' }));
      await waitFor(() => expect(started).toBe(true));
      expect(screen.getByRole('table', { name: 'Suggestion history' })).toContainElement(row);
      expect(screen.queryByText('Loading ...')).not.toBeInTheDocument();
    } finally {
      next.release();
    }
    await screen.findByText(msg('MSG04'));
  });

  it('AC-001.10 denies a non-Project Manager before making a list request', async () => {
    const requests = spyOnHistory(answerEmpty);
    renderApp('/triage-history', { role: 'EMPLOYEE' });
    expect(await screen.findByText(msg('MSG08'), {}, { timeout: 5000 })).toBeInTheDocument();
    expect(requests).toHaveLength(0);
  });

  it('AC-001.12 rejects Jira URLs that are not HTTPS, contain credentials or cannot be parsed', async () => {
    const urls = {
      'ITSUP-1': 'https://user@jira.example/browse/ITSUP-1',
      'ITSUP-2': 'https://:password@jira.example/browse/ITSUP-2',
      'ITSUP-3': 'not a url',
      'ITSUP-4': 'http://jira.example/browse/ITSUP-4',
    };
    server.use(
      http.get(LIST, () =>
        HttpResponse.json<SuggestionResultPage>({
          ...emptyPage,
          content: Object.entries(urls).map(([issueKey, jiraIssueUrl]) => ({
            issueKey,
            jiraIssueUrl,
            project: { projectId: ITSUP_ID, key: 'ITSUP' },
            createdAt: '2026-11-01T10:00:00Z',
            ticketSourceCount: 0,
            wikiSourceCount: 0,
            suggestedSolutionExcerpt: null,
            reporterAnswer: null,
          })),
        }),
      ),
    );
    renderApp('/triage-history');
    for (const issueKey of Object.keys(urls)) {
      const row = await issueRow(issueKey);
      expect(within(row).getByText(issueKey)).toBeInTheDocument();
      expect(within(row).queryByRole('link', { name: issueKey })).not.toBeInTheDocument();
    }
  });

  it('AC-002.1/AC-002.2/AC-002.3/AC-002.4/AC-002.6/AC-002.8 shows one read-only detail at a time with its sources', async () => {
    const user = userEvent.setup();
    renderApp('/triage-history');
    const dialog = await openDetail(user, 'ITSUP-1001');
    expect(await within(dialog).findByText(VPN_SUGGESTION)).toBeInTheDocument();
    expect(dialog).toHaveTextContent('ITSUP-1001');
    expect(within(dialog).getByText('ITSUP')).toBeInTheDocument();
    expect(within(dialog).getByText('Jira project key').closest('dt')).toBeInTheDocument();
    expect(within(dialog).getByText('ITSUP').closest('dd')).toBeInTheDocument();
    expect(within(dialog).getByText('01/11/2026 17:00').closest('dd')).toBeInTheDocument();
    expect(within(dialog).getAllByRole('term')).toHaveLength(6);
    expect(within(dialog).getAllByRole('definition')).toHaveLength(6);
    expect(within(dialog).getByText(VPN_SUGGESTION).closest('dl')).toBeInTheDocument();
    expect(dialog).toHaveTextContent('Solved');

    const link = within(dialog).getByRole('link', { name: 'VPN troubleshooting' });
    expect(link).toHaveAttribute('href', '/wiki/documents/00000000-0000-4000-8000-000000000a01');
    expect(dialog).toHaveTextContent('2 Tickets');
    expect(within(dialog).queryByRole('link', { name: /Ticket/ })).not.toBeInTheDocument();
    expect(within(dialog).getByText(new RegExp(msg('MSG110')))).toBeInTheDocument();
    expect(
      within(dialog).queryByRole('link', { name: 'Archived network guide' }),
    ).not.toBeInTheDocument();
    for (const name of ['Correct class', 'Route', 'Save', 'Submit', 'Delete']) {
      expect(within(dialog).queryByRole('button', { name })).not.toBeInTheDocument();
    }

    await closeDetail(user, dialog);
    await user.click(screen.getByTitle('Next Page'));
    const second = await openDetail(user, 'ITSUP-1002');
    expect(within(second).queryByText(VPN_SUGGESTION)).not.toBeInTheDocument();
    expect(await within(second).findByText(SCRIPT_SUGGESTION)).toBeInTheDocument();

    await closeDetail(user, second);
    const empty = await openDetail(user, 'ITSUP-1003');
    expect(await within(empty).findByText('No answer')).toBeInTheDocument();
    expect(within(empty).getByText('—')).toBeInTheDocument();
  });

  it('AC-002.5 shows detail loading, 404 and retryable errors', async () => {
    const user = userEvent.setup();
    const first = deferred();
    let status = 500;
    server.use(
      http.get(`${LIST}/:issueKey`, async () => {
        await first.promise;
        return status === 500 ? problem(500, 'MSG06') : problem(404, 'MSG04');
      }),
    );
    renderApp('/triage-history');
    const dialog = await openDetail(user, 'ITSUP-1001');
    try {
      expect(within(dialog).getByText('Loading ...')).toBeInTheDocument();
    } finally {
      first.release();
    }
    await within(dialog).findByText(msg('MSG06'));
    status = 404;
    await user.click(within(dialog).getByRole('button', { name: 'Try again' }));
    expect(await within(dialog).findByText(msg('MSG04'))).toBeInTheDocument();
    expect(within(dialog).queryByRole('button', { name: 'Try again' })).not.toBeInTheDocument();
  });
});

import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import {
  getGetConsoleOverviewQueryKey,
  getListWorkspaceLoadQueryKey,
  type ConsoleOverview,
  type WorkspaceLoadList,
} from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { renderApp } from '@/test/render';
import { WORKSPACE_LOAD } from '../mocks/data';

const CONSOLE = { host: 'admin.localhost' };

function rows() {
  return within(screen.getByRole('table', { name: 'Workspaces' }))
    .getAllByRole('row')
    .slice(1);
}

function query(router: { state: { location: { search: string } } }) {
  return new URLSearchParams(router.state.location.search);
}

type Row = WorkspaceLoadList['rows'][number];

/** A company of a test's own, built from the Initech mock row. */
function company(companyName: string, overrides: Partial<Row>): Row {
  const base = WORKSPACE_LOAD.find((row) => row.siteName === 'initech') as Row;
  const siteName = companyName.toLowerCase();
  return {
    ...base,
    workspaceId: `test-${siteName}`,
    companyName,
    siteName,
    googleDomain: `${siteName}.com`,
    ...overrides,
  };
}

function flag(
  kind: 'FAILING' | 'UNKNOWN' | 'JIRA_NOT_CONNECTED',
  code: 'JOB_FAILED' | 'LOAD_UNAVAILABLE' | 'FIGURES_MISSING' | 'JIRA_NOT_CONNECTED',
  value = 0,
): Row['flags'][number] {
  return { kind, reasons: [{ code, value, limit: 0 }] };
}

function serve(loadAvailable: boolean, list: Row[]) {
  server.use(
    http.get('*/api/v1/console/workspaces', () =>
      HttpResponse.json<WorkspaceLoadList>({
        loadAvailable,
        updatedAt: '2026-12-15T09:30:00Z',
        refreshSeconds: 30,
        rows: list,
      }),
    ),
  );
}

async function rowOf(companyName: string) {
  const name = await screen.findByText(companyName, {}, { timeout: 5000 });
  return name.closest('tr') as HTMLElement;
}

/** The cell of a row under the column with this title. */
function cellOf(row: HTMLElement, column: string) {
  const index = within(screen.getByRole('table', { name: 'Workspaces' }))
    .getAllByRole('columnheader')
    .findIndex((header) => header.textContent === column);
  expect(index, `no "${column}" column`).toBeGreaterThanOrEqual(0);
  return within(row).getAllByRole('cell')[index] as HTMLElement;
}

function columnTitles() {
  return within(screen.getByRole('table', { name: 'Workspaces' }))
    .getAllByRole('columnheader')
    .map((header) => header.textContent);
}

/** Only `Date` is faked, at the list's `updatedAt`, so the age in days holds whichever clock is used. */
function atUpdatedAt() {
  vi.useFakeTimers({ toFake: ['Date'] });
  vi.setSystemTime(new Date('2026-12-15T09:30:00Z'));
  onTestFinished(() => {
    vi.useRealTimers();
  });
}

/** The setup stage of each row from top to bottom, without days and without repeats next to each other. */
function stages() {
  return rows()
    .map((row) => cellOf(row, 'Setup').textContent?.split(' · ')[0])
    .filter((stage, index, all) => stage !== all[index - 1]);
}

/** The `sort` value of every table request, in order; call `stop` when done. */
function watchSortRequests() {
  const sent: (string | null)[] = [];
  const onRequest = ({ request }: { request: Request }) => {
    const url = new URL(request.url);
    if (url.pathname === '/api/v1/console/workspaces') sent.push(url.searchParams.get('sort'));
  };
  server.events.on('request:start', onRequest);
  return { sent, stop: () => server.events.removeListener('request:start', onRequest) };
}

function companies() {
  return rows().map((row) => within(row).getAllByRole('cell')[0]?.textContent?.split(' ')[0]);
}

/** An overview that answers the Active count of `now`; the test raises it before a refresh. */
function serveOverview() {
  const now = { active: 5 };
  server.use(
    http.get('*/api/v1/console/overview', () =>
      HttpResponse.json<ConsoleOverview>({
        active: now.active,
        suspended: 1,
        failing: 1,
        pendingSignups: 4,
        signupsNeedAction: 2,
        platformStatusUrl: null,
        alertsUrl: null,
        progressPollSeconds: 3,
      }),
    ),
  );
  return now;
}

/** A table that asks for a refresh every 20 s and whose "Updated at" moves a minute on each request. */
function serveMovingTable() {
  let updatedAt = Date.parse('2026-12-15T09:30:00Z');
  server.use(
    http.get('*/api/v1/console/workspaces', () => {
      const timestamp = new Date(updatedAt).toISOString();
      updatedAt += 60_000;
      return HttpResponse.json<WorkspaceLoadList>({
        loadAvailable: true,
        updatedAt: timestamp,
        refreshSeconds: 20,
        rows: WORKSPACE_LOAD.slice(0, 1),
      });
    }),
  );
}

function fakeIntervals() {
  vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] });
  onTestFinished(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
  });
}

function activeCount(count: number) {
  return screen.findByRole(
    'link',
    { name: new RegExp(`Active Workspaces\\s*${count}`) },
    { timeout: 5000 },
  );
}

/** The `health` values of every table request, in order; call `stop` when done. */
function watchHealthRequests() {
  const sent: string[][] = [];
  const onRequest = ({ request }: { request: Request }) => {
    const url = new URL(request.url);
    if (url.pathname === '/api/v1/console/workspaces') sent.push(url.searchParams.getAll('health'));
  };
  server.events.on('request:start', onRequest);
  return { sent, stop: () => server.events.removeListener('request:start', onRequest) };
}

describe('WorkspacesPage', () => {
  beforeAll(async () => {
    await import('./WorkspacesPage');
  });

  it('AC-007.1 AC-007.4 AC-007.5 AC-007.6 AC-007.7 lists Workspaces with flag reasons, filters, sorts and refreshes', async () => {
    const user = userEvent.setup();
    let calls = 0;
    const onRequest = ({ request }: { request: Request }) => {
      if (request.url.includes('/api/v1/console/workspaces')) calls += 1;
    };
    server.events.on('request:start', onRequest);
    try {
      const { router } = renderApp('/workspaces', CONSOLE);
      const table = await screen.findByRole('table', { name: 'Workspaces' }, { timeout: 5000 });
      expect(rows().map((row) => row.textContent)).toEqual([
        expect.stringContaining('Acme Corp acme · acme.com'),
        expect.stringContaining('Globex globex · globex.com'),
        expect.stringContaining('Soylent'),
        expect.stringContaining('Wonka'),
        expect.stringContaining('Initech'),
        expect.stringContaining('Umbrella'),
      ]);
      for (const [index, health, grafana, requestsPerMinute] of [
        [0, 'Failing', 'Open', '120'],
        [1, 'Heavy', '', '410'],
      ] as const) {
        const row = rows()[index] as HTMLElement;
        expect(cellOf(row, 'Health').textContent).toBe(health);
        expect(cellOf(row, 'Grafana').textContent).toBe(grafana);
        expect(cellOf(row, 'Status').textContent).toBe('Active');
        expect(cellOf(row, 'Users').textContent).toBe('40');
        expect(cellOf(row, 'Requests / min').textContent).toBe(requestsPerMinute);
      }
      const acme = within(rows()[0] as HTMLElement);
      expect(acme.getByText('8.2 %')).toBeInTheDocument();
      expect(acme.getByText('1.5 GB')).toBeInTheDocument();
      expect(acme.getByText('Failed')).toBeInTheDocument();
      expect(acme.getByText('· 14/12/2026 16:00')).toBeInTheDocument();
      expect(acme.getByRole('link', { name: 'Open' })).toHaveAttribute('target', '_blank');
      expect(within(rows()[1] as HTMLElement).getByText('Succeeded')).toBeInTheDocument();
      expect(within(table).getByRole('row', { name: /Soylent/ })).toHaveTextContent('80.3');
      expect(within(table).queryByText(/80\.26/)).not.toBeInTheDocument();
      expect(rows()[4]).toHaveTextContent('No problem');
      expect(rows()[4]).toHaveTextContent('—');
      expect(screen.getByText('Updated at 15/12/2026 16:30')).toBeInTheDocument();

      await user.hover(within(table).getByText('Heavy'));
      expect(
        await screen.findByText(
          '410 requests per minute (limit 300); 150 jobs waiting (limit 100)',
        ),
      ).toBeInTheDocument();

      await user.click(screen.getByRole('button', { name: 'Status' }));
      await user.click(await screen.findByRole('checkbox', { name: 'Active' }));
      await waitFor(() => expect(rows()).toHaveLength(5));
      expect(screen.getByRole('button', { name: 'Status' })).toHaveTextContent('Active');
      await user.click(screen.getByRole('button', { name: 'Health' }));
      await user.click(await screen.findByRole('checkbox', { name: 'Failing' }));
      await user.click(screen.getByRole('checkbox', { name: 'No problem' }));
      await waitFor(() => expect(rows()).toHaveLength(2));
      expect(query(router).getAll('health')).toEqual(['FAILING', 'NONE']);
      await user.type(screen.getByRole('searchbox', { name: 'Search' }), 'init{Enter}');
      await waitFor(() => expect(rows()).toHaveLength(1));
      await user.click(screen.getByRole('button', { name: 'Clear filters' }));
      await waitFor(() => expect(rows()).toHaveLength(6));
      expect(router.state.location.search).toBe('');

      await user.click(screen.getByRole('columnheader', { name: /Requests \/ min/ }));
      await waitFor(() => expect(query(router).get('sort')).toBe('requestsPerMinute,asc'));
      await waitFor(() => {
        expect(rows()[0]).toHaveTextContent('Umbrella');
        expect(rows()[5]).toHaveTextContent('Globex');
      });

      const header = screen.getByRole('columnheader', { name: /Last tracker sync/ });
      await user.click(header);
      await waitFor(() => expect(query(router).get('sort')).toBe('lastSyncAt,asc'));
      await user.click(header);
      await waitFor(() => expect(query(router).get('sort')).toBe('lastSyncAt,desc'));
      // Initech and Wonka have no date: they sort last, in either order.
      await waitFor(() => expect(companies().slice(4).sort()).toEqual(['Initech', 'Wonka']));
      await user.click(header);
      await waitFor(() => expect(query(router).has('sort')).toBe(false));

      const before = calls;
      await user.click(await screen.findByRole('button', { name: /Refresh/ }));
      await waitFor(() => expect(calls).toBe(before + 1));
    } finally {
      server.events.removeListener('request:start', onRequest);
    }
  });

  it('AC-007.7 refreshes the table every refreshSeconds, and not while the tab is hidden (BUG-504)', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] });
    onTestFinished(() => {
      vi.useRealTimers();
      vi.restoreAllMocks();
    });
    let updatedAt = Date.parse('2026-12-15T09:30:00Z');
    server.use(
      http.get('*/api/v1/console/workspaces', () => {
        const timestamp = new Date(updatedAt).toISOString();
        updatedAt += 60_000;
        return HttpResponse.json<WorkspaceLoadList>({
          loadAvailable: true,
          updatedAt: timestamp,
          refreshSeconds: 20,
          rows: WORKSPACE_LOAD.slice(0, 1),
        });
      }),
    );
    const { queryClient } = renderApp('/workspaces', CONSOLE);
    const workspaceLoad = { queryKey: getListWorkspaceLoadQueryKey() };
    await screen.findByText('Updated at 15/12/2026 16:30', {}, { timeout: 5000 });

    act(() => {
      vi.advanceTimersByTime(19_999);
    });
    expect(queryClient.isFetching(workspaceLoad)).toBe(0);
    act(() => {
      vi.advanceTimersByTime(1);
    });
    expect(queryClient.isFetching(workspaceLoad)).toBe(1);
    await screen.findByText('Updated at 15/12/2026 16:31');

    const visibility = vi.spyOn(document, 'visibilityState', 'get').mockReturnValue('hidden');
    act(() => {
      vi.advanceTimersByTime(60_000);
    });
    expect(queryClient.isFetching(workspaceLoad)).toBe(0);
    expect(screen.getByText('Updated at 15/12/2026 16:31')).toBeInTheDocument();

    visibility.mockReturnValue('visible');
    act(() => {
      vi.advanceTimersByTime(20_000);
    });
    expect(queryClient.isFetching(workspaceLoad)).toBe(1);
    await screen.findByText('Updated at 15/12/2026 16:32');
  });

  it('AC-007.1 AC-007.8 shows the error state, tries again and degrades to "—" without load figures', async () => {
    const user = userEvent.setup();
    let calls = 0;
    server.use(
      http.get(
        '*/api/v1/console/workspaces',
        () => {
          calls += 1;
          return problem(500, 'MSG06');
        },
        { once: true },
      ),
      http.get('*/api/v1/console/workspaces', () => {
        calls += 1;
        return HttpResponse.json<WorkspaceLoadList>({
          loadAvailable: false,
          updatedAt: '2026-12-15T09:30:00Z',
          refreshSeconds: 30,
          rows: [
            {
              ...(WORKSPACE_LOAD.find((row) => row.siteName === 'initech') as Row),
              requestsPerMinute: null,
              errorRate: null,
              activeUsers24h: null,
              jobsWaiting: null,
              jobsFailed24h: null,
              aiCallsToday: null,
              aiCallsFailedToday: null,
              storageBytes: null,
              setupStage: null,
              lastSignInAt: null,
              activeUsers7d: 0,
              flags: [flag('UNKNOWN', 'LOAD_UNAVAILABLE')],
            },
          ],
        });
      }),
    );
    renderApp('/workspaces', CONSOLE);
    await user.click(await screen.findByRole('button', { name: 'Try again' }, { timeout: 5000 }));
    await waitFor(() => expect(calls).toBe(2));
    expect(
      await screen.findByText('Load figures are unavailable. Try again later.'),
    ).toBeInTheDocument();
    expect(within(rows()[0] as HTMLElement).getAllByText('—')).toHaveLength(9);
    expect(rows()[0]).toHaveTextContent('Initech initech · initech.com');
  });

  it('AC-007.1 shows one error box when the counts and the table both fail, and Try again reloads both (BUG-803)', async () => {
    const user = userEvent.setup();
    let fails = true;
    server.use(
      http.get('*/api/v1/console/overview', () => (fails ? problem(500, 'MSG06') : undefined)),
      http.get('*/api/v1/console/workspaces', () => (fails ? problem(500, 'MSG06') : undefined)),
    );
    const { queryClient } = renderApp('/workspaces', CONSOLE);

    await screen.findByRole('alert', {}, { timeout: 5000 });
    await waitFor(() => expect(queryClient.isFetching()).toBe(0), { timeout: 5000 });
    expect(screen.getAllByRole('alert')).toHaveLength(1);

    fails = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(
      await screen.findByRole('table', { name: 'Workspaces' }, { timeout: 5000 }),
    ).toBeInTheDocument();
    expect(await screen.findByText('Active Workspaces')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Try again' })).not.toBeInTheDocument();
  });

  it('AC-007.4 explains Unknown and Jira not connected on hover', async () => {
    const user = userEvent.setup();
    serve(true, [
      company('Soylent', { flags: [flag('UNKNOWN', 'FIGURES_MISSING')] }),
      company('Wonka', { flags: [flag('JIRA_NOT_CONNECTED', 'JIRA_NOT_CONNECTED')] }),
    ]);
    renderApp('/workspaces', CONSOLE);

    const unknown = cellOf(await rowOf('Soylent'), 'Health');
    expect(unknown).toHaveTextContent('Unknown');
    await user.hover(within(unknown).getByText('Unknown'));
    expect(await screen.findByText('Some figures of this company are missing')).toBeInTheDocument();

    const notConnected = cellOf(await rowOf('Wonka'), 'Health');
    expect(notConnected).toHaveTextContent('Jira not connected');
    await user.hover(within(notConnected).getByText('Jira not connected'));
    expect(await screen.findByText('This company has not connected Jira')).toBeInTheDocument();
  });

  it('AC-007.11 reads Unknown for one company with a missing figure and leaves the others as they are', async () => {
    serve(true, [
      company('Soylent', { jobsWaiting: null, flags: [flag('UNKNOWN', 'FIGURES_MISSING')] }),
      company('Hooli', { flags: [] }),
    ]);
    renderApp('/workspaces', CONSOLE);

    const missing = await rowOf('Soylent');
    expect(cellOf(missing, 'Health')).toHaveTextContent('Unknown');
    expect(cellOf(missing, 'Jobs waiting')).toHaveTextContent('—');
    expect(cellOf(missing, 'Requests / min')).toHaveTextContent('60');
    expect(cellOf(missing, 'Jobs failed 24 h')).toHaveTextContent('0');
    expect(cellOf(await rowOf('Hooli'), 'Health')).toHaveTextContent('No problem');
    expect(
      screen.queryByText('Load figures are unavailable. Try again later.'),
    ).not.toBeInTheDocument();
  });

  it('AC-007.3 shows a dash under Health for a suspended Workspace', async () => {
    serve(true, [
      company('Umbrella', { status: 'SUSPENDED', flags: [] }),
      company('Hooli', { status: 'ACTIVE', flags: [] }),
    ]);
    renderApp('/workspaces', CONSOLE);

    expect(cellOf(await rowOf('Umbrella'), 'Health').textContent).toBe('—');
    expect(cellOf(await rowOf('Hooli'), 'Health').textContent).toBe('No problem');
  });

  it('AC-007.6 filters by Unknown and Jira not connected', async () => {
    const user = userEvent.setup();
    const requests = watchHealthRequests();
    try {
      renderApp('/workspaces', CONSOLE);
      await screen.findByRole('table', { name: 'Workspaces' }, { timeout: 5000 });
      await user.click(screen.getByRole('button', { name: 'Health' }));
      await screen.findByRole('checkbox', { name: 'Failing' });
      expect(
        screen.getAllByRole('checkbox').map((box) => box.closest('label')?.textContent),
      ).toEqual(['Failing', 'Heavy', 'Unknown', 'Jira not connected', 'No problem']);

      await user.click(screen.getByRole('checkbox', { name: 'Unknown' }));
      await waitFor(() => expect(companies()).toEqual(['Soylent']));
      await user.click(screen.getByRole('checkbox', { name: 'Jira not connected' }));
      await waitFor(() => expect(companies()).toEqual(['Soylent', 'Wonka']));
      expect(requests.sent.at(-1)).toEqual(['UNKNOWN', 'JIRA_NOT_CONNECTED']);
    } finally {
      requests.stop();
    }
  });

  it('AC-007.6 leaves Suspended, Unknown and Jira not connected out of No problem', async () => {
    const user = userEvent.setup();
    const { router } = renderApp('/workspaces', CONSOLE);
    await screen.findByRole('table', { name: 'Workspaces' }, { timeout: 5000 });
    await user.click(screen.getByRole('button', { name: 'Health' }));
    await user.click(await screen.findByRole('checkbox', { name: 'No problem' }));
    await waitFor(() => expect(query(router).getAll('health')).toEqual(['NONE']));
    await waitFor(() => expect(companies()).toEqual(['Initech']));
  });

  it('AC-007.6 keeps the new health values in the address', async () => {
    const user = userEvent.setup();
    const requests = watchHealthRequests();
    try {
      const { router } = renderApp('/workspaces?health=UNKNOWN&health=JIRA_NOT_CONNECTED', CONSOLE);
      await screen.findByRole('table', { name: 'Workspaces' }, { timeout: 5000 });
      expect(screen.getByRole('button', { name: 'Health' })).toHaveTextContent(
        'Unknown, Jira not connected',
      );
      expect(requests.sent.at(-1)).toEqual(['UNKNOWN', 'JIRA_NOT_CONNECTED']);
      expect(rows()).toHaveLength(2);

      await user.click(screen.getByRole('button', { name: 'Clear filters' }));
      await waitFor(() => expect(rows()).toHaveLength(6));
      expect(router.state.location.search).toBe('');
    } finally {
      requests.stop();
    }
  });

  it('AC-007.8 reads Unknown when the load figures are unavailable', async () => {
    const user = userEvent.setup();
    const noFigures: Partial<Row> = {
      requestsPerMinute: null,
      errorRate: null,
      activeUsers24h: null,
      jobsWaiting: null,
      jobsFailed24h: null,
      aiCallsToday: null,
      aiCallsFailedToday: null,
      setupStage: null,
      storageBytes: null,
      lastSyncAt: null,
      lastSyncResult: null,
    };
    serve(false, [
      company('Hooli', { ...noFigures, flags: [flag('UNKNOWN', 'LOAD_UNAVAILABLE')] }),
      company('Umbrella', { ...noFigures, status: 'SUSPENDED', flags: [] }),
    ]);
    renderApp('/workspaces', CONSOLE);

    const active = await rowOf('Hooli');
    expect(cellOf(active, 'Health')).toHaveTextContent('Unknown');
    const suspended = await rowOf('Umbrella');
    expect(cellOf(suspended, 'Health').textContent).toBe('—');
    expect(
      within(screen.getByRole('table', { name: 'Workspaces' })).queryByText('No problem'),
    ).not.toBeInTheDocument();
    expect(screen.getByText('Load figures are unavailable. Try again later.')).toBeInTheDocument();
    expect(within(active).getByRole('button', { name: 'Suspend' })).toBeEnabled();
    expect(within(suspended).getByRole('button', { name: 'Reactivate' })).toBeEnabled();

    await user.hover(within(cellOf(active, 'Health')).getByText('Unknown'));
    expect(await screen.findByText('Load figures are unavailable')).toBeInTheDocument();
  });

  it('AC-007.12 shows Failing and Jira not connected together', async () => {
    const user = userEvent.setup();
    serve(true, [
      company('Hooli', {
        jobsFailed24h: 2,
        lastSyncAt: null,
        lastSyncResult: null,
        flags: [flag('FAILING', 'JOB_FAILED', 2), flag('JIRA_NOT_CONNECTED', 'JIRA_NOT_CONNECTED')],
      }),
    ]);
    renderApp('/workspaces', CONSOLE);

    const row = await rowOf('Hooli');
    const health = cellOf(row, 'Health');
    expect(health).toHaveTextContent(/Failing.*Jira not connected/);
    expect(cellOf(row, 'Last tracker sync')).toHaveTextContent('—');
    await user.hover(within(health).getByText('Failing'));
    expect(await screen.findByText('2 job(s) failed in 24 hours')).toBeInTheDocument();
    await user.hover(within(health).getByText('Jira not connected'));
    expect(await screen.findByText('This company has not connected Jira')).toBeInTheDocument();
  });

  it('AC-007.7 refreshes the counts with the table', async () => {
    fakeIntervals();
    const now = serveOverview();
    serveMovingTable();
    const { queryClient } = renderApp('/workspaces', CONSOLE);
    const overview = { queryKey: getGetConsoleOverviewQueryKey() };
    await screen.findByText('Updated at 15/12/2026 16:30', {}, { timeout: 5000 });
    await activeCount(5);

    act(() => {
      vi.advanceTimersByTime(19_999);
    });
    expect(queryClient.isFetching(overview)).toBe(0);
    now.active = 6;
    act(() => {
      vi.advanceTimersByTime(1);
    });
    expect(queryClient.isFetching(overview)).toBe(1);
    await activeCount(6);
    await screen.findByText('Updated at 15/12/2026 16:31');
  });

  it('AC-007.7 the Refresh button refreshes both', async () => {
    const user = userEvent.setup();
    const now = serveOverview();
    const calls = { overview: 0, workspaces: 0 };
    const onRequest = ({ request }: { request: Request }) => {
      const { pathname } = new URL(request.url);
      if (pathname === '/api/v1/console/overview') calls.overview += 1;
      if (pathname === '/api/v1/console/workspaces') calls.workspaces += 1;
    };
    server.events.on('request:start', onRequest);
    try {
      const { queryClient } = renderApp('/workspaces', CONSOLE);
      await screen.findByRole('table', { name: 'Workspaces' }, { timeout: 5000 });
      await activeCount(5);
      await waitFor(() => expect(queryClient.isFetching()).toBe(0));
      const before = { ...calls };
      now.active = 6;

      await user.click(screen.getByRole('button', { name: /Refresh/ }));

      await waitFor(() => expect(calls.overview).toBe(before.overview + 1));
      await activeCount(6);
      await waitFor(() => expect(queryClient.isFetching()).toBe(0));
      expect(calls).toEqual({
        overview: before.overview + 1,
        workspaces: before.workspaces + 1,
      });
    } finally {
      server.events.removeListener('request:start', onRequest);
    }
  });

  it('AC-007.7 does not refresh while the tab is hidden', async () => {
    fakeIntervals();
    const now = serveOverview();
    serveMovingTable();
    const { queryClient } = renderApp('/workspaces', CONSOLE);
    const overview = { queryKey: getGetConsoleOverviewQueryKey() };
    await screen.findByText('Updated at 15/12/2026 16:30', {}, { timeout: 5000 });
    await activeCount(5);

    const visibility = vi.spyOn(document, 'visibilityState', 'get').mockReturnValue('hidden');
    now.active = 6;
    act(() => {
      vi.advanceTimersByTime(60_000);
    });
    expect(queryClient.isFetching(overview)).toBe(0);
    expect(screen.getByRole('link', { name: /Active Workspaces\s*5/ })).toBeInTheDocument();

    visibility.mockReturnValue('visible');
    act(() => {
      vi.advanceTimersByTime(20_000);
    });
    expect(queryClient.isFetching(overview)).toBe(1);
    await activeCount(6);
  });

  it('AC-007.9 puts the Grafana link next to Health', async () => {
    const grafanaUrl = 'https://grafana.example.test/d/tenant-load?var-site=hooli';
    serve(true, [company('Hooli', { grafanaUrl, flags: [] })]);
    renderApp('/workspaces', CONSOLE);

    const row = await rowOf('Hooli');
    const headers = within(screen.getByRole('table', { name: 'Workspaces' }))
      .getAllByRole('columnheader')
      .map((header) => header.textContent);
    expect(headers.indexOf('Grafana')).toBe(headers.indexOf('Health') + 1);
    const link = within(cellOf(row, 'Grafana')).getByRole('link', { name: 'Open' });
    expect(link).toHaveAttribute('href', grafanaUrl);
    expect(link).toHaveAttribute('target', '_blank');
  });

  it('AC-007.13 shows the latest step with the days since creation', async () => {
    atUpdatedAt();
    serve(true, [
      company('Hooli', { setupStage: 'APPROVED', createdAt: '2026-12-13T09:00:00Z' }),
      company('Wonka', { setupStage: 'ADMIN_SIGNED_IN', createdAt: '2026-12-10T09:30:00Z' }),
      company('Soylent', { setupStage: 'JIRA_CONNECTED', createdAt: '2026-12-03T00:00:00Z' }),
    ]);
    renderApp('/workspaces', CONSOLE);

    expect(cellOf(await rowOf('Hooli'), 'Setup').textContent).toBe('Approved · 2 days');
    expect(cellOf(await rowOf('Wonka'), 'Setup').textContent).toBe('Admin signed in · 5 days');
    expect(cellOf(await rowOf('Soylent'), 'Setup').textContent).toBe('Jira connected · 12 days');
  });

  it('AC-007.13 reads Set up without days', async () => {
    serve(true, [company('Hooli', { setupStage: 'SET_UP', createdAt: '2026-01-05T09:00:00Z' })]);
    renderApp('/workspaces', CONSOLE);

    expect(cellOf(await rowOf('Hooli'), 'Setup').textContent).toBe('Set up');
  });

  it('AC-007.13 sorts by setup stage', async () => {
    const user = userEvent.setup();
    const { router } = renderApp('/workspaces', CONSOLE);
    await screen.findByRole('table', { name: 'Workspaces' }, { timeout: 5000 });
    const header = screen.getByRole('columnheader', { name: /Setup/ });

    await user.click(header);
    await waitFor(() => expect(query(router).get('sort')).toBe('setupStage,asc'));
    await waitFor(() =>
      expect(stages()).toEqual([
        'Approved',
        'Admin signed in',
        'Jira connected',
        'Set up',
        'Unknown',
      ]),
    );

    await user.click(header);
    await waitFor(() => expect(query(router).get('sort')).toBe('setupStage,desc'));
    await waitFor(() =>
      expect(stages()).toEqual([
        'Set up',
        'Jira connected',
        'Admin signed in',
        'Approved',
        'Unknown',
      ]),
    );
  });

  it('AC-007.14 reads Unknown for a stage that could not be read', async () => {
    serve(true, [
      company('Hooli', { setupStage: null, createdAt: '2026-12-13T09:00:00Z' }),
      company('Wonka', { setupStage: null, createdAt: null }),
    ]);
    renderApp('/workspaces', CONSOLE);

    expect(cellOf(await rowOf('Hooli'), 'Setup').textContent).toBe('Unknown');
    expect(cellOf(await rowOf('Wonka'), 'Setup').textContent).toBe('Unknown');
  });

  it('AC-007.1 shows the last sign-in and the 7-day number', async () => {
    serve(true, [company('Hooli', { lastSignInAt: '2026-12-14T09:00:00Z', activeUsers7d: 18 })]);
    renderApp('/workspaces', CONSOLE);

    const row = await rowOf('Hooli');
    expect(cellOf(row, 'Last sign-in').textContent).toBe('14/12/2026 16:00');
    expect(cellOf(row, 'Signed in 7 days').textContent).toBe('18');
  });

  it('AC-007.1 shows successful and failed AI calls', async () => {
    serve(true, [
      company('Hooli', { aiCallsToday: 120, aiCallsFailedToday: 3 }),
      company('Wonka', { aiCallsToday: 0, aiCallsFailedToday: 2 }),
      company('Soylent', { aiCallsToday: 120, aiCallsFailedToday: 0 }),
    ]);
    renderApp('/workspaces', CONSOLE);

    expect(cellOf(await rowOf('Hooli'), 'AI calls today').textContent).toBe('120, 3 failed');
    expect(cellOf(await rowOf('Wonka'), 'AI calls today').textContent).toBe('0, 2 failed');
    expect(cellOf(await rowOf('Soylent'), 'AI calls today').textContent).toBe('120');
  });

  it('AC-007.1 AC-007.15 shows a dash when there is no sign-in or figure', async () => {
    serve(true, [
      company('Hooli', { lastSignInAt: null, activeUsers7d: 0 }),
      company('Wonka', { lastSignInAt: null, activeUsers7d: null }),
      company('Soylent', { aiCallsToday: null, aiCallsFailedToday: null }),
    ]);
    renderApp('/workspaces', CONSOLE);

    const nobody = await rowOf('Hooli');
    expect(cellOf(nobody, 'Last sign-in').textContent).toBe('—');
    expect(cellOf(nobody, 'Signed in 7 days').textContent).toBe('0');
    const unread = await rowOf('Wonka');
    expect(cellOf(unread, 'Last sign-in').textContent).toBe('—');
    expect(cellOf(unread, 'Signed in 7 days').textContent).toBe('—');
    expect(cellOf(await rowOf('Soylent'), 'AI calls today').textContent).toBe('—');
  });

  it('AC-007.1 puts the new columns in their places', async () => {
    renderApp('/workspaces', CONSOLE);
    await screen.findByRole('table', { name: 'Workspaces' }, { timeout: 5000 });

    const titles = columnTitles();
    expect(titles[titles.indexOf('Grafana') + 1]).toBe('Setup');
    const users = titles.indexOf('Users');
    expect(titles.slice(users + 1, users + 3)).toEqual(['Last sign-in', 'Signed in 7 days']);
    expect(titles.filter((title) => title?.includes('AI'))).toHaveLength(1);
  });

  it('AC-007.5 sorts by the last sign-in and the 7-day number', async () => {
    const user = userEvent.setup();
    const requests = watchSortRequests();
    try {
      const { router } = renderApp('/workspaces', CONSOLE);
      await screen.findByRole('table', { name: 'Workspaces' }, { timeout: 5000 });

      for (const [title, sort] of [
        [/Last sign-in/, 'lastSignInAt,asc'],
        [/Signed in 7 days/, 'activeUsers7d,asc'],
      ] as const) {
        await user.click(screen.getByRole('columnheader', { name: title }));
        await waitFor(() => expect(query(router).get('sort')).toBe(sort));
        await waitFor(() => expect(requests.sent.at(-1)).toBe(sort));
      }
    } finally {
      requests.stop();
    }
  });

  it('edge 1 counts only whole days since the creation', async () => {
    atUpdatedAt();
    serve(true, [
      company('Hooli', { setupStage: 'APPROVED', createdAt: '2026-12-14T09:30:01Z' }),
      company('Wonka', { setupStage: 'APPROVED', createdAt: '2026-12-14T09:30:00Z' }),
      company('Soylent', { setupStage: 'APPROVED', createdAt: '2026-12-13T09:30:01Z' }),
    ]);
    renderApp('/workspaces', CONSOLE);

    expect(cellOf(await rowOf('Hooli'), 'Setup').textContent).toBe('Approved · 0 days');
    expect(cellOf(await rowOf('Wonka'), 'Setup').textContent).toBe('Approved · 1 day');
    expect(cellOf(await rowOf('Soylent'), 'Setup').textContent).toBe('Approved · 1 day');
  });

  it('edge 2 keeps the sign-ins when the load figures are unavailable', async () => {
    serve(false, [
      company('Hooli', {
        setupStage: null,
        lastSignInAt: '2026-12-14T09:00:00Z',
        activeUsers7d: 18,
        requestsPerMinute: null,
        errorRate: null,
        activeUsers24h: null,
        jobsWaiting: null,
        jobsFailed24h: null,
        aiCallsToday: null,
        aiCallsFailedToday: null,
        storageBytes: null,
        lastSyncAt: null,
        lastSyncResult: null,
        flags: [flag('UNKNOWN', 'LOAD_UNAVAILABLE')],
      }),
    ]);
    renderApp('/workspaces', CONSOLE);

    const row = await rowOf('Hooli');
    expect(cellOf(row, 'Setup').textContent).toBe('Unknown');
    expect(cellOf(row, 'AI calls today').textContent).toBe('—');
    expect(cellOf(row, 'Last sign-in').textContent).toBe('14/12/2026 16:00');
    expect(cellOf(row, 'Signed in 7 days').textContent).toBe('18');
  });
});

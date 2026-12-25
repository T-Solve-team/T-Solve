import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import { getListWorkspaceLoadQueryKey, type WorkspaceLoadList } from '@/shared/api';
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
        expect.stringContaining('Acme Corp acme · acme.comFailingActive40120'),
        expect.stringContaining('Globex globex · globex.comHeavyActive40410'),
        expect.stringContaining('Initech'),
        expect.stringContaining('Umbrella'),
      ]);
      const acme = within(rows()[0] as HTMLElement);
      expect(acme.getByText('8.2 %')).toBeInTheDocument();
      expect(acme.getByText('1.5 GB')).toBeInTheDocument();
      expect(acme.getByText('Failed')).toBeInTheDocument();
      expect(acme.getByText('· 14/12/2026 16:00')).toBeInTheDocument();
      expect(acme.getByRole('link', { name: 'Open' })).toHaveAttribute('target', '_blank');
      expect(within(rows()[1] as HTMLElement).getByText('Succeeded')).toBeInTheDocument();
      expect(rows()[2]).toHaveTextContent('No problem');
      expect(rows()[2]).toHaveTextContent('—');
      expect(screen.getByText('Updated at 15/12/2026 16:30')).toBeInTheDocument();

      await user.hover(within(table).getByText('Heavy'));
      expect(
        await screen.findByText(
          '410 requests per minute (limit 300); 150 jobs waiting (limit 100)',
        ),
      ).toBeInTheDocument();

      await user.click(screen.getByRole('button', { name: 'Status' }));
      await user.click(await screen.findByRole('checkbox', { name: 'Active' }));
      await waitFor(() => expect(rows()).toHaveLength(3));
      expect(screen.getByRole('button', { name: 'Status' })).toHaveTextContent('Active');
      await user.click(screen.getByRole('button', { name: 'Health' }));
      await user.click(await screen.findByRole('checkbox', { name: 'Failing' }));
      await user.click(screen.getByRole('checkbox', { name: 'No problem' }));
      await waitFor(() => expect(rows()).toHaveLength(2));
      expect(query(router).getAll('health')).toEqual(['FAILING', 'NONE']);
      await user.type(screen.getByRole('searchbox', { name: 'Search' }), 'init{Enter}');
      await waitFor(() => expect(rows()).toHaveLength(1));
      await user.click(screen.getByRole('button', { name: 'Clear filters' }));
      await waitFor(() => expect(rows()).toHaveLength(4));
      expect(router.state.location.search).toBe('');

      await user.click(screen.getByRole('columnheader', { name: /Requests \/ min/ }));
      await waitFor(() => expect(query(router).get('sort')).toBe('requestsPerMinute,asc'));
      await waitFor(() => {
        expect(rows()[0]).toHaveTextContent('Umbrella');
        expect(rows()[3]).toHaveTextContent('Globex');
      });

      const header = screen.getByRole('columnheader', { name: /Last tracker sync/ });
      await user.click(header);
      await waitFor(() => expect(query(router).get('sort')).toBe('lastSyncAt,asc'));
      await user.click(header);
      await waitFor(() => expect(query(router).get('sort')).toBe('lastSyncAt,desc'));
      await waitFor(() => expect(rows()[3]).toHaveTextContent('Initech'));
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
              ...(WORKSPACE_LOAD[2] as WorkspaceLoadList['rows'][number]),
              requestsPerMinute: null,
              errorRate: null,
              activeUsers24h: null,
              jobsWaiting: null,
              jobsFailed24h: null,
              aiCallsToday: null,
              storageBytes: null,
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
    expect(within(rows()[0] as HTMLElement).getAllByText('—')).toHaveLength(8);
    expect(rows()[0]).toHaveTextContent('Initech initech · initech.com');
  });
});

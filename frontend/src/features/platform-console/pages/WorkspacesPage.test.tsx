import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import type { WorkspaceLoadList } from '@/shared/api';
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

  it('AC-007.1 lists every Workspace with its figures in the backend order, linking to Grafana', async () => {
    renderApp('/workspaces', CONSOLE);
    await screen.findByRole('table', { name: 'Workspaces' }, { timeout: 5000 });
    expect(rows().map((row) => row.textContent)).toEqual([
      expect.stringContaining('Acme Corp · acme · acme.comFailingActive40120'),
      expect.stringContaining('Globex · globex · globex.comHeavyActive40410'),
      expect.stringContaining('Initech'),
      expect.stringContaining('Umbrella'),
    ]);
    const acme = within(rows()[0] as HTMLElement);
    expect(acme.getByText('8.2 %')).toBeInTheDocument();
    expect(acme.getByText('1.5 GB')).toBeInTheDocument();
    expect(acme.getByText('14/12/2026 16:00 · Failed')).toBeInTheDocument();
    expect(acme.getByRole('link', { name: 'Open' })).toHaveAttribute('target', '_blank');
    expect(within(rows()[1] as HTMLElement).getByText(/· Succeeded$/)).toBeInTheDocument();
    expect(rows()[2]).toHaveTextContent('—');
    expect(screen.getByText('Updated at 15/12/2026 16:30')).toBeInTheDocument();
  });

  it('AC-007.4 shows each reason of a flag with its value and limit on hover', async () => {
    const user = userEvent.setup();
    renderApp('/workspaces', CONSOLE);
    await user.hover(await screen.findByText('Heavy', {}, { timeout: 5000 }));
    expect(
      await screen.findByText('410 requests per minute (limit 300); 150 jobs waiting (limit 100)'),
    ).toBeInTheDocument();
  });

  it('AC-007.6 filters by problem and status and searches company or site name', async () => {
    const user = userEvent.setup();
    const { router } = renderApp('/workspaces?filter=SUSPENDED', CONSOLE);
    await screen.findByRole('table', { name: 'Workspaces' }, { timeout: 5000 });
    expect(rows()).toHaveLength(1);
    await user.click(screen.getByText('Has a problem'));
    await waitFor(() => expect(rows()).toHaveLength(2));
    await user.click(screen.getByText('All'));
    await waitFor(() => expect(rows()).toHaveLength(4));
    expect(query(router).has('filter')).toBe(false);
    await user.type(screen.getByRole('searchbox'), 'glob{Enter}');
    await waitFor(() => expect(rows()).toHaveLength(1));
    expect(query(router).get('q')).toBe('glob');
  });

  it('AC-007.5 sorts by a clicked column and back to the default order', async () => {
    const user = userEvent.setup();
    const { router } = renderApp('/workspaces', CONSOLE);
    await screen.findByRole('table', { name: 'Workspaces' }, { timeout: 5000 });
    const header = screen.getByRole('columnheader', { name: /Last Jira sync/ });
    await user.click(header);
    await waitFor(() => expect(query(router).get('sort')).toBe('lastSyncAt,asc'));
    await user.click(header);
    await waitFor(() => expect(query(router).get('sort')).toBe('lastSyncAt,desc'));
    expect(rows()[3]).toHaveTextContent('Initech');
    await user.click(header);
    await waitFor(() => expect(query(router).has('sort')).toBe(false));
  });

  it('AC-007.7 refreshes at once with Refresh', async () => {
    const user = userEvent.setup();
    let calls = 0;
    server.events.on('request:start', ({ request }) => {
      if (request.url.includes('/api/v1/console/workspaces')) calls += 1;
    });
    renderApp('/workspaces', CONSOLE);
    await screen.findByRole('table', { name: 'Workspaces' }, { timeout: 5000 });
    await user.click(await screen.findByRole('button', { name: /Refresh/ }));
    await waitFor(() => expect(calls).toBe(2));
    server.events.removeAllListeners();
  });

  it('AC-007.8 keeps the catalog columns and shows "—" and the banner without load figures', async () => {
    server.use(
      http.get('*/api/v1/console/workspaces', () =>
        HttpResponse.json<WorkspaceLoadList>({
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
        }),
      ),
    );
    renderApp('/workspaces', CONSOLE);
    expect(
      await screen.findByText(
        'Load figures are unavailable. Try again later.',
        {},
        { timeout: 5000 },
      ),
    ).toBeInTheDocument();
    expect(within(rows()[0] as HTMLElement).getAllByText('—')).toHaveLength(8);
    expect(rows()[0]).toHaveTextContent('Initech · initech · initech.com');
  });

  it('AC-007.1 shows the error state and tries again', async () => {
    const user = userEvent.setup();
    let calls = 0;
    server.use(
      http.get('*/api/v1/console/workspaces', () => {
        calls += 1;
        return problem(500, 'MSG06');
      }),
    );
    renderApp('/workspaces', CONSOLE);
    await user.click(await screen.findByRole('button', { name: 'Try again' }, { timeout: 5000 }));
    await waitFor(() => expect(calls).toBe(2));
  });
});

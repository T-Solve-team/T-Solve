import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import type { ConsoleOverview } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { renderApp } from '@/test/render';

const CONSOLE = { host: 'admin.localhost' };

describe('OverviewCounts', () => {
  beforeAll(async () => {
    await import('../pages/WorkspacesPage');
  });

  it('AC-006.1 opens on the Workspaces with the four counts on top, each opening its filtered list', async () => {
    const user = userEvent.setup();
    const { router } = renderApp('/', CONSOLE);
    await screen.findByRole('heading', { level: 1, name: 'Workspaces' }, { timeout: 5000 });
    expect(router.state.location.pathname).toBe('/workspaces');
    await screen.findByText('Active Workspaces', {}, { timeout: 5000 });
    expect(screen.getByRole('link', { name: /Active Workspaces\s*3/ })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /Suspended Workspaces\s*1/ })).toHaveAttribute(
      'href',
      '/workspaces?status=SUSPENDED',
    );
    expect(screen.getByRole('link', { name: /Failing Workspaces\s*1/ })).toHaveAttribute(
      'href',
      '/workspaces?health=FAILING',
    );
    expect(screen.getByRole('link', { name: /Sign-ups waiting\s*3/ })).toHaveAttribute(
      'href',
      '/signups',
    );
    await user.click(screen.getByRole('link', { name: /Active Workspaces/ }));
    await waitFor(() => expect(router.state.location.search).toBe('?status=ACTIVE'));
  });

  it('AC-006.1 AC-006.2 shows the error state, tries again and shows "—" for Failing when Prometheus cannot be reached', async () => {
    const user = userEvent.setup();
    let calls = 0;
    server.use(
      http.get(
        '*/api/v1/console/overview',
        () => {
          calls += 1;
          return problem(500, 'MSG06');
        },
        { once: true },
      ),
      http.get('*/api/v1/console/overview', () => {
        calls += 1;
        return HttpResponse.json<ConsoleOverview>({
          active: 3,
          suspended: 1,
          failing: null,
          pendingSignups: 0,
        });
      }),
    );
    renderApp('/', CONSOLE);
    await user.click(await screen.findByRole('button', { name: 'Try again' }, { timeout: 5000 }));
    await waitFor(() => expect(calls).toBe(2));
    expect(await screen.findByRole('link', { name: /Failing Workspaces\s*—/ })).toBeInTheDocument();
  });
});

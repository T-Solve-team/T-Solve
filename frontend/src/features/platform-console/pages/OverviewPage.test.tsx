import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import type { ConsoleOverview } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { renderApp } from '@/test/render';

const CONSOLE = { host: 'admin.localhost' };

describe('OverviewPage', () => {
  beforeAll(async () => {
    await import('./OverviewPage');
  });

  it('AC-006.1 shows the four counts, each opening its filtered list', async () => {
    const user = userEvent.setup();
    const { router } = renderApp('/', CONSOLE);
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

  it('AC-006.2 shows "—" for Failing when Prometheus cannot be reached', async () => {
    server.use(
      http.get('*/api/v1/console/overview', () =>
        HttpResponse.json<ConsoleOverview>({
          active: 3,
          suspended: 1,
          failing: null,
          pendingSignups: 0,
        }),
      ),
    );
    renderApp('/', CONSOLE);
    expect(
      await screen.findByRole('link', { name: /Failing Workspaces\s*—/ }, { timeout: 5000 }),
    ).toBeInTheDocument();
  });

  it('AC-006.1 shows the error state and tries again', async () => {
    const user = userEvent.setup();
    let calls = 0;
    server.use(
      http.get('*/api/v1/console/overview', () => {
        calls += 1;
        return problem(500, 'MSG06');
      }),
    );
    renderApp('/', CONSOLE);
    await user.click(await screen.findByRole('button', { name: 'Try again' }, { timeout: 5000 }));
    await waitFor(() => expect(calls).toBe(2));
  });
});

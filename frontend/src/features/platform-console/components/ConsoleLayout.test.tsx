import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import type { ConsoleOverview } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { renderApp } from '@/test/render';

const CONSOLE = { host: 'admin.localhost' };
const STATUS_URL = 'https://grafana.example.test/d/tsolve-platform';
const ALERTS_URL = 'https://grafana.example.test/alerting/list';

function overview(addresses: boolean): ConsoleOverview {
  return {
    active: 5,
    suspended: 1,
    failing: 1,
    pendingSignups: 4,
    signupsNeedAction: 2,
    platformStatusUrl: addresses ? STATUS_URL : null,
    alertsUrl: addresses ? ALERTS_URL : null,
  };
}

function menu() {
  return within(screen.getByRole('menu', { name: 'Console menu' }));
}

async function expectGrafanaLinks() {
  const status = await screen.findByRole('link', { name: 'Platform status' }, { timeout: 5000 });
  const alerts = menu().getByRole('link', { name: 'Alerts' });
  expect(menu().getByRole('link', { name: 'Platform status' })).toBe(status);
  expect(status).toHaveAttribute('href', STATUS_URL);
  expect(status).toHaveAttribute('target', '_blank');
  expect(alerts).toHaveAttribute('href', ALERTS_URL);
  expect(alerts).toHaveAttribute('target', '_blank');
}

function expectOwnEntries() {
  for (const name of ['Workspaces', 'Sign-ups', 'Operator Audit']) {
    expect(menu().getByRole('link', { name })).toBeInTheDocument();
  }
}

describe('ConsoleLayout', () => {
  beforeAll(async () => {
    await import('../pages/AuditPage');
    await import('../pages/WorkspacesPage');
  });

  it('AC-011.10 opens Platform status and Alerts in a new tab', async () => {
    server.use(http.get('*/api/v1/console/overview', () => HttpResponse.json(overview(true))));
    renderApp('/audit', CONSOLE);

    await expectGrafanaLinks();
    expectOwnEntries();
  });

  it('AC-011.11 shows neither link without an address', async () => {
    server.use(http.get('*/api/v1/console/overview', () => HttpResponse.json(overview(false))));
    const { queryClient } = renderApp('/audit', CONSOLE);
    await screen.findByRole('menu', { name: 'Console menu' }, { timeout: 5000 });
    await screen.findByRole('table', {}, { timeout: 5000 });
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));

    expectOwnEntries();
    expect(menu().queryByRole('link', { name: 'Platform status' })).not.toBeInTheDocument();
    expect(menu().queryByRole('link', { name: 'Alerts' })).not.toBeInTheDocument();
  });

  it('edge 2 keeps the menu links when a later overview refresh fails', async () => {
    const user = userEvent.setup();
    let calls = 0;
    let fails = false;
    server.use(
      http.get('*/api/v1/console/overview', () => {
        calls += 1;
        return fails ? problem(500, 'MSG06') : HttpResponse.json(overview(true));
      }),
    );
    const { queryClient } = renderApp('/workspaces', CONSOLE);
    await expectGrafanaLinks();
    await screen.findByRole('table', { name: 'Workspaces' }, { timeout: 5000 });
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
    const before = calls;
    fails = true;

    await user.click(screen.getByRole('button', { name: /Refresh/ }));

    await waitFor(() => expect(calls).toBe(before + 1));
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
    await expectGrafanaLinks();
  });
});

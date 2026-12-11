import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import type { WorkspaceInfo } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { formatDateTime } from '@/shared/lib/date';
import { paths } from '@/shared/routing';
import { renderApp } from '@/test/render';

const INFO: WorkspaceInfo = {
  companyName: 'Example Company',
  jiraSiteUrl: 'https://company.atlassian.net',
  jiraAppConnected: true,
  jiraAppTokenReceivedAt: '2026-11-17T03:00:00Z',
  workingHours: {
    start: '08:00',
    end: '17:00',
    weekdays: ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY'],
    timeZone: 'Asia/Ho_Chi_Minh',
  },
};
const NOT_CONNECTED: WorkspaceInfo = {
  ...INFO,
  jiraAppConnected: false,
  jiraAppTokenReceivedAt: null,
};
const INSTALL_HINT = 'Install the T-Solve Jira App on this Jira site.';
const TRACKER_URL = `${paths.workspaceSettings}?tracker=jira`;

function serveWorkspace(info: WorkspaceInfo) {
  server.use(http.get('*/api/v1/workspace', () => HttpResponse.json(info)));
}

const trackersTable = () =>
  screen.findByRole('table', { name: 'Ticket trackers' }, { timeout: 5000 });
const popup = () => screen.findByRole('dialog', { name: 'Tracker Detail' }, { timeout: 5000 });

describe('Ticket trackers on Workspace Settings', () => {
  beforeEach(() => serveWorkspace(INFO));

  it('AC-015.1 shows the section with Tracker, Status and Last update and the Jira Cloud row', async () => {
    renderApp(paths.workspaceSettings, { role: 'ADMIN' });
    const table = await trackersTable();
    const headers = within(table)
      .getAllByRole('columnheader')
      .map((header) => header.textContent);
    expect(headers).toEqual(['Tracker', 'Status', 'Last update']);
    expect(within(table).getByRole('link', { name: 'Jira Cloud' })).toBeInTheDocument();
    expect(within(table).getByText(INFO.jiraSiteUrl)).toBeInTheDocument();
  });

  it('AC-015.2 shows Connected with the last update in local time', async () => {
    renderApp(paths.workspaceSettings, { role: 'ADMIN' });
    const table = await trackersTable();
    expect(within(table).getByText('Connected')).toBeInTheDocument();
    expect(
      within(table).getByText(formatDateTime(INFO.jiraAppTokenReceivedAt)),
    ).toBeInTheDocument();
  });

  it('AC-015.2 shows Not connected with "—" for the last update', async () => {
    serveWorkspace(NOT_CONNECTED);
    renderApp(paths.workspaceSettings, { role: 'ADMIN' });
    const table = await trackersTable();
    expect(within(table).getByText('Not connected')).toBeInTheDocument();
    expect(within(table).getByText('—')).toBeInTheDocument();
  });

  it('AC-015.3 opens Tracker Detail from the tracker and keeps it in the address', async () => {
    const user = userEvent.setup();
    const { router } = renderApp(paths.workspaceSettings, { role: 'ADMIN' });
    await user.click(within(await trackersTable()).getByRole('link', { name: 'Jira Cloud' }));
    expect(await popup()).toBeInTheDocument();
    expect(router.state.location.pathname).toBe(paths.workspaceSettings);
    expect(router.state.location.search).toBe('?tracker=jira');
  });

  it('AC-015.4 shows the tracker, the site as a new-tab link, the Jira App, the last update and Close', async () => {
    renderApp(TRACKER_URL, { role: 'ADMIN' });
    const dialog = within(await popup());
    expect(dialog.getByText('Jira Cloud')).toBeInTheDocument();
    const link = dialog.getByRole('link', { name: INFO.jiraSiteUrl });
    expect(link).toHaveAttribute('href', INFO.jiraSiteUrl);
    expect(link).toHaveAttribute('target', '_blank');
    expect(link).toHaveAttribute('rel', 'noopener noreferrer');
    expect(dialog.getByText('Connected')).toBeInTheDocument();
    expect(dialog.getByText(formatDateTime(INFO.jiraAppTokenReceivedAt))).toBeInTheDocument();
    expect(dialog.queryByText(INSTALL_HINT)).not.toBeInTheDocument();
    expect(dialog.getByText('Close').closest('button')).toBeInTheDocument();
  });

  it('AC-015.4 shows Not connected with the install text and "—" when the Jira App is not connected', async () => {
    serveWorkspace(NOT_CONNECTED);
    renderApp(TRACKER_URL, { role: 'ADMIN' });
    const dialog = within(await popup());
    expect(dialog.getByText('Not connected')).toBeInTheDocument();
    expect(dialog.getByText(INSTALL_HINT)).toBeInTheDocument();
    expect(dialog.getByText('—')).toBeInTheDocument();
  });

  it('AC-015.4 shows a site address that is not https as plain text', async () => {
    serveWorkspace({ ...INFO, jiraSiteUrl: 'http://company.atlassian.net' });
    renderApp(TRACKER_URL, { role: 'ADMIN' });
    const dialog = within(await popup());
    expect(dialog.getByText('http://company.atlassian.net')).toBeInTheDocument();
    expect(dialog.queryByRole('link')).not.toBeInTheDocument();
  });

  it('AC-015.5 Close removes the tracker parameter and keeps 2.2', async () => {
    const user = userEvent.setup();
    const { router } = renderApp(TRACKER_URL, { role: 'ADMIN' });
    await user.click(within(await popup()).getByText('Close'));
    await waitFor(() => expect(router.state.location.search).toBe(''));
    expect(router.state.location.pathname).toBe(paths.workspaceSettings);
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
  });

  it('AC-015.5 browser Back after opening the popup closes it', async () => {
    const user = userEvent.setup();
    const { router } = renderApp(paths.workspaceSettings, { role: 'ADMIN' });
    await user.click(within(await trackersTable()).getByRole('link', { name: 'Jira Cloud' }));
    await popup();
    await router.navigate(-1);
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(router.state.location.search).toBe('');
  });

  it('AC-015.5 opens no popup for another tracker value', async () => {
    renderApp(`${paths.workspaceSettings}?tracker=servicenow`, { role: 'ADMIN' });
    await trackersTable();
    expect(screen.queryByRole('dialog', { name: 'Tracker Detail' })).not.toBeInTheDocument();
  });

  it('AC-015.6 shows no section and no popup when the Workspace cannot be loaded', async () => {
    server.use(http.get('*/api/v1/workspace', () => problem(500)));
    renderApp(TRACKER_URL, { role: 'ADMIN' });
    expect(
      await screen.findByRole('button', { name: 'Try again' }, { timeout: 5000 }),
    ).toBeInTheDocument();
    expect(screen.queryByRole('table', { name: 'Ticket trackers' })).not.toBeInTheDocument();
    expect(screen.queryByRole('dialog', { name: 'Tracker Detail' })).not.toBeInTheDocument();
  });
});

import { focusManager } from '@tanstack/react-query';
import { act, screen, waitFor, within } from '@testing-library/react';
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
  jiraAppVersion: '3.1.0',
  jiraAppUpdateAvailable: false,
  jiraAppInstallUrl: null,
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
  jiraAppVersion: null,
};
const INSTALL_URL = 'https://developer.atlassian.com/console/install/fake';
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

  it('AC-015.1 AC-015.2 AC-015.3 AC-015.4 AC-015.5 lists the connected Jira Cloud, opens its Tracker Detail in the address and closes it', async () => {
    const user = userEvent.setup();
    const { router } = renderApp(paths.workspaceSettings, { role: 'ADMIN' });
    const table = await trackersTable();
    const headers = within(table)
      .getAllByRole('columnheader')
      .map((header) => header.textContent);
    expect(headers).toEqual(['Tracker', 'Status', 'Last update', 'Action']);
    expect(within(table).getByText(INFO.jiraSiteUrl)).toBeInTheDocument();
    expect(within(table).getByText('Connected')).toBeInTheDocument();
    expect(
      within(table).getByText(formatDateTime(INFO.jiraAppTokenReceivedAt)),
    ).toBeInTheDocument();

    await user.click(within(table).getByRole('link', { name: 'Jira Cloud' }));
    const dialog = within(await popup());
    expect(router.state.location.pathname).toBe(paths.workspaceSettings);
    expect(router.state.location.search).toBe('?tracker=jira');
    expect(dialog.getByText('Jira Cloud')).toBeInTheDocument();
    const link = dialog.getByRole('link', { name: INFO.jiraSiteUrl });
    expect(link).toHaveAttribute('href', INFO.jiraSiteUrl);
    expect(link).toHaveAttribute('target', '_blank');
    expect(link).toHaveAttribute('rel', 'noopener noreferrer');
    expect(dialog.getByText('Connected')).toBeInTheDocument();
    expect(dialog.getByText(formatDateTime(INFO.jiraAppTokenReceivedAt))).toBeInTheDocument();
    expect(dialog.queryByText(INSTALL_HINT)).not.toBeInTheDocument();

    await user.click(dialog.getByText('Close'));
    await waitFor(() => expect(router.state.location.search).toBe(''));
    expect(router.state.location.pathname).toBe(paths.workspaceSettings);
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
  });

  it('AC-015.2 AC-015.4 shows Not connected with "—" in the table and the install text in Tracker Detail', async () => {
    serveWorkspace(NOT_CONNECTED);
    renderApp(TRACKER_URL, { role: 'ADMIN' });
    const dialog = within(await popup());
    expect(dialog.getByText('Not connected')).toBeInTheDocument();
    expect(dialog.getByText(INSTALL_HINT)).toBeInTheDocument();
    // Version and Last update.
    expect(dialog.getAllByText('—')).toHaveLength(2);
    const table = within(screen.getByRole('table', { name: 'Ticket trackers', hidden: true }));
    expect(table.getByText('Not connected')).toBeInTheDocument();
    // Last update, and Action without an install link (AC-024.3).
    expect(table.getAllByText('—')).toHaveLength(2);
  });

  it('names each value of the tracker row for the phone layout (BUG-727)', async () => {
    renderApp(paths.workspaceSettings, { role: 'ADMIN' });
    const table = within(await trackersTable());
    expect(table.getByRole('cell', { name: 'Connected' })).toHaveAttribute('data-label', 'Status');
    expect(
      table.getByRole('cell', { name: formatDateTime(INFO.jiraAppTokenReceivedAt) }),
    ).toHaveAttribute('data-label', 'Last update');
  });

  it('AC-015.4 shows a site address that is not https as plain text', async () => {
    serveWorkspace({ ...INFO, jiraSiteUrl: 'http://company.atlassian.net' });
    renderApp(TRACKER_URL, { role: 'ADMIN' });
    const dialog = within(await popup());
    expect(dialog.getByText('http://company.atlassian.net')).toBeInTheDocument();
    expect(dialog.queryByRole('link')).not.toBeInTheDocument();
  });

  it.each([
    ['Manage in Jira', INFO, `${INFO.jiraSiteUrl}/plugins/servlet/upm`],
    ['Install Jira App', { ...NOT_CONNECTED, jiraAppInstallUrl: INSTALL_URL }, INSTALL_URL],
  ])(
    'AC-024.1 AC-024.2 AC-024.6 AC-024.8 "%s" opens Jira in a new tab and no popup',
    async (name, info, href) => {
      serveWorkspace(info);
      const user = userEvent.setup();
      const { router } = renderApp(paths.workspaceSettings, { role: 'ADMIN' });
      const table = within(await trackersTable());
      const button = table.getByRole('link', { name });
      expect(button).toHaveAttribute('href', href);
      expect(button).toHaveAttribute('target', '_blank');
      expect(button).toHaveAttribute('rel', 'noopener noreferrer');
      expect(table.getAllByRole('link')).toHaveLength(2);
      button.addEventListener('click', (event) => event.preventDefault());
      await user.click(button);
      expect(router.state.location.search).toBe('');
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    },
  );

  it.each([
    ['not connected without an install link', NOT_CONNECTED],
    ['a site that is not https', { ...INFO, jiraSiteUrl: 'http://company.atlassian.net' }],
  ])('AC-024.3 shows "—" in Action for %s', async (_, info) => {
    serveWorkspace(info);
    renderApp(paths.workspaceSettings, { role: 'ADMIN' });
    const cells = within(await trackersTable()).getAllByRole('cell');
    expect(cells.at(-1)).toHaveTextContent(/^—$/);
  });

  it('AC-024.4 shows the version in Tracker Detail without an update', async () => {
    renderApp(TRACKER_URL, { role: 'ADMIN' });
    expect(within(await popup()).getByText('3.1.0')).toBeInTheDocument();
    expect(screen.queryByText('Update available')).not.toBeInTheDocument();
  });

  it('AC-024.5 shows "Update available" in the row and beside the version', async () => {
    serveWorkspace({ ...INFO, jiraAppVersion: '2.31.0', jiraAppUpdateAvailable: true });
    renderApp(TRACKER_URL, { role: 'ADMIN' });
    const dialog = within(await popup());
    expect(dialog.getByText('2.31.0')).toBeInTheDocument();
    expect(dialog.getByText('Update available')).toBeInTheDocument();
    expect(dialog.getByText('A Jira admin can update it in Jira.')).toBeInTheDocument();
    const table = within(screen.getByRole('table', { name: 'Ticket trackers', hidden: true }));
    expect(table.getByText('Update available')).toBeInTheDocument();
  });

  it('AC-024.7 reads the Workspace again on coming back to the tab', async () => {
    renderApp(paths.workspaceSettings, { role: 'ADMIN' });
    const table = within(await trackersTable());
    expect(table.getByText('Connected')).toBeInTheDocument();
    serveWorkspace(NOT_CONNECTED);
    try {
      act(() => {
        focusManager.setFocused(false);
        focusManager.setFocused(true);
      });
      expect(await table.findByText('Not connected')).toBeInTheDocument();
    } finally {
      focusManager.setFocused(undefined);
    }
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

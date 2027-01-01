import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { MOCK_USERS } from '@/mocks/session';
import { server } from '@/mocks/server';
import type { WorkspaceSetupRequest } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { SESSION_QUERY_KEY, type Session } from '@/shared/auth';
import { msg } from '@/shared/messages';
import { paths } from '@/shared/routing';
import { renderApp } from '@/test/render';

const VALUES: WorkspaceSetupRequest = {
  companyName: 'Example Company',
  jiraSiteUrl: 'https://company.atlassian.net',
};
const LABELS = {
  companyName: 'Company name',
  jiraSiteUrl: 'Jira site address',
} as const;
const INFO = {
  companyName: VALUES.companyName,
  jiraSiteUrl: VALUES.jiraSiteUrl,
  jiraAppConnected: false,
  jiraAppTokenReceivedAt: null,
  jiraAppVersion: null,
  jiraAppUpdateAvailable: false,
  jiraAppInstallUrl: null,
};

async function fillForm(user: ReturnType<typeof userEvent.setup>) {
  await screen.findByRole('button', { name: 'Save' }, { timeout: 5000 });
  for (const field of Object.keys(LABELS) as (keyof typeof LABELS)[]) {
    await user.click(screen.getByLabelText(LABELS[field]));
    await user.paste(VALUES[field]);
  }
}

describe('WorkspaceSetupPage', () => {
  let workspaceReady = false;
  let meCalls = 0;

  beforeAll(async () => {
    await import('./WorkspaceSetupPage');
  });

  beforeEach(() => {
    workspaceReady = false;
    meCalls = 0;
    server.use(
      http.get('*/api/v1/me', () => {
        meCalls++;
        return HttpResponse.json({ ...MOCK_USERS.admin, workspaceReady });
      }),
    );
  });

  it('AC-009.1 AC-009.2 AC-017.1 opens Setup with MSG60 for an Admin before setup: two required fields, the Jira placeholder and the Working hours group', async () => {
    const { router } = renderApp(paths.userList, { role: 'ADMIN' });
    expect(await screen.findByText(msg('MSG60'), {}, { timeout: 5000 })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe(paths.workspaceSetup);
    await screen.findByRole('button', { name: 'Save' }, { timeout: 5000 });
    for (const label of Object.values(LABELS)) {
      expect(screen.getByLabelText(label)).toBeRequired();
    }
    expect(screen.getByLabelText(LABELS.jiraSiteUrl)).toHaveAttribute(
      'placeholder',
      'https://company.atlassian.net',
    );
    expect(screen.queryByLabelText('Service account API token')).not.toBeInTheDocument();
    expect(screen.queryByLabelText('Service account email')).not.toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Working hours' })).toBeInTheDocument();
    expect(
      screen.getByText(
        'T-Solve counts waiting times, such as automatic closing, only in these hours.',
      ),
    ).toBeInTheDocument();
    expect(screen.getByLabelText('From')).toBeInTheDocument();
    expect(screen.getByLabelText('To')).toBeInTheDocument();
    expect(screen.getAllByRole('checkbox').map((box) => box.closest('label')?.textContent)).toEqual(
      ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday'],
    );
    expect(screen.getByRole('combobox', { name: 'Time zone' })).toBeInTheDocument();
  });

  it('AC-009.2 AC-009.3 shows MSG01 for empty or blank fields and MSG02 over the limit, without sending or truncating', async () => {
    let calls = 0;
    server.use(
      http.post('*/api/v1/workspace/setup', () => {
        calls++;
        return HttpResponse.json(INFO);
      }),
    );
    const user = userEvent.setup();
    renderApp(paths.workspaceSetup, { role: 'ADMIN' });
    const save = await screen.findByRole('button', { name: 'Save' }, { timeout: 5000 });
    await user.click(save);
    for (const label of Object.values(LABELS)) {
      expect(await screen.findByText(msg('MSG01', { field_name: label }))).toBeInTheDocument();
    }
    for (const label of Object.values(LABELS)) {
      await user.click(screen.getByLabelText(label));
      await user.paste('   ');
    }
    await user.click(save);
    for (const label of Object.values(LABELS)) {
      expect(await screen.findByText(msg('MSG01', { field_name: label }))).toBeInTheDocument();
    }
    await fillForm(user);
    const input = screen.getByLabelText(LABELS.companyName);
    const value = 'x'.repeat(101);
    await user.clear(input);
    await user.paste(value);
    await user.click(save);
    expect(
      await screen.findByText(msg('MSG02', { field_name: LABELS.companyName, max_length: 100 })),
    ).toBeInTheDocument();
    expect(input).toHaveValue(value);
    expect(calls).toBe(0);
  });

  it('AC-009.4 keeps every value after a server failure and after a server field error, and allows a retry', async () => {
    server.use(
      http.post('*/api/v1/workspace/setup', () => problem(500), { once: true }),
      http.post('*/api/v1/workspace/setup', () =>
        problem(409, 'MSG153', {
          params: { tracker_name: 'Jira' },
          fieldErrors: [{ field: 'jiraSiteUrl', code: 'MSG153', params: { tracker_name: 'Jira' } }],
        }),
      ),
    );
    const user = userEvent.setup();
    const { router } = renderApp(paths.workspaceSetup, { role: 'ADMIN' });
    await fillForm(user);
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    await waitFor(() => expect(screen.getByRole('button', { name: 'Save' })).toBeEnabled());
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await waitFor(() =>
      expect(screen.getByLabelText(LABELS.jiraSiteUrl)).toHaveAccessibleDescription(
        expect.stringContaining(msg('MSG153', { tracker_name: 'Jira' })),
      ),
    );
    for (const key of Object.keys(LABELS) as (keyof typeof LABELS)[]) {
      expect(screen.getByLabelText(LABELS[key])).toHaveValue(VALUES[key]);
    }
    expect(router.state.location.pathname).toBe(paths.workspaceSetup);
  });

  it('AC-009.5 AC-017.2 sends the form with the default Working hours, shows MSG05 and opens User List', async () => {
    let body: unknown;
    server.use(
      http.post('*/api/v1/workspace/setup', async ({ request }) => {
        body = await request.json();
        workspaceReady = true;
        return HttpResponse.json(INFO, { status: 201 });
      }),
    );
    const user = userEvent.setup();
    const { router, queryClient } = renderApp(paths.workspaceSetup, { role: 'ADMIN' });
    await fillForm(user);
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    await waitFor(() => expect(router.state.location.pathname).toBe(paths.userList));
    expect(body).toEqual({
      ...VALUES,
      workingHours: {
        start: '08:00',
        end: '17:00',
        weekdays: ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY'],
        timeZone: 'Asia/Ho_Chi_Minh',
      },
    });
    expect(meCalls).toBe(2);
    expect(queryClient.getQueryData<Session>(SESSION_QUERY_KEY)?.workspaceReady).toBe(true);
    expect(await screen.findByRole('menu', { name: 'Main menu' })).toBeInTheDocument();
  });

  it('AC-009.6 refetches /me and opens Settings without an error on WORKSPACE_ALREADY_SET_UP', async () => {
    server.use(
      http.post('*/api/v1/workspace/setup', () => {
        workspaceReady = true;
        return HttpResponse.json(
          { status: 409, code: 'WORKSPACE_ALREADY_SET_UP' },
          { status: 409 },
        );
      }),
    );
    const user = userEvent.setup();
    const { router, queryClient } = renderApp(paths.workspaceSetup, { role: 'ADMIN' });
    await fillForm(user);
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await waitFor(() => expect(router.state.location.pathname).toBe(paths.workspaceSettings));
    expect(meCalls).toBe(2);
    expect(queryClient.getQueryData<Session>(SESSION_QUERY_KEY)?.workspaceReady).toBe(true);
    expect(screen.queryByText(msg('MSG06'))).not.toBeInTheDocument();
    expect(screen.queryByText(msg('MSG05'))).not.toBeInTheDocument();
  });

  it('AC-009.7 AC-017.7 disables Save and the Working hours while pending and sends once on a double click', async () => {
    let finish: (() => void) | undefined;
    let calls = 0;
    const pending = new Promise<void>((resolve) => {
      finish = resolve;
    });
    server.use(
      http.post('*/api/v1/workspace/setup', async () => {
        calls++;
        await pending;
        workspaceReady = true;
        return HttpResponse.json(INFO, { status: 201 });
      }),
    );
    const user = userEvent.setup();
    const { queryClient } = renderApp(paths.workspaceSetup, { role: 'ADMIN' });
    await fillForm(user);
    const save = screen.getByRole('button', { name: 'Save' });
    try {
      await user.dblClick(save);
      await waitFor(() => expect(save).toBeDisabled());
      expect(save).toHaveAttribute('aria-busy', 'true');
      expect(screen.getByLabelText('From')).toBeDisabled();
      expect(screen.getByRole('checkbox', { name: 'Monday' })).toBeDisabled();
      expect(calls).toBe(1);
    } finally {
      finish?.();
      await waitFor(() => expect(queryClient.isMutating()).toBe(0));
    }
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
  });

  // --- Working hours (STORY-017, KAN-507) ---

  async function openSetup(user: ReturnType<typeof userEvent.setup>) {
    renderApp(paths.workspaceSetup, { role: 'ADMIN' });
    await fillForm(user);
  }

  it('AC-017.3 AC-017.4 refuses To not later than From and no working day, without sending', async () => {
    let calls = 0;
    server.use(
      http.post('*/api/v1/workspace/setup', () => {
        calls++;
        return HttpResponse.json(INFO);
      }),
    );
    const user = userEvent.setup();
    await openSetup(user);
    // To 04:00 is earlier than From 08:00 (jsdom draws only the first options of the list).
    await user.click(screen.getByLabelText('To'));
    const [toOption] = (await screen.findAllByTitle('04:00')).reverse();
    await user.click(toOption as HTMLElement);
    for (const day of ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday']) {
      await user.click(screen.getByRole('checkbox', { name: day }));
    }
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await waitFor(() =>
      expect(screen.getByLabelText('To')).toHaveAccessibleDescription(
        expect.stringContaining(msg('MSG_NEW_WS_2')),
      ),
    );
    expect(await screen.findByText(msg('MSG_NEW_WS_3'))).toBeInTheDocument();
    expect(screen.getByLabelText(LABELS.companyName)).toHaveValue(VALUES.companyName);
    expect(calls).toBe(0);
  });

  it('AC-017.5 shows a server MSG_NEW_WS_4 on workingHours.timeZone under Time zone and keeps the values', async () => {
    server.use(
      http.post('*/api/v1/workspace/setup', () =>
        HttpResponse.json(
          {
            status: 400,
            code: 'MSG_NEW_WS_4',
            fieldErrors: [{ field: 'workingHours.timeZone', code: 'MSG_NEW_WS_4' }],
          },
          { status: 400 },
        ),
      ),
    );
    const user = userEvent.setup();
    await openSetup(user);
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await waitFor(() =>
      expect(screen.getByRole('combobox', { name: 'Time zone' })).toHaveAccessibleDescription(
        expect.stringContaining(msg('MSG_NEW_WS_4')),
      ),
    );
    expect(screen.getByLabelText(LABELS.companyName)).toHaveValue(VALUES.companyName);
    expect(screen.getByRole('checkbox', { name: 'Monday' })).toBeChecked();
  });
});

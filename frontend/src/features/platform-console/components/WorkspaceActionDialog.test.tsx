import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import type { WorkspaceActionRequest, WorkspaceActionResult } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';

const CONSOLE = { host: 'admin.localhost' };

async function clickAction(
  user: ReturnType<typeof userEvent.setup>,
  company: string,
  button: 'Suspend' | 'Reactivate',
) {
  const cell = await screen.findByText(company, {}, { timeout: 5000 });
  await user.click(within(cell.closest('tr') as HTMLElement).getByRole('button', { name: button }));
  return screen.findByRole('dialog');
}

async function openAction(company: string, button: 'Suspend' | 'Reactivate') {
  const user = userEvent.setup();
  renderApp('/workspaces', CONSOLE);
  return { user, dialog: await clickAction(user, company, button) };
}

async function chooseReason(user: ReturnType<typeof userEvent.setup>, reason: string) {
  await user.click(screen.getByRole('combobox', { name: 'Reason' }));
  await user.click(await screen.findByRole('option', { name: reason }));
}

describe('WorkspaceActionDialog', () => {
  beforeAll(async () => {
    await import('../pages/WorkspacesPage');
  });

  it('AC-011.8 opens the sign-in page, with no message of the dialog, when Suspend answers 401', async () => {
    server.use(
      http.post('*/api/v1/console/workspaces/:id/suspend', () => problem(401, 'MSG07'), {
        once: true,
      }),
    );
    const { user, dialog } = await openAction('Acme Corp', 'Suspend');
    await chooseReason(user, 'Load affecting other Workspaces');
    await user.click(within(dialog).getByRole('button', { name: 'Suspend' }));
    expect(
      await screen.findByRole('heading', { name: 'Sign in to T-Solve Console' }),
    ).toBeVisible();
    expect(screen.queryByText(msg('MSG06'))).not.toBeInTheDocument();
  });

  it('AC-008.1 AC-008.5 AC-008.6 suspends with a preset reason, validates the form and handles 502 and 409', async () => {
    let body: WorkspaceActionRequest | undefined;
    let loads = 0;
    const onRequest = async ({ request }: { request: Request }) => {
      const url = new URL(request.url);
      if (url.pathname === '/api/v1/console/workspaces') loads += 1;
      if (request.url.endsWith('/suspend')) body = (await request.clone().json()) as typeof body;
    };
    server.events.on('request:start', onRequest);
    try {
      const { user, dialog } = await openAction('Acme Corp', 'Suspend');
      expect(
        within(dialog).getByText(msg('MSG129', { company_name: 'Acme Corp' })),
      ).toBeInTheDocument();
      expect(within(dialog).getByRole('checkbox')).toBeChecked();
      await chooseReason(user, 'Load affecting other Workspaces');
      await user.click(within(dialog).getByRole('button', { name: 'Suspend' }));
      expect(await screen.findByText(msg('MSG130'))).toBeInTheDocument();
      await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
      expect(body).toEqual({ reasonCode: 'LOAD', shareReason: true, version: 3 });

      const second = await clickAction(user, 'Acme Corp', 'Suspend');
      await user.click(within(second).getByRole('button', { name: 'Suspend' }));
      expect(
        await within(second).findByText(msg('MSG01', { field_name: 'Reason' })),
      ).toBeInTheDocument();
      await chooseReason(user, 'Other');
      await user.click(within(second).getByRole('button', { name: 'Suspend' }));
      expect(
        await within(second).findByText(msg('MSG01', { field_name: 'Note' })),
      ).toBeInTheDocument();

      server.use(
        http.post(
          '*/api/v1/console/workspaces/:id/suspend',
          () =>
            problem(400, 'MSG02', {
              fieldErrors: [
                { field: 'note', code: 'MSG02', params: { field_name: 'Note', max_length: 500 } },
              ],
            }),
          { once: true },
        ),
        http.post('*/api/v1/console/workspaces/:id/suspend', () => problem(502, 'MSG06'), {
          once: true,
        }),
        http.post(
          '*/api/v1/console/workspaces/:id/suspend',
          () =>
            problem(409, undefined, {
              params: {
                status: 'SUSPENDED',
                operator: 'minh.operator@tsolve.io.vn',
                at: '2026-12-14T09:30:00Z',
              },
            }),
          { once: true },
        ),
      );

      const note = within(second).getByRole('textbox', { name: 'Note' });
      await user.click(note);
      await user.paste('Abuse report');
      await user.click(within(second).getByRole('button', { name: 'Suspend' }));
      expect(
        await within(second).findByText(msg('MSG02', { field_name: 'Note', max_length: 500 })),
      ).toBeInTheDocument();

      await user.click(within(second).getByRole('button', { name: 'Suspend' }));
      expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();

      const before = loads;
      await user.click(within(second).getByRole('button', { name: 'Suspend' }));
      expect(
        await within(second).findByText(
          'This workspace was already suspended by minh.operator@tsolve.io.vn at 14/12/2026 16:30.',
        ),
      ).toBeInTheDocument();
      expect(within(second).getByRole('button', { name: 'Suspend' })).toBeDisabled();
      await waitFor(() => expect(loads).toBeGreaterThan(before));

      await user.click(within(second).getByRole('button', { name: 'Cancel' }));
      await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    } finally {
      server.events.removeListener('request:start', onRequest);
    }
  });

  it('AC-008.2 AC-008.6 AC-008.7 reactivates, reports a 409 conflict and says when the company could not be emailed', async () => {
    let loads = 0;
    const onRequest = ({ request }: { request: Request }) => {
      if (new URL(request.url).pathname === '/api/v1/console/workspaces') loads += 1;
    };
    server.events.on('request:start', onRequest);
    try {
      server.use(
        http.post(
          '*/api/v1/console/workspaces/:id/reactivate',
          () =>
            HttpResponse.json<WorkspaceActionResult>({
              status: 'ACTIVE',
              version: 3,
              emailQueued: false,
            }),
          { once: true },
        ),
        http.post(
          '*/api/v1/console/workspaces/:id/reactivate',
          () =>
            problem(409, undefined, {
              params: {
                status: 'ACTIVE',
                operator: 'minh.operator@tsolve.io.vn',
                at: '2026-12-14T09:30:00Z',
              },
            }),
          { once: true },
        ),
      );
      const { user, dialog } = await openAction('Umbrella', 'Reactivate');
      expect(
        within(dialog).getByText(msg('MSG131', { company_name: 'Umbrella' })),
      ).toBeInTheDocument();
      await chooseReason(user, 'Requested by the company');
      await user.click(within(dialog).getByRole('checkbox'));
      await user.click(within(dialog).getByRole('button', { name: 'Reactivate' }));
      expect(await screen.findByText(msg('MSG132'))).toBeInTheDocument();
      const warning = await screen.findByText('Done, but the company could not be emailed.');
      await user.click(
        within(warning.closest('[role="alert"]') as HTMLElement).getByRole('button'),
      );
      await waitFor(() =>
        expect(
          screen.queryByText('Done, but the company could not be emailed.'),
        ).not.toBeInTheDocument(),
      );
      await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());

      const second = await clickAction(user, 'Umbrella', 'Reactivate');
      const before = loads;
      await chooseReason(user, 'Security incident');
      await user.click(within(second).getByRole('button', { name: 'Reactivate' }));
      expect(
        await within(second).findByText(
          'This workspace was already reactivated by minh.operator@tsolve.io.vn at 14/12/2026 16:30.',
        ),
      ).toBeInTheDocument();
      expect(within(second).getByRole('button', { name: 'Reactivate' })).toBeDisabled();
      await waitFor(() => expect(loads).toBeGreaterThan(before));
      await user.click(within(second).getByRole('button', { name: 'Cancel' }));
      await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());

      const third = await clickAction(user, 'Umbrella', 'Reactivate');
      await chooseReason(user, 'Requested by the company');
      await user.click(within(third).getByRole('button', { name: 'Reactivate' }));
      await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
      expect(
        screen.queryByText('Done, but the company could not be emailed.'),
      ).not.toBeInTheDocument();
    } finally {
      server.events.removeListener('request:start', onRequest);
    }
  });
});

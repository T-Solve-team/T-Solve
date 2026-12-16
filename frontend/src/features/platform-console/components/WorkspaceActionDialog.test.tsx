import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import type { WorkspaceActionRequest, WorkspaceActionResult } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';

const CONSOLE = { host: 'admin.localhost' };

async function openAction(company: string, button: 'Suspend' | 'Reactivate') {
  const user = userEvent.setup();
  renderApp('/workspaces', CONSOLE);
  const cell = await screen.findByText(company, {}, { timeout: 5000 });
  await user.click(within(cell.closest('tr') as HTMLElement).getByRole('button', { name: button }));
  return { user, dialog: await screen.findByRole('dialog') };
}

async function chooseReason(user: ReturnType<typeof userEvent.setup>, reason: string) {
  await user.click(screen.getByRole('combobox', { name: 'Reason' }));
  await user.click(await screen.findByRole('option', { name: reason }));
}

describe('WorkspaceActionDialog', () => {
  beforeAll(async () => {
    await import('../pages/WorkspacesPage');
  });

  it('AC-008.1 suspends with a preset reason, the reason shared by default, and shows MSG130', async () => {
    let body: WorkspaceActionRequest | undefined;
    server.events.on('request:start', async ({ request }) => {
      if (request.url.endsWith('/suspend')) body = (await request.clone().json()) as typeof body;
    });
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
    server.events.removeAllListeners();
  });

  it('AC-008.2 AC-008.7 reactivates, shows MSG132 and says when the company could not be emailed', async () => {
    server.use(
      http.post('*/api/v1/console/workspaces/:id/reactivate', () =>
        HttpResponse.json<WorkspaceActionResult>({
          status: 'ACTIVE',
          version: 3,
          emailQueued: false,
        }),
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
    await user.click(within(warning.closest('[role="alert"]') as HTMLElement).getByRole('button'));
    await waitFor(() =>
      expect(
        screen.queryByText('Done, but the company could not be emailed.'),
      ).not.toBeInTheDocument(),
    );
  });

  it('AC-008.5 asks for a reason, a note for Other, and shows the server field error', async () => {
    const { user, dialog } = await openAction('Acme Corp', 'Suspend');
    await user.click(within(dialog).getByRole('button', { name: 'Suspend' }));
    expect(
      await within(dialog).findByText(msg('MSG01', { field_name: 'Reason' })),
    ).toBeInTheDocument();
    await chooseReason(user, 'Other');
    await user.click(within(dialog).getByRole('button', { name: 'Suspend' }));
    expect(
      await within(dialog).findByText(msg('MSG01', { field_name: 'Note' })),
    ).toBeInTheDocument();
    server.use(
      http.post('*/api/v1/console/workspaces/:id/suspend', () =>
        problem(400, 'MSG02', {
          fieldErrors: [
            { field: 'note', code: 'MSG02', params: { field_name: 'Note', max_length: 500 } },
          ],
        }),
      ),
    );
    await user.type(within(dialog).getByRole('textbox', { name: 'Note' }), 'Abuse report');
    await user.click(within(dialog).getByRole('button', { name: 'Suspend' }));
    expect(
      await within(dialog).findByText(msg('MSG02', { field_name: 'Note', max_length: 500 })),
    ).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
  });

  it.each([
    ['Acme Corp', 'Suspend', 'SUSPENDED', 'suspended'],
    ['Umbrella', 'Reactivate', 'ACTIVE', 'reactivated'],
  ] as const)(
    'AC-008.6 tells who %s was already changed by and reloads the table (%s)',
    async (company, button, status, done) => {
      let loads = 0;
      server.events.on('request:start', ({ request }) => {
        if (new URL(request.url).pathname === '/api/v1/console/workspaces') loads += 1;
      });
      server.use(
        http.post(`*/api/v1/console/workspaces/:id/${button.toLowerCase()}`, () =>
          problem(409, undefined, {
            params: { status, operator: 'minh.operator@tsolve.io.vn', at: '2026-12-14T09:30:00Z' },
          }),
        ),
      );
      const { user, dialog } = await openAction(company, button);
      const before = loads;
      await chooseReason(user, 'Security incident');
      await user.click(within(dialog).getByRole('button', { name: button }));
      expect(
        await within(dialog).findByText(
          `This workspace was already ${done} by minh.operator@tsolve.io.vn at 14/12/2026 16:30.`,
        ),
      ).toBeInTheDocument();
      expect(within(dialog).getByRole('button', { name: button })).toBeDisabled();
      await waitFor(() => expect(loads).toBeGreaterThan(before));
      server.events.removeAllListeners();
    },
  );

  it('AC-008.6 shows MSG06 when the action fails', async () => {
    server.use(http.post('*/api/v1/console/workspaces/:id/suspend', () => problem(502, 'MSG06')));
    const { user, dialog } = await openAction('Acme Corp', 'Suspend');
    await chooseReason(user, 'Terms violation');
    await user.click(within(dialog).getByRole('button', { name: 'Suspend' }));
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
  });

  it('AC-008.6 leaves an expired session to the session dialog', async () => {
    server.use(http.post('*/api/v1/console/workspaces/:id/suspend', () => problem(401, 'MSG07')));
    const { user, dialog } = await openAction('Acme Corp', 'Suspend');
    await chooseReason(user, 'Terms violation');
    await user.click(within(dialog).getByRole('button', { name: 'Suspend' }));
    await waitFor(() =>
      expect(within(dialog).getByRole('button', { name: 'Suspend' })).toBeEnabled(),
    );
    expect(screen.queryByText(msg('MSG06'))).not.toBeInTheDocument();
  });
});

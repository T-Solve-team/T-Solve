import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderApp, renderWithProviders } from '@/test/render';
import { ACME_WORKSPACE } from '../mocks/data';
import { ResendInvitationButton } from './ResendInvitationButton';
import styles from './WorkspaceTable.module.css';

const CONSOLE = { host: 'admin.localhost' };

describe('ResendInvitationButton', () => {
  beforeAll(async () => {
    await import('../pages/WorkspacesPage');
  });

  it('AC-009.1 AC-009.2 AC-009.3 keeps the button enabled with MSG06 on a non-MSG140 409, then resends when no Admin signed in (BUG-532)', async () => {
    const user = userEvent.setup();
    server.use(
      http.post('*/api/v1/console/workspaces/:id/invitation', () => problem(409, 'MSG06'), {
        once: true,
      }),
    );
    renderApp('/workspaces', CONSOLE);
    const cell = await screen.findByText('Initech', {}, { timeout: 5000 });
    expect(screen.getAllByRole('button', { name: 'Resend invitation' })).toHaveLength(1);
    const row = within(cell.closest('tr') as HTMLElement);
    await user.click(row.getByRole('button', { name: 'Resend invitation' }));
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    expect(screen.queryByText(msg('MSG140'))).not.toBeInTheDocument();
    expect(await row.findByRole('button', { name: /Resend invitation/ })).toBeEnabled();

    await user.click(row.getByRole('button', { name: /Resend invitation/ }));
    expect(await row.findByText('Invitation sent to admin@initech.com.')).toBeInTheDocument();
  });

  it('AC-009.2 wraps the full invitation address in Actions (BUG-684)', async () => {
    const user = userEvent.setup();
    const email = 'first.administrator@long-workspace.tsolve.io.vn';
    server.use(
      http.post('*/api/v1/console/workspaces/:id/invitation', () => HttpResponse.json({ email })),
    );
    renderWithProviders(<ResendInvitationButton workspaceId={ACME_WORKSPACE} />);

    await user.click(screen.getByRole('button', { name: 'Resend invitation' }));
    const confirmation = await screen.findByText(`Invitation sent to ${email}.`);
    // jsdom has no layout engine, so check the wrapping rule is attached to the message.
    expect(confirmation.classList).toContain(styles.invitationConfirmation);
  });

  it('AC-009.3 shows MSG06 on failure and disables the button with MSG140 once an Admin signed in', async () => {
    const user = userEvent.setup();
    server.use(
      http.post('*/api/v1/console/workspaces/:id/invitation', () => problem(500, 'MSG06'), {
        once: true,
      }),
    );
    renderWithProviders(<ResendInvitationButton workspaceId={ACME_WORKSPACE} />);
    const button = screen.getByRole('button', { name: 'Resend invitation' });
    await user.click(button);
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    await user.click(button);
    expect(await screen.findByText(msg('MSG140'))).toBeInTheDocument();
    // antd keeps a "loading" icon in the name while its exit motion never ends in jsdom.
    expect(await screen.findByRole('button', { name: /Resend invitation/ })).toBeDisabled();
  });
});

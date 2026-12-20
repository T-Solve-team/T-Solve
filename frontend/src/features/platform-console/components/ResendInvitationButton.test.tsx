import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http } from 'msw';
import { server } from '@/mocks/server';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';

const CONSOLE = { host: 'admin.localhost' };

describe('ResendInvitationButton', () => {
  beforeAll(async () => {
    await import('../pages/WorkspacesPage');
  });

  it('AC-009.1 AC-009.2 is offered only while no Admin signed in, and says who it was sent to', async () => {
    const user = userEvent.setup();
    renderApp('/workspaces', CONSOLE);
    const cell = await screen.findByText('Initech', {}, { timeout: 5000 });
    expect(screen.getAllByRole('button', { name: 'Resend invitation' })).toHaveLength(1);
    const row = within(cell.closest('tr') as HTMLElement);
    await user.click(row.getByRole('button', { name: 'Resend invitation' }));
    expect(await row.findByText('Invitation sent to admin@initech.com.')).toBeInTheDocument();
  });

  it('AC-009.3 shows MSG140 once an Admin signed in, and MSG06 on another failure', async () => {
    const user = userEvent.setup();
    server.use(
      http.post('*/api/v1/console/workspaces/:id/invitation', () => problem(500, 'MSG06')),
    );
    renderApp('/workspaces', CONSOLE);
    const button = await screen.findByRole(
      'button',
      { name: 'Resend invitation' },
      { timeout: 5000 },
    );
    await user.click(button);
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    server.use(
      http.post('*/api/v1/console/workspaces/:id/invitation', () => problem(409, 'MSG140')),
    );
    await user.click(button);
    expect(await screen.findByText(msg('MSG140'))).toBeInTheDocument();
    // antd keeps a "loading" icon in the name while its exit motion never ends in jsdom.
    expect(await screen.findByRole('button', { name: /Resend invitation/ })).toBeDisabled();
  });

  it('AC-009.3 shows MSG06 and keeps the button enabled on a 409 that is not MSG140 (BUG-532)', async () => {
    const user = userEvent.setup();
    server.use(
      http.post('*/api/v1/console/workspaces/:id/invitation', () => problem(409, 'MSG06')),
    );
    renderApp('/workspaces', CONSOLE);
    const button = await screen.findByRole(
      'button',
      { name: 'Resend invitation' },
      { timeout: 5000 },
    );
    await user.click(button);
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    expect(screen.queryByText(msg('MSG140'))).not.toBeInTheDocument();
    expect(await screen.findByRole('button', { name: /Resend invitation/ })).toBeEnabled();
  });
});

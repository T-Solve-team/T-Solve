import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http } from 'msw';
import { server } from '@/mocks/server';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';
import { ACME_WORKSPACE, INITECH_SIGNUP } from '../mocks/data';

const CONSOLE = { host: 'admin.localhost' };

function bodyRows() {
  return within(screen.getByRole('table', { name: 'Operator Audit' }))
    .getAllByRole('row')
    .slice(1);
}

function query(router: { state: { location: { search: string } } }) {
  return new URLSearchParams(router.state.location.search);
}

describe('AuditPage', () => {
  beforeAll(async () => {
    await import('./AuditPage');
  });

  it('AC-010.4 gives Action room for "Workspace reactivated" (BUG-812)', async () => {
    renderApp('/audit', CONSOLE);
    await screen.findByText('Total 28 items', {}, { timeout: 5000 });
    const table = screen.getByRole('table', { name: 'Operator Audit' });
    // 153 px of text at 14 px plus 2 × 16 px cell padding.
    expect(table.querySelectorAll('col')[2]).toHaveStyle({ width: '190px' });
  });

  it('AC-010.4 lists entries newest first with reason labels (BUG-811), pages, and filters by action, Operator, Workspace and Sign-up', async () => {
    const user = userEvent.setup();
    const { router } = renderApp('/audit', CONSOLE);
    await screen.findByText('Total 28 items', {}, { timeout: 5000 });
    expect(bodyRows()).toHaveLength(20);
    const newest = within(bodyRows()[0] as HTMLElement);
    expect(newest.getByText('14/12/2026 16:30')).toBeInTheDocument();
    expect(
      newest.getByText('Load affecting other Workspaces · Import job slowed other Workspaces'),
    ).toBeInTheDocument();
    expect(
      within(bodyRows()[2] as HTMLElement).getByText(
        'Load affecting other Workspaces · Import job slowed other Workspaces (not shared)',
      ),
    ).toBeInTheDocument();

    await user.click(screen.getByTitle('Next Page'));
    await waitFor(() => expect(bodyRows()).toHaveLength(8));
    expect(query(router).get('page')).toBe('2');
    expect(screen.getAllByText('Initech · initech · p***@initech.com')).toHaveLength(2);

    await user.click(screen.getByRole('combobox', { name: 'Action' }));
    await user.click(await screen.findByRole('option', { name: 'Workspace reactivated' }));
    await screen.findByText('Total 12 items');
    expect(query(router).has('page')).toBe(false);

    const operator = screen.getByRole('searchbox', { name: 'Operator' });
    await user.click(operator);
    await user.paste('lan.operator@tsolve.io.vn');
    await user.keyboard('{Enter}');
    await screen.findByText(msg('MSG04'));
    expect(query(router).get('action')).toBe('WORKSPACE_REACTIVATED');
    expect(query(router).get('actor')).toBe('lan.operator@tsolve.io.vn');

    await act(async () => {
      await router.navigate(`/audit?workspaceId=${ACME_WORKSPACE}`);
    });
    await screen.findByText('Total 25 items');
    expect(screen.getByText('One Workspace')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Show all Workspaces' }));
    await screen.findByText('Total 28 items');
    expect(query(router).has('workspaceId')).toBe(false);

    await act(async () => {
      await router.navigate(`/audit?signupId=${INITECH_SIGNUP}`);
    });
    await screen.findByText('Total 2 items');
    expect(screen.getByRole('button', { name: 'Show all Sign-ups' })).toBeInTheDocument();
  });

  it('AC-010.4 opens the audit of one Workspace from its row on the Workspaces page (BUG-505)', async () => {
    const user = userEvent.setup();
    const { router } = renderApp('/workspaces', CONSOLE);
    const table = await screen.findByRole('table', { name: 'Workspaces' }, { timeout: 5000 });
    const acme = within(table).getByRole('row', { name: /Acme Corp/ });
    await user.click(within(acme).getByRole('link', { name: 'Audit' }));

    await screen.findByText('Total 25 items');
    expect(screen.getByText('One Workspace')).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/audit');
    expect(query(router).get('workspaceId')).toBe(ACME_WORKSPACE);
  });

  it('AC-010.4 AC-010.7 shows MSG39 on a reversed range, recovers from a list failure and filters by date range', async () => {
    const user = userEvent.setup();
    let calls = 0;
    const onRequest = ({ request }: { request: Request }) => {
      if (new URL(request.url).pathname === '/api/v1/console/audit') calls += 1;
    };
    server.events.on('request:start', onRequest);
    server.use(http.get('*/api/v1/console/audit', () => problem(500, 'MSG06'), { once: true }));
    try {
      const { router } = renderApp('/audit?from=2026-12-10&to=2026-12-09', CONSOLE);
      expect(await screen.findByRole('alert', {}, { timeout: 5000 })).toHaveTextContent(
        msg('MSG39'),
      );
      expect(screen.queryByRole('table', { name: 'Operator Audit' })).not.toBeInTheDocument();
      expect(calls).toBe(0);

      await user.click(screen.getByRole('button', { name: 'Clear date range' }));
      await user.click(await screen.findByRole('button', { name: 'Try again' }));
      await screen.findByText('Total 28 items');
      expect(calls).toBe(2);

      await user.click(screen.getByPlaceholderText('From date'));
      await user.type(screen.getByPlaceholderText('From date'), '09/12/2026{Enter}');
      await user.type(screen.getByPlaceholderText('To date'), '10/12/2026{Enter}');
      await screen.findByText('Total 2 items');
      expect(query(router).get('from')).toBe('2026-12-09');
      expect(query(router).get('to')).toBe('2026-12-10');
      // The picker's clear icon has no role or name; antd marks it with this class.
      const clear = screen
        .getByPlaceholderText('From date')
        .closest('.ant-picker')
        ?.querySelector('.ant-picker-clear');
      await user.click(clear as HTMLElement);
      await screen.findByText('Total 28 items');
      expect(query(router).has('from')).toBe(false);
    } finally {
      server.events.removeListener('request:start', onRequest);
    }
  });
});

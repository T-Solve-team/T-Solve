import { screen, waitFor, within } from '@testing-library/react';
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

  it('AC-010.4 lists entries newest first, 20 per page, and pages through the rest', async () => {
    const user = userEvent.setup();
    const { router } = renderApp('/audit', CONSOLE);
    await screen.findByText('Total 28 items', {}, { timeout: 5000 });
    expect(bodyRows()).toHaveLength(20);
    const newest = within(bodyRows()[0] as HTMLElement);
    expect(newest.getByText('14/12/2026 16:30')).toBeInTheDocument();
    expect(newest.getByText('LOAD · Import job slowed other Workspaces')).toBeInTheDocument();
    expect(
      within(bodyRows()[2] as HTMLElement).getByText(
        'LOAD · Import job slowed other Workspaces (not shared)',
      ),
    ).toBeInTheDocument();
    await user.click(screen.getByTitle('Next Page'));
    await waitFor(() => expect(bodyRows()).toHaveLength(8));
    expect(query(router).get('page')).toBe('2');
    expect(screen.getAllByText('Initech · initech · p***@initech.com')).toHaveLength(2);
  });

  it('AC-010.4 filters by action and exact Operator, back on the first page', async () => {
    const user = userEvent.setup();
    const { router } = renderApp('/audit?page=2', CONSOLE);
    await screen.findByText('Total 28 items', {}, { timeout: 5000 });
    await user.click(screen.getByRole('combobox', { name: 'Action' }));
    await user.click(await screen.findByRole('option', { name: 'Workspace reactivated' }));
    await screen.findByText('Total 12 items');
    expect(query(router).has('page')).toBe(false);
    await user.type(
      screen.getByRole('searchbox', { name: 'Operator' }),
      'lan.operator@tsolve.io.vn{Enter}',
    );
    await screen.findByText(msg('MSG04'));
    expect(query(router).get('action')).toBe('WORKSPACE_REACTIVATED');
    expect(query(router).get('actor')).toBe('lan.operator@tsolve.io.vn');
  });

  it('AC-010.4 opened from a Workspace row shows that Workspace until cleared', async () => {
    const user = userEvent.setup();
    const { router } = renderApp(`/audit?workspaceId=${ACME_WORKSPACE}`, CONSOLE);
    await screen.findByText('Total 25 items', {}, { timeout: 5000 });
    expect(screen.getByText('One Workspace')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Show all Workspaces' }));
    await screen.findByText('Total 28 items');
    expect(query(router).has('workspaceId')).toBe(false);
  });

  it('AC-010.4 filters by a Sign-up', async () => {
    renderApp(`/audit?signupId=${INITECH_SIGNUP}`, CONSOLE);
    await screen.findByText('Total 2 items', {}, { timeout: 5000 });
    expect(screen.getByRole('button', { name: 'Show all Sign-ups' })).toBeInTheDocument();
  });

  it('AC-010.7 shows MSG39 on a reversed range, lists nothing, and lists again once cleared', async () => {
    const user = userEvent.setup();
    const { router } = renderApp('/audit?from=2026-12-10&to=2026-12-09', CONSOLE);
    expect(await screen.findByRole('alert', {}, { timeout: 5000 })).toHaveTextContent(msg('MSG39'));
    expect(screen.queryByRole('table', { name: 'Operator Audit' })).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Clear date range' }));
    await screen.findByText('Total 28 items');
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
  });

  it('AC-010.4 shows the error state with Try again when the list fails', async () => {
    const user = userEvent.setup();
    let calls = 0;
    server.use(
      http.get('*/api/v1/console/audit', () => {
        calls += 1;
        return problem(500, 'MSG06');
      }),
    );
    renderApp('/audit', CONSOLE);
    await user.click(await screen.findByRole('button', { name: 'Try again' }, { timeout: 5000 }));
    await waitFor(() => expect(calls).toBe(2));
  });
});

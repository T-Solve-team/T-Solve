import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';
import { store } from '../mocks/state';

describe('UserListPage', () => {
  beforeAll(async () => {
    await import('./UserListPage');
  });

  it('AC-004.1 displays Workspace users with the SRS columns and named action (BUG-010)', async () => {
    renderApp('/users', { role: 'ADMIN' });
    const table = await screen.findByRole('table', { name: 'Workspace users' }, { timeout: 5000 });
    for (const label of ['Full name', 'Email', 'Department', 'Roles', 'Status', 'Last sign-in']) {
      expect(
        within(table).getByRole('columnheader', { name: new RegExp(label) }),
      ).toBeInTheDocument();
    }
    expect(within(table).getAllByRole('row').slice(1)).toHaveLength(20);
    expect(screen.getByRole('button', { name: 'Add user' })).toBeInTheDocument();
    expect(screen.queryByText('foreign@other.example')).not.toBeInTheDocument();
    expect(screen.getByText('Total 24 items')).toBeInTheDocument();
  });

  it('AC-004.2 searches name/email case-insensitively on Enter and restores it with Back', async () => {
    const user = userEvent.setup();
    const { router } = renderApp('/users?q=USER24', { role: 'ADMIN' });
    expect(
      await screen.findByRole('link', { name: 'Vương Khánh Linh' }, { timeout: 5000 }),
    ).toBeInTheDocument();
    const search = screen.getByRole('searchbox', { name: 'Search' });
    await user.clear(search);
    await user.type(search, 'Bùi Anh{Enter}');
    expect(await screen.findByRole('link', { name: 'Bùi Anh Tuấn' })).toBeInTheDocument();
    expect(new URLSearchParams(router.state.location.search).get('q')).toBe('Bùi Anh');
    await act(() => router.navigate(-1));
    expect(await screen.findByRole('link', { name: 'Vương Khánh Linh' })).toBeInTheDocument();
    expect(screen.getByRole('searchbox', { name: 'Search' })).toHaveValue('USER24');
  });

  it('AC-004.8 AC-004.2 shows MSG02 for a search over 100 characters without changing the query or asking the server, and clears it when Back restores q (BUG-015)', async () => {
    const user = userEvent.setup();
    const { router } = renderApp('/users?q=USER24', { role: 'ADMIN' });
    await screen.findByRole('link', { name: 'Vương Khánh Linh' }, { timeout: 5000 });
    let requests = 0;
    server.use(
      http.get('*/api/v1/users', () => {
        requests += 1;
        return undefined;
      }),
    );
    const search = screen.getByRole('searchbox', { name: 'Search' });
    await user.clear(search);
    await user.type(search, 'Bùi Anh{Enter}');
    await screen.findByRole('link', { name: 'Bùi Anh Tuấn' });
    const searched = requests;
    const searchedQuery = router.state.location.search;
    await user.clear(screen.getByRole('searchbox', { name: 'Search' }));
    await user.paste('x'.repeat(101));
    await user.keyboard('{Enter}');
    expect(screen.getByRole('alert')).toHaveTextContent(
      msg('MSG02', { field_name: 'Search', max_length: 100 }),
    );
    expect(screen.getByRole('searchbox', { name: 'Search' })).toHaveAttribute(
      'aria-invalid',
      'true',
    );
    expect(screen.getByRole('searchbox', { name: 'Search' })).toHaveValue('x'.repeat(101));
    expect(router.state.location.search).toBe(searchedQuery);
    expect(screen.getByRole('link', { name: 'Bùi Anh Tuấn' })).toBeInTheDocument();
    expect(requests).toBe(searched);
    await act(() => router.navigate(-1));
    await screen.findByRole('link', { name: 'Vương Khánh Linh' });
    expect(screen.getByRole('searchbox', { name: 'Search' })).toHaveValue('USER24');
    expect(screen.getByRole('searchbox', { name: 'Search' })).toHaveAttribute(
      'aria-invalid',
      'false',
    );
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('AC-004.2 combines role, Department and status filters and resets pagination', async () => {
    const user = userEvent.setup();
    const { router } = renderApp(
      '/users?page=2&status=ACTIVE&departmentId=00000000-0000-4000-8000-0000000000d2',
      { role: 'ADMIN' },
    );
    await screen.findByRole('table', { name: 'Workspace users' }, { timeout: 5000 });
    await user.click(screen.getByRole('combobox', { name: 'Role' }));
    await user.click(await screen.findByRole('option', { name: 'Employee only' }));
    await waitFor(() =>
      expect(new URLSearchParams(router.state.location.search).get('page')).toBeNull(),
    );
    expect(await screen.findByRole('link', { name: 'Trần Thị Lan' })).toBeInTheDocument();
    expect(await screen.findByText('Total 6 items')).toBeInTheDocument();
    expect(new URLSearchParams(router.state.location.search).get('status')).toBe('ACTIVE');
    expect(new URLSearchParams(router.state.location.search).get('departmentId')).toBe(
      '00000000-0000-4000-8000-0000000000d2',
    );
  });

  it('AC-004.2 submits Department and status changes through their controls', async () => {
    const user = userEvent.setup();
    const { router } = renderApp('/users', { role: 'ADMIN' });
    await screen.findByRole('table', {}, { timeout: 5000 });
    await waitFor(() => expect(screen.getByRole('combobox', { name: 'Department' })).toBeEnabled());
    await user.click(screen.getByRole('combobox', { name: 'Department' }));
    await user.click(await screen.findByRole('option', { name: 'IT' }));
    await user.click(screen.getByRole('combobox', { name: 'Status' }));
    await user.click(await screen.findByRole('option', { name: 'Deactivated' }));
    expect(await screen.findByRole('link', { name: 'Tạ Minh Khang' })).toBeInTheDocument();
    expect(await screen.findByText('Total 2 items')).toBeInTheDocument();
    expect(new URLSearchParams(router.state.location.search).get('departmentId')).toBe(
      '00000000-0000-4000-8000-0000000000d1',
    );
    expect(new URLSearchParams(router.state.location.search).get('status')).toBe('DEACTIVATED');
  });

  it('AC-004.3 pages 20 users at a time and sorts via URL state', async () => {
    const user = userEvent.setup();
    const { router } = renderApp('/users', { role: 'ADMIN' });
    const table = await screen.findByRole('table', { name: 'Workspace users' }, { timeout: 5000 });
    expect(within(table).getAllByRole('row')[1]).toHaveTextContent('Bùi Anh Tuấn');
    await user.click(screen.getByTitle('2'));
    await waitFor(() => expect(within(table).getAllByRole('row')).toHaveLength(5));
    expect(new URLSearchParams(router.state.location.search).get('page')).toBe('2');
    await user.click(within(table).getByRole('columnheader', { name: /Email/ }));
    await waitFor(() => expect(within(table).getAllByRole('row')).toHaveLength(21));
    expect(new URLSearchParams(router.state.location.search).get('page')).toBeNull();
    expect(new URLSearchParams(router.state.location.search).get('sort')).toBe('email,asc');
    expect(within(table).getAllByRole('row')[1]).toHaveTextContent('user1@company.example');
  });

  it('AC-004.4 AC-004.6 displays loading while the list request is pending, then MSG04 when no users match', async () => {
    let finish: (() => void) | undefined;
    const pending = new Promise<void>((resolve) => {
      finish = resolve;
    });
    server.use(
      http.get('*/api/v1/users', async () => {
        await pending;
        return HttpResponse.json({
          content: [],
          page: { size: 20, number: 0, totalElements: 0, totalPages: 0 },
        });
      }),
    );
    renderApp('/users', { role: 'ADMIN' });
    expect(await screen.findByText('Loading ...', {}, { timeout: 5000 })).toBeInTheDocument();
    finish?.();
    expect(await screen.findByText(msg('MSG04'))).toBeInTheDocument();
  });

  it('AC-004.5 displays a list error and successfully retries', async () => {
    const user = userEvent.setup();
    let fails = true;
    server.use(
      http.get('*/api/v1/users', () =>
        fails
          ? problem(500)
          : HttpResponse.json({
              content: [],
              page: { size: 20, number: 0, totalElements: 0, totalPages: 0 },
            }),
      ),
    );
    renderApp('/users', { role: 'ADMIN' });
    expect(await screen.findByRole('alert', {}, { timeout: 5000 })).toHaveTextContent(msg('MSG06'));
    fails = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByText(msg('MSG04'))).toBeInTheDocument();
  });

  it('AC-004.5 shows one error box when the list and the Departments both fail, and Try again reloads both (BUG-803)', async () => {
    let fails = true;
    server.use(
      http.get('*/api/v1/users/departments', () => (fails ? problem(500) : undefined)),
      http.get('*/api/v1/users', () => (fails ? problem(500) : undefined)),
    );
    const user = userEvent.setup();
    const { queryClient } = renderApp('/users', { role: 'ADMIN' });

    await screen.findByRole('alert', {}, { timeout: 5000 });
    await waitFor(() => expect(queryClient.isFetching()).toBe(0), { timeout: 5000 });
    expect(screen.getAllByRole('alert')).toHaveLength(1);

    fails = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(
      await screen.findByRole('table', { name: 'Workspace users' }, { timeout: 5000 }),
    ).toBeInTheDocument();
    await waitFor(() => expect(screen.getByRole('combobox', { name: 'Department' })).toBeEnabled());
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('AC-004.5 surfaces Department lookup failure with retry', async () => {
    let fails = true;
    server.use(http.get('*/api/v1/users/departments', () => (fails ? problem(500) : undefined)));
    const user = userEvent.setup();
    renderApp('/users', { role: 'ADMIN' });
    expect(await screen.findByRole('alert', {}, { timeout: 5000 })).toHaveTextContent(msg('MSG06'));
    expect(screen.getByRole('combobox', { name: 'Department' })).toBeDisabled();
    fails = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    await waitFor(() => expect(screen.getByRole('combobox', { name: 'Department' })).toBeEnabled());
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('AC-004.1 leaves missing names empty and links the email to User Detail (BUG-012)', async () => {
    server.use(
      http.get('*/api/v1/users', () =>
        HttpResponse.json({
          content: [
            {
              id: '10000000-0000-4000-8000-000000000025',
              fullName: null,
              email: 'new@company.example',
              roles: ['EMPLOYEE'],
              departments: [],
              status: 'ACTIVE',
              lastSignInAt: null,
              source: 'T_SOLVE',
              deactivationReason: null,
              handoverOpen: false,
            },
          ],
          page: { size: 20, number: 0, totalElements: 1, totalPages: 1 },
        }),
      ),
    );
    renderApp('/users', { role: 'ADMIN' });
    const table = await screen.findByRole('table', { name: 'Workspace users' }, { timeout: 5000 });
    const row = within(table).getByRole('row', { name: /new@company.example/ });
    expect(within(row).getAllByRole('cell')[0]).toBeEmptyDOMElement();
    expect(within(row).getByRole('link', { name: 'new@company.example' })).toHaveAttribute(
      'href',
      '/users/10000000-0000-4000-8000-000000000025',
    );
  });

  it('AC-014.3 shows the hand-over and removal marks beside the Account', async () => {
    const target = store.users.find((item) => item.email === 'user3@company.example');
    if (!target) throw new Error('Missing fixture');
    target.source = 'JIRA';
    target.handoverOpen = true;
    target.status = 'DEACTIVATED';
    target.deactivationReason = 'REMOVED_FROM_JIRA';
    renderApp('/users?q=user3@', { role: 'ADMIN' });
    const table = await screen.findByRole('table', { name: 'Workspace users' }, { timeout: 5000 });
    const row = within(table).getByRole('row', { name: /user3@company.example/ });
    for (const mark of ['Hand-over open', 'Removed from Jira']) {
      expect(within(row).getByText(mark)).toBeInTheDocument();
    }
    expect(within(row).queryByText('Added by hand')).not.toBeInTheDocument();
  });

  it('AC-014.4 keeps Add user and labels only T_SOLVE Accounts "Added by hand" in the list', async () => {
    const jira = store.users.find((item) => item.email === 'user2@company.example');
    if (!jira) throw new Error('Missing fixture');
    jira.source = 'JIRA';
    renderApp('/users?q=company.example', { role: 'ADMIN' });
    expect(
      await screen.findByRole('button', { name: 'Add user' }, { timeout: 5000 }),
    ).toBeVisible();
    const table = await screen.findByRole('table', { name: 'Workspace users' }, { timeout: 5000 });
    const jiraRow = await within(table).findByRole('row', { name: /user2@company.example/ });
    expect(within(jiraRow).queryByText('Added by hand')).not.toBeInTheDocument();
    const manualRow = within(table).getByRole('row', { name: /user1@company.example/ });
    expect(within(manualRow).getByText('Added by hand')).toBeInTheDocument();
  });

  // The layout itself is CSS (jsdom cannot measure it): these check what turns the cut and the two lines on.
  it('lets the Roles wrap instead of cutting them off (BUG-761)', async () => {
    renderApp('/users?q=user3@', { role: 'ADMIN' });
    const table = await screen.findByRole('table', { name: 'Workspace users' }, { timeout: 5000 });
    const cell = within(table).getByRole('cell', { name: 'Employee, Knowledge Manager' });
    expect(cell).not.toHaveClass('ant-table-cell-ellipsis');
  });

  it('lets long Department names wrap instead of cutting them off (BUG-764)', async () => {
    renderApp('/users?q=user3@', { role: 'ADMIN' });
    const table = await screen.findByRole('table', { name: 'Workspace users' }, { timeout: 5000 });
    const cell = table.querySelector('td[data-label="Department"]');
    expect(cell).toHaveTextContent(/\S/);
    expect(cell).not.toHaveClass('ant-table-cell-ellipsis');
  });

  it('puts the marks beside the status tag, not under it (BUG-762)', async () => {
    renderApp('/users?q=user3@', { role: 'ADMIN' });
    const table = await screen.findByRole('table', { name: 'Workspace users' }, { timeout: 5000 });
    const cell = within(table).getByText('Added by hand').closest('td');
    expect(cell?.querySelector('.ant-flex-vertical')).toBeNull();
  });

  it.each(['/users', '/users/new', '/users/10000000-0000-4000-8000-000000000001'])(
    'AC-004.7 denies a non-Admin at %s',
    async (path) => {
      renderApp(path, { role: 'EMPLOYEE' });
      expect(await screen.findByText(msg('MSG08'), {}, { timeout: 5000 })).toBeInTheDocument();
      expect(screen.queryByRole('table', { name: 'Workspace users' })).not.toBeInTheDocument();
    },
  );
});

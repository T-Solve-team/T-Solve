import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import { getGetUsersQueryKey } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';
import { IT_SPACE_ID } from '../mocks/data';
import { store } from '../mocks/state';

it.each([
  ['AC-005.5', '/users/new'],
  ['AC-007.10', '/users/10000000-0000-4000-8000-000000000003'],
])('%s Enter selects and Tab leaves Department and Spaces unchanged (BUG-683)', async (_, path) => {
  const user = userEvent.setup();
  renderApp(path, { role: 'ADMIN' });
  const department = await screen.findByRole('combobox', { name: 'Department' }, { timeout: 5000 });
  const form = department.closest('form');
  if (!form) throw new Error('Missing user form');
  const fields = within(form);
  const manager = fields.getByRole('checkbox', { name: 'Knowledge Manager' });

  async function chooseAndTab(input: HTMLElement, search: string, label: string) {
    await user.type(input, search);
    await screen.findByRole('option', { name: label });
    fireEvent.keyDown(input, { key: 'Enter', keyCode: 13 });
    expect(fields.getByText(label)).toBeVisible();
    expect(input).toHaveAttribute('aria-expanded', 'true');
    // React derives the option list's event.which from keyCode, which jsdom leaves at zero.
    input.addEventListener(
      'keydown',
      (event) => Object.defineProperty(event, 'keyCode', { value: 9 }),
      { once: true },
    );
    await user.tab();
    await waitFor(() => expect(input).toHaveAttribute('aria-expanded', 'false'));
    expect(fields.getByText(label)).toBeVisible();
  }

  await chooseAndTab(department, 'HR', 'HR');
  expect(manager).toHaveFocus();
  if (path === '/users/new') {
    expect(fields.queryByText('IT')).not.toBeInTheDocument();
    await user.click(manager);
  } else {
    expect(fields.getByText('IT')).toBeVisible();
  }

  const spaces = fields.getByRole('combobox', { name: 'Spaces' });
  await chooseAndTab(spaces, 'hand', 'Engineering Handbook');
  expect(fields.getByRole('button', { name: 'Cancel' })).toHaveFocus();
  if (path === '/users/new') expect(fields.queryByText('IT Knowledge')).not.toBeInTheDocument();
  else expect(fields.getByText('IT Knowledge')).toBeVisible();
});

it('shows "—" for an empty Last sign-in (BUG-814)', async () => {
  const account = store.users.find((item) => item.id === '10000000-0000-4000-8000-000000000003');
  if (!account) throw new Error('Missing seeded user');
  account.lastSignInAt = null;
  renderApp(`/users/${account.id}`, { role: 'ADMIN' });
  const label = await screen.findByText('Last sign-in', {}, { timeout: 5000 });
  expect(label.closest('tr')).toHaveTextContent('Last sign-in—');
});

describe('UserDetailPage creation', () => {
  beforeAll(async () => {
    await import('./UserDetailPage');
  });

  it('CreateUserForm shows only the MSG07 dialog when creation answers 401 (BUG-124)', async () => {
    server.use(http.post('*/api/v1/users', () => problem(401)));
    const user = userEvent.setup();
    const { queryClient } = renderApp('/users/new', { role: 'ADMIN' });
    await user.click(await screen.findByRole('textbox', { name: 'Email' }, { timeout: 5000 }));
    await user.paste('new@company.example');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    const dialog = await screen.findByRole('dialog', { name: msg('MSG07') });
    try {
      await waitFor(() => expect(queryClient.isMutating()).toBe(0));
      expect(screen.getAllByRole('dialog', { name: msg('MSG07') })).toHaveLength(1);
      expect(
        screen.getAllByText(msg('MSG07')).filter((el) => !el.closest('[role="dialog"]')),
      ).toHaveLength(0);
    } finally {
      await user.click(within(dialog).getByRole('button', { name: 'OK' }));
    }
  });

  it('AC-005.1 opens creation mode from Add user', async () => {
    const user = userEvent.setup();
    const { router } = renderApp('/users', { role: 'ADMIN' });
    await user.click(await screen.findByRole('button', { name: 'Add user' }, { timeout: 5000 }));
    expect(
      await screen.findByRole('textbox', { name: 'Email' }, { timeout: 5000 }),
    ).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/users/new');
    expect(screen.getByRole('button', { name: 'Save' })).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Cancel' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/users'));
  });

  it('AC-005.2 validates required, malformed and overlong email without cutting input', async () => {
    const user = userEvent.setup();
    renderApp('/users/new', { role: 'ADMIN' });
    const save = await screen.findByRole('button', { name: 'Save' }, { timeout: 5000 });
    await user.click(save);
    expect(await screen.findByText(msg('MSG01', { field_name: 'Email' }))).toBeInTheDocument();
    const email = screen.getByRole('textbox', { name: 'Email' });
    await user.type(email, 'invalid');
    await user.click(save);
    expect(await screen.findByText(msg('MSG03'))).toBeInTheDocument();
    await user.clear(email);
    const long = `${'a'.repeat(90)}@company.example`;
    await user.type(email, long);
    await user.click(save);
    expect(
      await screen.findByText(msg('MSG02', { field_name: 'Email', max_length: 100 })),
    ).toBeInTheDocument();
    expect(email).toHaveValue(long);
  });

  it.each([
    ['outside@example.org', 'MSG03'],
    ['user1@company.example', 'MSG11'],
    ['user11@company.example', 'MSG111'],
  ] as const)(
    'AC-005.3 AC-005.8 preserves %s and displays %s on rejected creation',
    async (value, code) => {
      const user = userEvent.setup();
      renderApp('/users/new', { role: 'ADMIN' });
      const email = await screen.findByRole('textbox', { name: 'Email' }, { timeout: 5000 });
      await user.type(email, value);
      await user.click(screen.getByRole('button', { name: 'Save' }));
      expect(await screen.findByText(msg(code, { domain: 'company.example' }))).toBeInTheDocument();
      expect(email).toHaveValue(value);
    },
  );

  it('AC-005.4 AC-005.5 keeps Employee selected and disabled, offers only Admin and Knowledge Manager and an optional Department', async () => {
    const user = userEvent.setup();
    renderApp('/users/new', { role: 'ADMIN' });
    await screen.findByRole('textbox', { name: 'Email' }, { timeout: 5000 });
    expect(screen.getByRole('checkbox', { name: 'Admin' })).toBeEnabled();
    expect(screen.getByRole('checkbox', { name: 'Knowledge Manager' })).toBeEnabled();
    expect(screen.getByRole('checkbox', { name: 'Employee' })).toBeChecked();
    expect(screen.getByRole('checkbox', { name: 'Employee' })).toBeDisabled();
    expect(screen.queryByRole('checkbox', { name: 'Project Manager' })).not.toBeInTheDocument();
    expect(screen.queryByRole('checkbox', { name: 'Ticket Resolver' })).not.toBeInTheDocument();
    await user.click(screen.getByRole('combobox', { name: 'Department' }));
    expect(await screen.findByRole('option', { name: 'IT' })).toBeInTheDocument();
  });

  it('AC-005.5 AC-005.7 creates one Account with a UUID Department, invalidates user lists and returns with MSG12 (BUG-014, BUG-021)', async () => {
    const user = userEvent.setup();
    const { router, queryClient } = renderApp('/users/new', { role: 'ADMIN' });
    queryClient.setQueryData(getGetUsersQueryKey({ q: 'another' }), { content: [] });
    await user.type(
      await screen.findByRole('textbox', { name: 'Email' }, { timeout: 5000 }),
      'preview@company.example',
    );
    await user.click(screen.getByRole('combobox', { name: 'Department' }));
    await user.click(await screen.findByRole('option', { name: 'IT' }));
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText(msg('MSG12'))).toBeInTheDocument();
    await waitFor(() => expect(router.state.location.pathname).toBe('/users'));
    expect(queryClient.getQueryState(getGetUsersQueryKey({ q: 'another' }))?.isInvalidated).toBe(
      true,
    );
    expect(
      await screen.findByRole('link', { name: 'preview@company.example' }, { timeout: 5000 }),
    ).toBeInTheDocument();
    expect(store.users.find((item) => item.email === 'preview@company.example')).toMatchObject({
      source: 'T_SOLVE',
      departments: [{ name: 'IT' }],
    });
  });

  it('AC-005.6 requires API-provided Spaces and shows assignment conflicts', async () => {
    for (const n of [6, 7]) {
      const manager = store.users.find((item) => item.id.endsWith(String(n).padStart(12, '0')));
      if (!manager) throw new Error('Missing fixture');
      manager.roles = ['EMPLOYEE', 'KNOWLEDGE_MANAGER'];
      manager.spaceIds.push(IT_SPACE_ID);
    }
    const user = userEvent.setup();
    renderApp('/users/new', { role: 'ADMIN' });
    await user.type(
      await screen.findByRole('textbox', { name: 'Email' }, { timeout: 5000 }),
      'new@company.example',
    );
    await user.click(screen.getByRole('checkbox', { name: 'Knowledge Manager' }));
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText(msg('MSG01', { field_name: 'Spaces' }))).toBeInTheDocument();
    await user.click(screen.getByRole('combobox', { name: 'Spaces' }));
    await user.click(await screen.findByRole('option', { name: 'IT Knowledge' }));
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(
      await screen.findByText(msg('MSG117', { space_name: 'IT Knowledge' })),
    ).toBeInTheDocument();
  });

  it('AC-005.6 finds a Space by its name when typing in the Spaces list (BUG-645)', async () => {
    const user = userEvent.setup();
    const { container } = renderApp('/users/new', { role: 'ADMIN' });
    await screen.findByRole('textbox', { name: 'Email' }, { timeout: 5000 });
    await user.click(screen.getByRole('checkbox', { name: 'Knowledge Manager' }));
    await user.click(screen.getByRole('combobox', { name: 'Spaces' }));
    await user.keyboard('handbook');
    const handbook = await screen.findByRole('option', { name: 'Engineering Handbook' });
    expect(screen.queryByRole('option', { name: 'IT Knowledge' })).not.toBeInTheDocument();
    await user.click(handbook);
    expect(within(container).getByText('Engineering Handbook')).toBeVisible();
  });

  it('AC-005.7 retains input after a network failure and allows retry (BUG-022, BUG-073)', async () => {
    let fails = true;
    server.use(http.post('*/api/v1/users', () => (fails ? problem(500) : undefined)));
    const user = userEvent.setup();
    renderApp('/users/new', { role: 'ADMIN' });
    const email = await screen.findByRole('textbox', { name: 'Email' }, { timeout: 5000 });
    await user.type(email, 'retry@company.example');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    expect(email).toHaveValue('retry@company.example');
    await waitFor(() => expect(screen.getByRole('button', { name: 'Save' })).toBeEnabled());
    fails = false;
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText(msg('MSG12'))).toBeInTheDocument();
  });

  it('AC-005.7 keeps Save named and disabled during a pending request (BUG-013, BUG-022, BUG-073)', async () => {
    let finish: (() => void) | undefined;
    let calls = 0;
    const pending = new Promise<void>((resolve) => {
      finish = resolve;
    });
    server.use(
      http.post('*/api/v1/users', async () => {
        calls++;
        await pending;
        return HttpResponse.json(
          {
            id: '10000000-0000-4000-8000-000000000100',
            email: 'pending@company.example',
            roles: ['EMPLOYEE'],
            fullName: null,
            departments: [],
            status: 'ACTIVE',
            lastSignInAt: null,
            source: 'T_SOLVE',
            deactivationReason: null,
            handoverOpen: false,
          },
          { status: 201 },
        );
      }),
    );
    const user = userEvent.setup();
    const { queryClient } = renderApp('/users/new', { role: 'ADMIN' });
    await user.type(
      await screen.findByRole('textbox', { name: 'Email' }, { timeout: 5000 }),
      'pending@company.example',
    );
    const save = screen.getByRole('button', { name: 'Save' });
    try {
      await user.dblClick(save);
      await waitFor(() => expect(save).toBeDisabled());
      expect(screen.getByRole('button', { name: 'Save' })).toBe(save);
      expect(save).toHaveAttribute('aria-busy', 'true');
      expect(calls).toBe(1);
      expect(screen.getByRole('textbox', { name: 'Email' })).toHaveValue('pending@company.example');
    } finally {
      finish?.();
      await waitFor(() => expect(queryClient.isMutating()).toBe(0));
    }
    expect(await screen.findByText(msg('MSG12'))).toBeInTheDocument();
  });

  it('AC-005.6 retries failed Department and creation option lookups before showing assignment controls', async () => {
    let departmentsFail = true;
    let optionsFail = true;
    server.use(
      http.get('*/api/v1/users/departments', () =>
        departmentsFail ? problem(500) : HttpResponse.json([]),
      ),
      // A different message tells the two failures apart.
      http.get('*/api/v1/users/creation-options', () =>
        optionsFail
          ? problem(500, 'MSG04')
          : HttpResponse.json({ companyDomain: 'company.example', spaces: [] }),
      ),
    );
    const user = userEvent.setup();
    renderApp('/users/new', { role: 'ADMIN' });
    expect(await screen.findByRole('alert', {}, { timeout: 5000 })).toHaveTextContent(msg('MSG06'));
    departmentsFail = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent(msg('MSG04')));
    optionsFail = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByRole('textbox', { name: 'Email' })).toBeInTheDocument();
    // No Department to choose from.
    expect(screen.getAllByText(msg('MSG04'))).toHaveLength(1);
    await user.click(screen.getByRole('checkbox', { name: 'Knowledge Manager' }));
    await waitFor(() => expect(screen.getAllByText(msg('MSG04'))).toHaveLength(2));
  });
});

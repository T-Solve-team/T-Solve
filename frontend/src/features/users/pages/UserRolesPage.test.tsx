import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import { MOCK_USERS } from '@/mocks/session';
import {
  getGetUserDetailQueryKey,
  getGetUsersQueryKey,
  getUserDetail,
  updateUserRoles,
  type UserDetail,
} from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { setDevUser } from '@/shared/auth';
import { DEPARTMENTS, HANDBOOK_SPACE_ID, HR_DEPARTMENT_ID, IT_SPACE_ID } from '../mocks/data';
import { store } from '../mocks/state';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';

const account = (n: number) => `10000000-0000-4000-8000-${String(n).padStart(12, '0')}`;

describe('User Detail roles and assignments', () => {
  beforeAll(async () => {
    await import('./UserDetailPage');
  });

  function makeJira(n: number) {
    const target = store.users.find((item) => item.id === account(n));
    if (!target) throw new Error('Missing fixture');
    target.source = 'JIRA';
    return target;
  }

  it('AC-014.2 shows read-only Jira fields and editable manual fields', async () => {
    makeJira(3);
    const user = userEvent.setup();
    renderApp(`/users/${account(3)}`, { role: 'ADMIN' });
    await screen.findByRole('button', { name: 'Save' }, { timeout: 5000 });
    // Email, full name, Department, Project Manager and Resolver are each labelled.
    expect(screen.getAllByText('From Jira')).toHaveLength(5);
    expect(screen.queryByText('Added by hand')).not.toBeInTheDocument();
    const form = within(screen.getByRole('form', { name: 'User roles' }));
    expect(form.getByRole('combobox', { name: 'Department' })).toBeDisabled();
    expect(form.getByRole('checkbox', { name: 'Project Manager' })).toBeDisabled();
    expect(form.getByRole('checkbox', { name: 'Ticket Resolver' })).toBeDisabled();
    expect(form.getByRole('checkbox', { name: 'Admin' })).toBeEnabled();
    expect(form.getByRole('checkbox', { name: 'Knowledge Manager' })).toBeEnabled();
    await user.click(form.getByRole('checkbox', { name: 'Admin' }));
    await user.click(form.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    expect((await getUserDetail(account(3))).roles).toContain('ADMIN');
  });

  it.each(['T_SOLVE', 'JIRA'] as const)(
    'AC-014.2 displays and saves a deleted Department according to the %s source (BUG-729)',
    async (source) => {
      if (source === 'JIRA') makeJira(2);
      let submitted: unknown;
      server.use(
        http.get('*/api/v1/users/departments', () =>
          HttpResponse.json(DEPARTMENTS.filter((item) => item.departmentId !== HR_DEPARTMENT_ID)),
        ),
        http.put(`*/api/v1/users/${account(2)}`, async ({ request }) => {
          submitted = await request.clone().json();
          // Let the usual roles handler validate and save the request.
          return undefined;
        }),
      );
      const user = userEvent.setup();
      const { queryClient } = renderApp(`/users/${account(2)}`, { role: 'ADMIN' });
      const form = within(
        await screen.findByRole('form', { name: 'User roles' }, { timeout: 5000 }),
      );
      const department = form.getByRole('combobox', { name: 'Department' });
      expect(form.queryByText(HR_DEPARTMENT_ID)).not.toBeInTheDocument();
      if (source === 'JIRA') {
        expect(department).toBeDisabled();
        expect(form.getByText('HR (Deleted)')).toBeVisible();
      } else {
        expect(department).toBeEnabled();
        expect(form.queryByText(/HR/)).not.toBeInTheDocument();
      }

      await user.click(form.getByRole('checkbox', { name: 'Admin' }));
      await user.click(form.getByRole('button', { name: 'Save' }));
      expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
      expect(submitted).toMatchObject({
        departmentIds: source === 'JIRA' ? [HR_DEPARTMENT_ID] : [],
      });
      await waitFor(() => expect(queryClient.isFetching()).toBe(0));
    },
  );

  it('AC-014.2 labels the two Project Roles "From Projects" while no Jira role is mapped', async () => {
    server.use(
      http.get('*/api/v1/identity/jira-mapping', () =>
        HttpResponse.json({ projectRoles: [], groups: [], categories: [] }),
      ),
    );
    makeJira(3);
    renderApp(`/users/${account(3)}`, { role: 'ADMIN' });
    expect(await screen.findAllByText('From Projects', {}, { timeout: 5000 })).toHaveLength(2);
    expect(screen.getAllByText('From Jira')).toHaveLength(3);
  });

  it('AC-014.3 shows the hand-over and removal marks on User Detail', async () => {
    const target = makeJira(11);
    target.handoverOpen = true;
    target.status = 'DEACTIVATED';
    target.deactivationReason = 'REMOVED_FROM_JIRA';
    renderApp(`/users/${account(11)}`, { role: 'ADMIN' });
    await screen.findByRole('button', { name: 'Save' }, { timeout: 5000 });
    for (const mark of ['Hand-over open', 'Removed from Jira']) {
      expect(screen.getByText(mark)).toBeInTheDocument();
    }
  });

  it('AC-014.2 AC-014.3 AC-014.4 AC-014.5 labels a manual Account "Added by hand" with an editable Department and no marks, then shows the synchronised fields read-only after a sync takeover', async () => {
    const { queryClient } = renderApp(`/users/${account(2)}`, { role: 'ADMIN' });
    await screen.findByRole('button', { name: 'Save' }, { timeout: 5000 });
    const form = within(screen.getByRole('form', { name: 'User roles' }));
    expect(screen.queryByText('From Jira')).not.toBeInTheDocument();
    expect(form.getByRole('combobox', { name: 'Department' })).toBeEnabled();
    expect(form.getByRole('checkbox', { name: 'Project Manager' })).toBeDisabled();
    expect(form.getByRole('checkbox', { name: 'Ticket Resolver' })).toBeDisabled();
    expect(form.getByRole('checkbox', { name: 'Admin' })).toBeEnabled();
    for (const mark of ['Hand-over open', 'Removed from Jira']) {
      expect(screen.queryByText(mark)).not.toBeInTheDocument();
    }
    expect(screen.getByText('Added by hand')).toBeInTheDocument();
    makeJira(2);
    await act(async () => {
      await queryClient.refetchQueries({ queryKey: getGetUserDetailQueryKey(account(2)) });
    });
    await waitFor(() =>
      expect(screen.getByRole('combobox', { name: 'Department' })).toBeDisabled(),
    );
    expect(screen.getAllByText('From Jira')).toHaveLength(5);
    expect(screen.queryByText('Added by hand')).not.toBeInTheDocument();
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
  });

  it('AC-014.7 keeps the unsaved form when the server refuses a Jira-owned edit with MSG01', async () => {
    server.use(
      http.put('*/api/v1/users/:userId', () =>
        problem(400, 'MSG01', {
          params: { field_name: 'Roles' },
          fieldErrors: [{ field: 'roles', code: 'MSG01', params: { field_name: 'Roles' } }],
        }),
      ),
    );
    makeJira(2);
    const user = userEvent.setup();
    renderApp(`/users/${account(2)}`, { role: 'ADMIN' });
    await screen.findByRole('button', { name: 'Save' }, { timeout: 5000 });
    await user.click(screen.getByRole('checkbox', { name: 'Admin' }));
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText(msg('MSG01', { field_name: 'Roles' }))).toBeInTheDocument();
    expect(screen.getByRole('checkbox', { name: 'Admin' })).toBeChecked();
    await waitFor(() => expect(screen.getByRole('button', { name: 'Save' })).toBeEnabled());
  });

  it('AC-007.1 loads confirmed roles, Department and managed Spaces into the edit form', async () => {
    renderApp(`/users/${account(3)}`, { role: 'ADMIN' });
    expect(
      await screen.findByRole('button', { name: 'Save' }, { timeout: 5000 }),
    ).toBeInTheDocument();
    expect(screen.getByRole('checkbox', { name: 'Knowledge Manager' })).toBeChecked();
    expect(screen.getByRole('checkbox', { name: 'Employee' })).toBeChecked();
    expect(screen.getByRole('checkbox', { name: 'Employee' })).toBeDisabled();
    expect(screen.getByRole('combobox', { name: 'Department' })).toBeInTheDocument();
    expect(screen.getAllByText('IT Knowledge').length).toBeGreaterThan(0);
    expect(screen.getByRole('combobox', { name: 'Spaces' })).toBeInTheDocument();
  });

  it('AC-007.1 retries failed Department and Space lookups before the edit form and shows an empty state when they list nothing', async () => {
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
    renderApp(`/users/${account(3)}`, { role: 'ADMIN' });
    expect(await screen.findByRole('alert', {}, { timeout: 5000 })).toHaveTextContent(msg('MSG06'));
    departmentsFail = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent(msg('MSG04')));
    optionsFail = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    const form = within(await screen.findByRole('form', { name: 'User roles' }));
    expect(form.getAllByText(msg('MSG04'))).toHaveLength(2);
  });

  it('AC-007.2 adds a second Department retaining Employee', async () => {
    const user = userEvent.setup();
    renderApp(`/users/${account(2)}`, { role: 'ADMIN' });
    await screen.findByRole('button', { name: 'Save' }, { timeout: 5000 });
    const form = within(screen.getByRole('form', { name: 'User roles' }));
    await user.click(form.getByRole('combobox', { name: 'Department' }));
    await user.click(await screen.findByRole('option', { name: 'IT' }));
    await user.click(form.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    expect(screen.getByRole('checkbox', { name: 'Employee' })).toBeChecked();
    expect((await getUserDetail(account(2))).departments.map((item) => item.name)).toEqual([
      'HR',
      'IT',
    ]);
  });

  it('AC-007.3 adds a Department to a manual Project Manager without a Project hand-over', async () => {
    const user = userEvent.setup();
    renderApp(`/users/${account(5)}`, { role: 'ADMIN' });
    await screen.findByRole('button', { name: 'Save' }, { timeout: 5000 });
    const form = within(screen.getByRole('form', { name: 'User roles' }));
    await user.click(form.getByRole('combobox', { name: 'Department' }));
    await user.click(await screen.findByRole('option', { name: 'HR' }));
    await user.click(form.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    const after = await getUserDetail(account(5));
    expect(after.departments.map((item) => item.name)).toEqual(['HR', 'IT']);
    expect(new Set(after.roles)).toEqual(new Set(['EMPLOYEE', 'PROJECT_MANAGER']));
  });

  it('AC-007.4 explains the disabled own Admin role without hover (BUG-036)', async () => {
    renderApp(`/users/${account(1)}`, { role: 'ADMIN' });
    await screen.findByRole('button', { name: 'Save' }, { timeout: 5000 });
    const form = within(screen.getByRole('form', { name: 'User roles' }));
    expect(form.getByRole('checkbox', { name: 'Admin' })).toBeChecked();
    expect(form.getByRole('checkbox', { name: 'Admin' })).toBeDisabled();
    expect(form.getByRole('checkbox', { name: 'Admin' })).toHaveAccessibleDescription(
      msg('MSG113'),
    );
    expect(screen.getByText(msg('MSG113'))).toBeVisible();
  });

  it('AC-007.5 keeps the Ticket Resolver role and its memberships on an update', async () => {
    const user = userEvent.setup();
    const { queryClient } = renderApp(`/users/${account(4)}`, { role: 'ADMIN' });
    await screen.findByRole('button', { name: 'Save' }, { timeout: 5000 });
    const resolver = screen.getByRole('checkbox', { name: 'Ticket Resolver' });
    expect(resolver).toBeChecked();
    expect(resolver).toBeDisabled();
    await user.click(screen.getByRole('checkbox', { name: 'Admin' }));
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    const after = await getUserDetail(account(4));
    expect(after.roles).toEqual(expect.arrayContaining(['TICKET_RESOLVER', 'ADMIN']));
    expect(after.ticketResolverProjectIds).toHaveLength(4);
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
  });

  it('AC-007.7 exposes assignment errors and restores editing after a refused assignment (BUG-039)', async () => {
    server.use(
      http.put('*/api/v1/users/:userId', () =>
        problem(409, 'MSG117', {
          params: { space_name: 'Engineering Handbook' },
          fieldErrors: [
            { field: 'spaceIds', code: 'MSG117', params: { space_name: 'Engineering Handbook' } },
          ],
        }),
      ),
    );
    const user = userEvent.setup();
    const { queryClient } = renderApp(`/users/${account(4)}`, { role: 'ADMIN' });
    await screen.findByRole('button', { name: 'Save' }, { timeout: 5000 });
    await user.click(screen.getByRole('checkbox', { name: 'Knowledge Manager' }));
    await user.click(screen.getByRole('combobox', { name: 'Spaces' }));
    await user.click(await screen.findByRole('option', { name: 'Engineering Handbook' }));
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await waitFor(() =>
      expect(screen.getByText(msg('MSG117', { space_name: 'Engineering Handbook' }))).toBeVisible(),
    );
    expect(screen.getByRole('checkbox', { name: 'Knowledge Manager' })).toBeEnabled();
    expect(screen.getByRole('checkbox', { name: 'Knowledge Manager' })).toBeChecked();
    expect((await getUserDetail(account(4))).roles).not.toContain('KNOWLEDGE_MANAGER');
    server.resetHandlers();
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    expect((await getUserDetail(account(4))).roles).toContain('KNOWLEDGE_MANAGER');
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
  });

  it('AC-007.2 finds a Space by its name when typing in the Spaces list (BUG-611)', async () => {
    const user = userEvent.setup();
    renderApp(`/users/${account(4)}`, { role: 'ADMIN' });
    const form = within(await screen.findByRole('form', { name: 'User roles' }, { timeout: 5000 }));
    await user.click(form.getByRole('checkbox', { name: 'Knowledge Manager' }));
    await user.click(form.getByRole('combobox', { name: 'Spaces' }));
    await user.keyboard('handbook');
    const handbook = await screen.findByRole('option', { name: 'Engineering Handbook' });
    expect(screen.queryByRole('option', { name: 'IT Knowledge' })).not.toBeInTheDocument();
    await user.click(handbook);
    expect(form.getByText('Engineering Handbook')).toBeVisible();
  });

  it('AC-007.6 refreshes session and invalidates cached lists after saving (BUG-033)', async () => {
    let sessionReads = 0;
    server.use(
      http.get('*/api/v1/me', () => {
        sessionReads++;
        return HttpResponse.json(MOCK_USERS.admin);
      }),
    );
    const user = userEvent.setup();
    const { queryClient } = renderApp(`/users/${account(2)}`, { role: 'ADMIN' });
    queryClient.setQueryData(getGetUsersQueryKey({ q: 'cached' }), { content: [] });
    await screen.findByRole('button', { name: 'Save' }, { timeout: 5000 });
    await user.click(screen.getByRole('checkbox', { name: 'Admin' }));
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    expect(queryClient.getQueryState(getGetUsersQueryKey({ q: 'cached' }))?.isInvalidated).toBe(
      true,
    );
    expect(sessionReads).toBeGreaterThanOrEqual(2);
    expect(screen.getByRole('checkbox', { name: 'Admin' })).toBeChecked();
    // Saving remounts the form and refetches its assignment options after the success toast.
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
  });

  it('AC-007.7 Cancel restores the current roles and Department after a background refetch (BUG-037)', async () => {
    const user = userEvent.setup();
    const { queryClient } = renderApp(`/users/${account(2)}`, { role: 'ADMIN' });
    await screen.findByRole('button', { name: 'Save' }, { timeout: 5000 });
    const latest: UserDetail = {
      ...(await getUserDetail(account(2))),
      roles: ['EMPLOYEE', 'TICKET_RESOLVER'],
      departments: [{ departmentId: '00000000-0000-4000-8000-0000000000d2', name: 'HR' }],
    };
    server.use(http.get(`*/api/v1/users/${account(2)}`, () => HttpResponse.json(latest)));
    await act(async () => {
      await queryClient.refetchQueries({ queryKey: getGetUserDetailQueryKey(account(2)) });
    });
    await waitFor(() =>
      expect(screen.getByRole('checkbox', { name: 'Ticket Resolver' })).toBeChecked(),
    );
    await user.click(screen.getByRole('checkbox', { name: 'Admin' }));
    await user.click(screen.getByRole('button', { name: 'Cancel' }));
    expect(screen.getByRole('checkbox', { name: 'Admin' })).not.toBeChecked();
    expect(screen.getByRole('checkbox', { name: 'Ticket Resolver' })).toBeChecked();
    expect(screen.getByText('HR', { exact: true })).toBeVisible();
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
  });

  it('AC-009.8 keeps role edits and prevents submission until recipient lookup retries successfully', async () => {
    server.use(http.get('*/api/v1/users/:userId/handover-options', () => problem(500)));
    const user = userEvent.setup();
    const { queryClient } = renderApp(`/users/${account(3)}`, { role: 'ADMIN' });
    await screen.findByRole('button', { name: 'Save' }, { timeout: 5000 });
    await user.click(screen.getByRole('checkbox', { name: 'Knowledge Manager' }));
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Save' })).toBeDisabled();
    expect(screen.getByRole('checkbox', { name: 'Knowledge Manager' })).not.toBeChecked();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect((await getUserDetail(account(3))).roles).toContain('KNOWLEDGE_MANAGER');
    expect(queryClient.isMutating()).toBe(0);
    server.resetHandlers();
    // Two clicks before React re-renders: the second one must not start a second lookup.
    const retry = screen.getByRole('button', { name: 'Try again' });
    act(() => {
      retry.click();
      retry.click();
    });
    const dialog = await screen.findByRole('dialog', { name: 'Hand Over Responsibilities' });
    expect(
      await within(dialog).findByRole('combobox', { name: 'IT Knowledge' }),
    ).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
  });

  it('AC-009.2 submits co-manager role removal directly without handover', async () => {
    const coManager = store.users.find((item) => item.id === account(7));
    if (!coManager) throw new Error('Missing fixture');
    coManager.spaceIds.push(IT_SPACE_ID);
    const user = userEvent.setup();
    const { queryClient } = renderApp(`/users/${account(3)}`, { role: 'ADMIN' });
    await screen.findByRole('button', { name: 'Save' }, { timeout: 5000 });
    await user.click(screen.getByRole('checkbox', { name: 'Knowledge Manager' }));
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect((await getUserDetail(account(3))).managedSpaces).toEqual([]);
    expect(coManager.spaceIds).toContain(IT_SPACE_ID);
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
  });

  it('AC-007.3 AC-009.2 AC-009.6 preserves roles and Space ownership on cancellation, retries a failed handover and hands the Space over once', async () => {
    const target = store.users.find((item) => item.id === account(3));
    if (!target) throw new Error('Missing fixture');
    // An Account without a name is shown by its email.
    target.fullName = null;
    const user = userEvent.setup();
    const { queryClient } = renderApp(`/users/${account(3)}`, { role: 'ADMIN' });
    await screen.findByRole('button', { name: 'Save' }, { timeout: 5000 });
    await user.click(screen.getByRole('checkbox', { name: 'Knowledge Manager' }));
    await user.click(screen.getByRole('button', { name: 'Save' }));
    let dialog = await screen.findByRole('dialog', { name: 'Hand Over Responsibilities' });
    expect(dialog).toHaveTextContent(target.email);
    await within(dialog).findByRole('combobox', { name: 'IT Knowledge' });
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect((await getUserDetail(account(3))).roles).toContain('KNOWLEDGE_MANAGER');
    expect(store.spaceHistory).toEqual([]);
    let fails = true;
    let calls = 0;
    let finish: (() => void) | undefined;
    const pending = new Promise<void>((resolve) => {
      finish = resolve;
    });
    server.use(
      http.put('*/api/v1/users/:userId', async () => {
        calls++;
        if (fails) return problem(500);
        await pending;
        return undefined;
      }),
    );
    await user.click(screen.getByRole('button', { name: 'Save' }));
    dialog = await screen.findByRole('dialog', { name: 'Hand Over Responsibilities' });
    await user.click(await within(dialog).findByRole('combobox', { name: 'IT Knowledge' }));
    await user.click(await screen.findByRole('option', { name: /Võ Thanh Tâm/ }));
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    expect(within(dialog).getByText(/Võ Thanh Tâm/)).toBeInTheDocument();
    expect(store.spaceHistory).toEqual([]);
    expect((await getUserDetail(account(3))).roles).toContain('KNOWLEDGE_MANAGER');
    fails = false;
    try {
      await user.dblClick(within(dialog).getByRole('button', { name: 'Save' }));
      await waitFor(() => expect(calls).toBe(2));
      // Escape cannot close the popup while the request runs.
      fireEvent.keyDown(dialog, { key: 'Escape', code: 'Escape', keyCode: 27 });
      expect(
        screen.getByRole('dialog', { name: 'Hand Over Responsibilities' }),
      ).toBeInTheDocument();
    } finally {
      finish?.();
    }
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    expect(calls).toBe(2);
    const after = await getUserDetail(account(3));
    expect(after.roles).not.toContain('KNOWLEDGE_MANAGER');
    expect(after.managedSpaces).toEqual([]);
    expect(store.spaceHistory).toHaveLength(1);
    expect((await getUserDetail(account(7))).managedSpaces.map((space) => space.name)).toContain(
      'IT Knowledge',
    );
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
  });

  it('AC-007.17 hands over only Spaces when removing Knowledge Manager and keeps the Ticket Resolver role', async () => {
    setDevUser('admin');
    await updateUserRoles(account(4), {
      roles: ['EMPLOYEE', 'TICKET_RESOLVER', 'KNOWLEDGE_MANAGER'],
      departmentIds: [],
      spaceIds: [HANDBOOK_SPACE_ID],
    });
    const user = userEvent.setup();
    const { queryClient } = renderApp(`/users/${account(4)}`, { role: 'ADMIN' });
    await screen.findByRole('button', { name: 'Save' }, { timeout: 5000 });
    await user.click(screen.getByRole('checkbox', { name: 'Knowledge Manager' }));
    await user.click(screen.getByRole('button', { name: 'Save' }));
    const handover = await screen.findByRole('dialog', { name: 'Hand Over Responsibilities' });
    expect(
      within(handover).queryByRole('combobox', { name: 'IT Support' }),
    ).not.toBeInTheDocument();
    await user.click(
      await within(handover).findByRole('combobox', { name: 'Engineering Handbook' }),
    );
    await user.click(await screen.findByRole('option', { name: /Võ Thanh Tâm/ }));
    await user.click(within(handover).getByRole('button', { name: 'Save' }));
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    const after = await getUserDetail(account(4));
    expect(after.roles).toEqual(['EMPLOYEE', 'TICKET_RESOLVER']);
    expect(after.ticketResolverProjectIds).toHaveLength(4);
    expect(after.managedSpaces).toEqual([]);
    expect((await getUserDetail(account(7))).managedSpaces.map((space) => space.spaceId)).toContain(
      HANDBOOK_SPACE_ID,
    );
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
  });

  it('AC-007.7 displays assignment field errors in handover without hiding the error or choices (BUG-026)', async () => {
    server.use(
      http.put('*/api/v1/users/:userId', () =>
        problem(409, 'MSG117', {
          params: { space_name: 'Engineering Handbook' },
          fieldErrors: [
            { field: 'spaceIds', code: 'MSG117', params: { space_name: 'Engineering Handbook' } },
          ],
        }),
      ),
    );
    const user = userEvent.setup();
    renderApp(`/users/${account(3)}`, { role: 'ADMIN' });
    await screen.findByRole('button', { name: 'Save' }, { timeout: 5000 });
    await user.click(screen.getByRole('checkbox', { name: 'Knowledge Manager' }));
    await user.click(screen.getByRole('button', { name: 'Save' }));
    const dialog = await screen.findByRole('dialog', { name: 'Hand Over Responsibilities' });
    await user.click(await within(dialog).findByRole('combobox', { name: 'IT Knowledge' }));
    await user.click(await screen.findByRole('option', { name: /Võ Thanh Tâm/ }));
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    expect(
      await screen.findByText(msg('MSG117', { space_name: 'Engineering Handbook' })),
    ).toBeInTheDocument();
    expect(within(dialog).getByText(/Võ Thanh Tâm/)).toBeInTheDocument();
    expect((await getUserDetail(account(3))).roles).toContain('KNOWLEDGE_MANAGER');
  });

  it('AC-007.7 disables role controls, sends one update while saving, retains edits on a failed save and resets only on Cancel (BUG-028)', async () => {
    let finish: (() => void) | undefined;
    let calls = 0;
    const pending = new Promise<void>((resolve) => {
      finish = resolve;
    });
    server.use(
      http.put('*/api/v1/users/:userId', async () => {
        calls++;
        await pending;
        return problem(500);
      }),
    );
    const user = userEvent.setup();
    renderApp(`/users/${account(2)}`, { role: 'ADMIN' });
    await screen.findByRole('button', { name: 'Save' }, { timeout: 5000 });
    const admin = screen.getByRole('checkbox', { name: 'Admin' });
    await user.click(admin);
    const save = screen.getByRole('button', { name: 'Save' });
    try {
      // Two submits before React re-renders: the second one must not send a second update.
      const form = screen.getByRole('form', { name: 'User roles' });
      fireEvent.submit(form);
      fireEvent.submit(form);
      await waitFor(() => expect(save).toBeDisabled());
      expect(calls).toBe(1);
      expect(save).toHaveAccessibleName('Save');
      expect(save).toHaveAttribute('aria-busy', 'true');
      expect(admin).toBeDisabled();
    } finally {
      finish?.();
    }
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    await waitFor(() => expect(save).toBeEnabled());
    // A failed save retains the edits; only Cancel resets them.
    expect(admin).toBeChecked();
    await user.click(screen.getByRole('button', { name: 'Cancel' }));
    await waitFor(() => expect(screen.getByRole('checkbox', { name: 'Admin' })).not.toBeChecked());
  });
});

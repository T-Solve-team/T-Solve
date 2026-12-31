import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import type { GrantWikiPermissionsRequest, WikiSpaceSettings } from '@/shared/api';
import {
  getGetWikiSpaceSettingsMockHandler,
  getListWikiPermissionCandidatesMockHandler,
  getListWikiSpacesMockHandler,
} from '@/shared/api/generated/wiki/wiki.msw';
import { problem } from '@/shared/api/mocks';
import { formatDateTime } from '@/shared/lib';
import { msg } from '@/shared/messages';
import { paths } from '@/shared/routing';
import { errorPageStyles } from '@/shared/ui';
import { renderApp } from '@/test/render';

const SPACE = '00000000-0000-4000-8000-0000000000a1';
const DEPARTMENT = '00000000-0000-4000-8000-0000000000d2';
const USER = '00000000-0000-4000-8000-000000000002';
const DATE = '2026-11-15T08:00:00Z';
const lan: WikiSpaceSettings['users'][number] = {
  permissionId: '00000000-0000-4000-8000-000000000502',
  userId: USER,
  fullName: 'Tran Thi Lan',
  email: 'lan.tran@company.example',
  homeDepartments: [],
  active: false,
  grantedBy: 'Le Thu Huong',
  grantedAt: DATE,
};
const settings: WikiSpaceSettings = {
  spaceId: SPACE,
  name: 'IT Space',
  departmentName: 'IT',
  knowledgeManagers: ['Le Thu Huong', 'Nguyen Van An'],
  ownDepartment: { departmentId: '00000000-0000-4000-8000-0000000000d1', name: 'IT', locked: true },
  departments: [
    {
      permissionId: '00000000-0000-4000-8000-000000000501',
      departmentId: DEPARTMENT,
      name: 'HR',
      grantedBy: 'Le Thu Huong',
      grantedAt: DATE,
    },
  ],
  users: [lan],
  confluence: null,
};
const binh: WikiSpaceSettings['users'][number] = {
  ...lan,
  permissionId: '00000000-0000-4000-8000-000000000509',
  userId: '00000000-0000-4000-8000-000000000009',
  fullName: 'Nguyen Van Binh',
};
const candidates = {
  departments: [{ departmentId: DEPARTMENT, name: 'HR' }],
  users: [
    {
      userId: USER,
      fullName: 'Tran Thi Lan',
      email: 'lan.tran@company.example',
      homeDepartments: ['HR', 'IT'],
    },
  ],
};

beforeEach(() => server.use(getGetWikiSpaceSettingsMockHandler(settings)));

async function openGrant() {
  const user = userEvent.setup();
  renderApp(paths.spaceSettings(SPACE), { role: 'KNOWLEDGE_MANAGER' });
  await user.click(await screen.findByRole('button', { name: 'Grant access' }, { timeout: 5000 }));
  const dialog = await screen.findByRole('dialog');
  return { user, dialog };
}

describe('SpaceSettingsPage permissions', () => {
  it('keeps every Users column inside a 1366 px screen (BUG-719)', async () => {
    renderApp(paths.spaceSettings(SPACE), { role: 'KNOWLEDGE_MANAGER' });
    const table = await screen.findByRole('table', { name: 'Users' }, { timeout: 5000 });
    const widths = Array.from(table.querySelectorAll('col'), (col) => parseInt(col.style.width));
    // 1366 minus the side menu (224), the content and card padding and a scrollbar.
    expect(widths.reduce((sum, width) => sum + width, 0)).toBeLessThanOrEqual(1000);
    expect(parseInt(table.style.width)).toBeLessThanOrEqual(1000);
  });

  it('AC-006.11 shows the Space header, required tables and locked own Department first with MSG107, joins every Knowledge Manager name, and shows a dash and MSG04 when there are none', async () => {
    const user = userEvent.setup();
    const view = renderApp(paths.spaceSettings(SPACE), { role: 'KNOWLEDGE_MANAGER' });
    expect(
      await screen.findByRole('heading', { name: 'IT Space' }, { timeout: 5000 }),
    ).toBeInTheDocument();
    expect(screen.getByText('Knowledge Manager')).toBeInTheDocument();
    // Every Knowledge Manager name is joined with a comma.
    expect(screen.getByText('Le Thu Huong, Nguyen Van An')).toBeInTheDocument();
    expect(screen.getAllByText('Le Thu Huong').length).toBeGreaterThan(0);
    expect(screen.getByRole('tab', { name: 'Permissions' })).toHaveAttribute(
      'aria-selected',
      'true',
    );
    const departments = within(screen.getByRole('table', { name: 'Departments' }));
    expect(departments.getAllByRole('columnheader').map((cell) => cell.textContent)).toEqual([
      'Department',
      'Granted by',
      'Date',
      'Remove',
    ]);
    const own = departments.getAllByRole('row')[1];
    if (!own) throw new Error('Missing own Department');
    expect(within(own).getByText('IT')).toBeInTheDocument();
    expect(within(own).queryByRole('button', { name: 'Remove' })).not.toBeInTheDocument();
    expect(within(own).queryByText('Le Thu Huong')).not.toBeInTheDocument();
    await user.hover(within(own).getByRole('img', { name: 'Locked' }));
    expect(await screen.findByRole('tooltip')).toHaveTextContent(msg('MSG107'));
    const users = within(screen.getByRole('table', { name: 'Users' }));
    expect(users.getAllByRole('columnheader').map((cell) => cell.textContent)).toEqual([
      'Full name',
      'Email',
      'Departments',
      'Granted by',
      'Date',
      'Remove',
    ]);
    const row = users.getByRole('row', { name: /Tran Thi Lan/ });
    expect(within(row).getByText('lan.tran@company.example')).toBeInTheDocument();
    expect(within(row).getByText(formatDateTime(DATE))).toBeInTheDocument();
    expect(within(row).getByText('—')).toBeInTheDocument();
    expect(within(row).getByRole('button', { name: 'Remove' })).toBeEnabled();
    // No Knowledge Managers and no permissions: a dash, MSG04, and only the own Department.
    server.use(
      getGetWikiSpaceSettingsMockHandler({
        ...settings,
        knowledgeManagers: [],
        users: [],
        departments: [],
      }),
    );
    await act(() => view.queryClient.invalidateQueries());
    expect(await screen.findByText(msg('MSG04'))).toBeInTheDocument();
    expect(screen.getByText('Knowledge Manager').closest('tr')).toHaveTextContent(
      'Knowledge Manager—',
    );
    expect(screen.getByRole('table', { name: 'Departments' })).toHaveTextContent('IT');
    expect(screen.queryByRole('button', { name: 'Remove' })).not.toBeInTheDocument();
  });

  it('AC-006.11 leaves a Knowledge Manager without a full name out of the names (BUG-603)', async () => {
    for (const knowledgeManagers of [
      ['Le Thu Huong', null],
      [null, 'Le Thu Huong'],
    ]) {
      server.use(
        http.get('*/api/v1/wiki/spaces/:spaceId/settings', () =>
          HttpResponse.json({ ...settings, knowledgeManagers }),
        ),
      );
      const view = renderApp(paths.spaceSettings(SPACE), { role: 'KNOWLEDGE_MANAGER' });
      const row = (await screen.findByText('Knowledge Manager')).closest('tr');
      expect(row?.lastElementChild?.textContent).toBe('Knowledge ManagerLe Thu Huong');
      view.unmount();
    }
  });

  it('AC-006.11 shows an error with retry for the Space list, then loading and an in-place settings error with retry', async () => {
    let release = () => {};
    const pending = new Promise<void>((resolve) => {
      release = resolve;
    });
    server.use(
      http.get('*/api/v1/wiki/spaces', () => problem(500)),
      http.get('*/api/v1/wiki/spaces/:spaceId/settings', async () => {
        await pending;
        return problem(500);
      }),
    );
    const user = userEvent.setup();
    renderApp(paths.spaceSettings(SPACE), { role: 'KNOWLEDGE_MANAGER' });
    expect(await screen.findByRole('alert', {}, { timeout: 5000 })).toHaveTextContent(msg('MSG06'));
    server.use(
      getListWikiSpacesMockHandler([
        {
          spaceId: SPACE,
          name: 'IT Space',
          departmentName: 'IT',
          accessLevel: 'KNOWLEDGE_MANAGER',
        },
      ]),
    );
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByText('Loading ...', {}, { timeout: 5000 })).toBeInTheDocument();
    release();
    await waitFor(() => expect(screen.queryByText('Loading ...')).not.toBeInTheDocument());
    expect(await screen.findByRole('alert')).toHaveTextContent(msg('MSG06'));
    server.use(getGetWikiSpaceSettingsMockHandler(settings));
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByRole('heading', { name: 'IT Space' })).toBeInTheDocument();
  });

  it('AC-006.12 reports a candidate error and retries it, keeps selections after a failed grant, grants Departments and users once, and shows MSG04 without candidates', async () => {
    let current: WikiSpaceSettings = settings;
    const save = vi.fn<(body: GrantWikiPermissionsRequest) => void>();
    let release = () => {};
    const pending = new Promise<void>((resolve) => {
      release = resolve;
    });
    server.use(
      http.get('*/api/v1/wiki/spaces/:spaceId/settings', () => HttpResponse.json(current)),
      http.get('*/api/v1/wiki/spaces/:spaceId/permission-candidates', () => problem(500)),
    );
    const { user, dialog } = await openGrant();
    // A candidate query error is reported in the popup and retried there.
    expect(await within(dialog).findByRole('alert')).toHaveTextContent(msg('MSG06'));
    expect(within(dialog).getByRole('button', { name: 'Save' })).toBeDisabled();
    server.use(getListWikiPermissionCandidatesMockHandler(candidates));
    await user.click(within(dialog).getByRole('button', { name: 'Try again' }));
    await user.click(await within(dialog).findByRole('combobox', { name: 'Departments' }));
    // A failed grant keeps the selection and sends nothing more after Cancel.
    server.use(http.post('*/api/v1/wiki/spaces/:spaceId/permissions', () => problem(404, 'MSG04')));
    await user.click(await screen.findByRole('option', { name: 'HR' }));
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    expect(await within(dialog).findByText(msg('MSG04'))).toBeInTheDocument();
    expect(within(dialog).getByText('HR')).toBeInTheDocument();
    expect(screen.queryByText(msg('MSG05'))).not.toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    // Both id lists are sent once; the popup closes, MSG05 shows and the tables refresh.
    server.use(
      http.post('*/api/v1/wiki/spaces/:spaceId/permissions', async ({ request }) => {
        save((await request.json()) as GrantWikiPermissionsRequest);
        await pending;
        current = { ...settings, users: [lan, binh] };
        server.use(getListWikiPermissionCandidatesMockHandler({ departments: [], users: [] }));
        return new HttpResponse(null, { status: 201 });
      }),
    );
    await user.click(screen.getByRole('button', { name: 'Grant access' }));
    const grant = await screen.findByRole('dialog', { name: 'Grant Access' });
    await user.click(await within(grant).findByRole('combobox', { name: 'Departments' }));
    await user.click(await screen.findByRole('option', { name: 'HR' }));
    await user.click(within(grant).getByRole('combobox', { name: 'Users' }));
    await user.click(
      await screen.findByRole('option', {
        name: 'Tran Thi Lan (lan.tran@company.example) · HR, IT',
      }),
    );
    await user.dblClick(within(grant).getByRole('button', { name: 'Save' }));
    await waitFor(() =>
      expect(save).toHaveBeenCalledExactlyOnceWith({
        departmentIds: [DEPARTMENT],
        userIds: [USER],
      }),
    );
    expect(within(grant).getByRole('button', { name: 'Save' })).toBeDisabled();
    release();
    await waitFor(() => expect(screen.getAllByText(msg('MSG05'))).toHaveLength(1));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(await screen.findByRole('row', { name: /Nguyen Van Binh/ })).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Grant access' }));
    expect(
      await within(await screen.findByRole('dialog')).findByText(msg('MSG04')),
    ).toBeInTheDocument();
    expect(within(screen.getByRole('dialog')).getByRole('button', { name: 'Save' })).toBeDisabled();
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Cancel' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
  });

  it('AC-006.12 lists a user without a full name by the email only (BUG-610)', async () => {
    server.use(
      http.get('*/api/v1/wiki/spaces/:spaceId/permission-candidates', () =>
        HttpResponse.json({
          ...candidates,
          users: [
            {
              userId: '00000000-0000-4000-8000-000000000003',
              fullName: null,
              email: 'new.user@company.example',
              homeDepartments: [],
            },
            ...candidates.users,
          ],
        }),
      ),
    );
    const { user, dialog } = await openGrant();
    await user.click(await within(dialog).findByRole('combobox', { name: 'Users' }));
    expect(
      await screen.findByRole('option', { name: 'new.user@company.example' }),
    ).toBeInTheDocument();
    expect(
      screen.getByRole('option', { name: 'Tran Thi Lan (lan.tran@company.example) · HR, IT' }),
    ).toBeInTheDocument();
  });

  it('AC-006.13 confirms Remove with MSG106, cancels safely, keeps the row after a failure, then refreshes with MSG05 (BUG-721)', async () => {
    let current: WikiSpaceSettings = settings;
    const remove = vi.fn<(id: string) => void>();
    let failRemove = true;
    server.use(
      http.get('*/api/v1/wiki/spaces/:spaceId/settings', () => HttpResponse.json(current)),
      http.delete('*/api/v1/wiki/permissions/:permissionId', ({ params }) => {
        remove(String(params.permissionId));
        if (failRemove) return problem(403, 'MSG08');
        current = {
          ...current,
          departments: current.departments.filter(
            (item) => item.permissionId !== params.permissionId,
          ),
          users: current.users.filter((item) => item.permissionId !== params.permissionId),
        };
        return new HttpResponse(null, { status: 204 });
      }),
    );
    const user = userEvent.setup();
    renderApp(paths.spaceSettings(SPACE), { role: 'KNOWLEDGE_MANAGER' });
    const departmentId = settings.departments[0]?.permissionId;
    const userId = settings.users[0]?.permissionId;
    for (const name of ['HR', 'Tran Thi Lan']) {
      const row = await screen.findByRole('row', { name: new RegExp(name) }, { timeout: 5000 });
      await user.click(within(row).getByRole('button', { name: 'Remove' }));
      let confirm = await screen.findByRole('dialog');
      expect(confirm).toHaveTextContent(msg('MSG106', { grantee: name, space_name: 'IT Space' }));
      await user.click(within(confirm).getByRole('button', { name: 'Cancel' }));
      await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
      expect(remove).not.toHaveBeenCalledWith(name === 'HR' ? departmentId : userId);
      await user.click(within(row).getByRole('button', { name: 'Remove' }));
      confirm = await screen.findByRole('dialog');
      if (name === 'HR') {
        await user.click(within(confirm).getByRole('button', { name: 'Remove access' }));
        expect(await screen.findByText(msg('MSG08'))).toBeInTheDocument();
        expect(row).toBeInTheDocument();
        expect(confirm).toBeInTheDocument();
        expect(screen.queryByText(msg('MSG05'))).not.toBeInTheDocument();
        failRemove = false;
        // jsdom never ends the spinner's leave animation, so the name may still start with "loading" (BUG-721).
        const retry = within(confirm).getByRole('button', { name: /Remove access$/ });
        await waitFor(() => expect(retry).toBeEnabled());
        await user.click(retry);
      } else await user.click(within(confirm).getByRole('button', { name: 'Remove access' }));
      await waitFor(() =>
        expect(screen.getAllByText(msg('MSG05'))).toHaveLength(name === 'HR' ? 1 : 2),
      );
      await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
      expect(screen.queryByRole('row', { name: new RegExp(name) })).not.toBeInTheDocument();
    }
    expect(remove.mock.calls.map(([id]) => id)).toEqual([departmentId, departmentId, userId]);
  });

  it('AC-006.13 asks MSG106 with the email of a user without a full name (BUG-646)', async () => {
    server.use(
      http.get('*/api/v1/wiki/spaces/:spaceId/settings', () =>
        HttpResponse.json({ ...settings, users: [{ ...lan, fullName: null }] }),
      ),
    );
    const user = userEvent.setup();
    renderApp(paths.spaceSettings(SPACE), { role: 'KNOWLEDGE_MANAGER' });
    const row = await screen.findByRole(
      'row',
      { name: /lan\.tran@company\.example/ },
      { timeout: 5000 },
    );
    await user.click(within(row).getByRole('button', { name: 'Remove' }));
    expect(await screen.findByRole('dialog')).toHaveTextContent(
      msg('MSG106', { grantee: lan.email, space_name: 'IT Space' }),
    );
  });

  it('AC-006.12 AC-006.13 grants and revokes through stateful mocks and offers the revoked Department again (BUG-284)', async () => {
    server.resetHandlers();
    const { user, dialog } = await openGrant();
    expect(within(dialog).getByRole('button', { name: 'Save' })).toBeDisabled();
    await user.click(await within(dialog).findByRole('combobox', { name: 'Departments' }));
    expect(screen.queryByRole('option', { name: 'IT' })).not.toBeInTheDocument();
    await user.click(await screen.findByRole('option', { name: 'HR' }));
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    const row = await screen.findByRole('row', { name: /^HR/ });
    await user.click(within(row).getByRole('button', { name: 'Remove' }));
    await user.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Remove access' }),
    );
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(screen.queryByRole('row', { name: /^HR/ })).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Grant access' }));
    const reopened = await screen.findByRole('dialog');
    expect(within(reopened).getByRole('button', { name: 'Save' })).toBeDisabled();
    await user.click(await within(reopened).findByRole('combobox', { name: 'Departments' }));
    expect(await screen.findByRole('option', { name: 'HR' })).toBeInTheDocument();
  });

  it('AC-006.14 shows no access as the outlined panel of the other 403 pages (BUG-810)', async () => {
    renderApp(paths.spaceSettings('00000000-0000-4000-8000-0000000000a2'), { role: 'EMPLOYEE' });
    const message = await screen.findByText(msg('MSG08'), {}, { timeout: 5000 });
    expect(message.closest('.ant-result')).toHaveClass(errorPageStyles.root ?? '');
    expect(document.querySelector('.ant-result-image')).toBeNull();
  });

  it('AC-006.14 shows MSG08 for a non-manager with each role and honors a server denial even when the Space list still calls the user a manager', async () => {
    for (const role of ['EMPLOYEE', 'KNOWLEDGE_MANAGER'] as const) {
      const read = vi.fn(() => settings);
      server.use(getGetWikiSpaceSettingsMockHandler(read));
      const view = renderApp(paths.spaceSettings('00000000-0000-4000-8000-0000000000a2'), { role });
      expect(await screen.findByText(msg('MSG08'), {}, { timeout: 5000 })).toBeInTheDocument();
      await waitFor(() => expect(view.queryClient.isFetching()).toBe(0));
      expect(read).not.toHaveBeenCalled();
      expect(screen.queryByRole('button', { name: 'Grant access' })).not.toBeInTheDocument();
      view.unmount();
    }
    server.use(http.get('*/api/v1/wiki/spaces/:spaceId/settings', () => problem(403, 'MSG08')));
    renderApp(paths.spaceSettings(SPACE), { role: 'KNOWLEDGE_MANAGER' });
    expect(await screen.findByText(msg('MSG08'), {}, { timeout: 5000 })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Grant access' })).not.toBeInTheDocument();
  });
});

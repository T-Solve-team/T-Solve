import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { delay, http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import { getListDepartmentsQueryKey, type DepartmentRef } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { paths } from '@/shared/routing';
import { renderApp } from '@/test/render';

const DEPARTMENTS_URL = '*/api/v1/departments';
const DEPARTMENT_LIST_URL = '*/api/v1/departments';

function recordDepartmentPosts() {
  const requests: Request[] = [];
  const onStart = ({ request }: { request: Request }) => {
    if (
      request.method === 'POST' &&
      new URL(request.url).pathname.endsWith('/api/v1/departments')
    ) {
      requests.push(request);
    }
  };
  server.events.on('request:start', onStart);
  onTestFinished(() => server.events.removeListener('request:start', onStart));
  return requests;
}

async function openDepartmentModal(user: ReturnType<typeof userEvent.setup>) {
  await user.click(
    await screen.findByRole('button', { name: 'New Department' }, { timeout: 5000 }),
  );
  return screen.findByRole('dialog', { name: 'New Department' });
}

const departmentName = (dialog: HTMLElement) =>
  within(dialog).getByRole('textbox', { name: 'Department name' });
const saveButton = (dialog: HTMLElement) => within(dialog).getByRole('button', { name: 'Save' });

async function expectModalClosed() {
  // jsdom does not finish CSS animations; dispatch the end event antd expects on exit.
  await waitFor(() => {
    const dialog = screen.queryByRole('dialog', { name: 'New Department' });
    if (dialog) expect(dialog).toHaveClass('ant-zoom-leave-active');
  });
  const dialog = screen.queryByRole('dialog', { name: 'New Department' });
  if (dialog) fireEvent(dialog, new Event('webkitAnimationEnd'));
  await waitFor(() =>
    expect(screen.queryByRole('dialog', { name: 'New Department' })).not.toBeInTheDocument(),
  );
}

describe('WorkspaceSettingsPage', () => {
  it('NewDepartmentModal shows only the MSG07 dialog when creation answers 401 (BUG-124)', async () => {
    server.use(http.post(DEPARTMENTS_URL, () => problem(401)));
    const user = userEvent.setup();
    const { queryClient } = renderApp('/workspace-settings', { role: 'ADMIN' });
    const form = await openDepartmentModal(user);
    await user.click(departmentName(form));
    await user.paste('Support');
    await user.click(saveButton(form));
    await screen.findAllByText(msg('MSG07'));
    try {
      await waitFor(() => expect(queryClient.isMutating()).toBe(0));
      expect(
        screen.getAllByRole('dialog').filter((el) => el.textContent?.includes(msg('MSG07'))),
      ).toHaveLength(1);
      expect(
        screen.getAllByText(msg('MSG07')).filter((el) => !el.closest('[role="dialog"]')),
      ).toHaveLength(0);
    } finally {
      const expired = screen
        .queryAllByRole('dialog')
        .find((el) => el.textContent?.includes(msg('MSG07')));
      if (expired) await user.click(within(expired).getByRole('button', { name: 'OK' }));
    }
  });

  // 2.2 opens only after Setup (KAN-119): the company information section loads a set-up Workspace.
  beforeEach(() => {
    server.use(
      http.get('*/api/v1/workspace', () =>
        HttpResponse.json({
          companyName: 'Example Company',
          jiraSiteUrl: 'https://company.atlassian.net',
          jiraAppConnected: false,
          jiraAppTokenReceivedAt: null,
          jiraAppVersion: null,
          jiraAppUpdateAvailable: false,
          jiraAppInstallUrl: null,
          workingHours: {
            start: '08:00',
            end: '17:00',
            weekdays: ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY'],
            timeZone: 'Asia/Ho_Chi_Minh',
          },
        }),
      ),
    );
  });

  it('AC-002.1 AC-004.1 shows New Department and the Active Departments in a Name-only table, each name a link to its Department Detail', async () => {
    renderApp('/workspace-settings', { role: 'ADMIN' });
    const table = await screen.findByRole('table', { name: 'Departments' }, { timeout: 5000 });
    expect(screen.getByRole('button', { name: 'New Department' })).toBeInTheDocument();
    expect(within(table).getAllByRole('columnheader')).toHaveLength(1);
    expect(within(table).getByRole('columnheader', { name: 'Name' })).toBeInTheDocument();
    expect(await within(table).findByRole('link', { name: 'IT' })).toHaveAttribute(
      'href',
      paths.departmentDetail('00000000-0000-4000-8000-0000000000d1'),
    );
    expect(within(table).getByRole('link', { name: 'HR' })).toHaveAttribute(
      'href',
      paths.departmentDetail('00000000-0000-4000-8000-0000000000d2'),
    );
  });

  it('AC-002.2 shows Loading ... in place of the table and keeps New Department', async () => {
    server.use(
      http.get(DEPARTMENT_LIST_URL, async () => {
        await delay('infinite');
        return HttpResponse.json([]);
      }),
    );
    renderApp('/workspace-settings', { role: 'ADMIN' });
    expect(
      await screen.findByRole('button', { name: 'New Department' }, { timeout: 5000 }),
    ).toBeInTheDocument();
    expect(screen.getByText('Loading ...')).toBeInTheDocument();
    expect(screen.queryByRole('table', { name: 'Departments' })).not.toBeInTheDocument();
  });

  it('AC-006.12 names Company information when only that section fails (BUG-823)', async () => {
    server.use(http.get('*/api/v1/workspace', () => problem(500, 'MSG06')));
    renderApp('/workspace-settings', { role: 'ADMIN' });

    const alert = await screen.findByRole('alert', {}, { timeout: 5000 });
    expect(alert).toHaveTextContent(msg('MSG_NEW_LOAD_1', { section_name: 'Company information' }));
    expect(alert).toHaveTextContent(msg('MSG06'));
    const table = await screen.findByRole('table', { name: 'Departments' }, { timeout: 5000 });
    expect(await within(table).findByRole('row', { name: 'IT' })).toBeInTheDocument();
  });

  it('AC-002.3 shows one error box when the company and the Departments both fail, and Try again reloads both (BUG-803)', async () => {
    let fails = true;
    server.use(
      http.get('*/api/v1/workspace', () => (fails ? problem(500, 'MSG06') : undefined)),
      http.get(DEPARTMENT_LIST_URL, () => (fails ? problem(500, 'MSG06') : undefined)),
    );
    const user = userEvent.setup();
    const { queryClient } = renderApp('/workspace-settings', { role: 'ADMIN' });

    await screen.findByRole('alert', {}, { timeout: 5000 });
    await waitFor(() => expect(queryClient.isFetching()).toBe(0), { timeout: 5000 });
    expect(screen.getAllByRole('alert')).toHaveLength(1);
    // No empty card left under the box; New Department stays (AC-002.3).
    expect(screen.queryByRole('switch', { name: 'Show deleted' })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'New Department' })).toBeInTheDocument();

    fails = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    const table = await screen.findByRole('table', { name: 'Departments' }, { timeout: 5000 });
    expect(await within(table).findByRole('row', { name: 'IT' })).toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('AC-002.3 shows MSG06 with retry instead of the table and keeps New Department', async () => {
    server.use(http.get(DEPARTMENT_LIST_URL, () => problem(500, 'MSG06'), { once: true }));
    const user = userEvent.setup();
    renderApp('/workspace-settings', { role: 'ADMIN' });
    expect(await screen.findByRole('alert', {}, { timeout: 5000 })).toHaveTextContent(msg('MSG06'));
    expect(screen.queryByRole('table', { name: 'Departments' })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'New Department' })).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    const table = await screen.findByRole('table', { name: 'Departments' });
    expect(await within(table).findByRole('row', { name: 'IT' })).toBeInTheDocument();
  });

  it('AC-002.4 shows MSG04 inside the table when there are no Active Departments', async () => {
    server.use(http.get(DEPARTMENT_LIST_URL, () => HttpResponse.json([])));
    renderApp('/workspace-settings', { role: 'ADMIN' });
    const table = await screen.findByRole('table', { name: 'Departments' }, { timeout: 5000 });
    expect(within(table).getByText(msg('MSG04'))).toBeInTheDocument();
  });

  it('AC-002.5 AC-002.6 AC-002.7 opens New Department empty and required, and refuses a blank or 51-character name without a POST', async () => {
    const requests = recordDepartmentPosts();
    const user = userEvent.setup();
    renderApp('/workspace-settings', { role: 'ADMIN' });
    const dialog = await openDepartmentModal(user);
    const input = departmentName(dialog);
    expect(input).toHaveValue('');
    expect(input).toBeRequired();
    expect(within(dialog).getByRole('button', { name: 'Cancel' })).toBeInTheDocument();
    await user.type(input, '   ');
    await user.click(saveButton(dialog));
    const required = msg('MSG01', { field_name: 'Department name' });
    expect(await within(dialog).findByText(required)).toBeInTheDocument();
    expect(input).toHaveAccessibleDescription(required);
    const value = 'x'.repeat(51);
    await user.clear(input);
    await user.paste(value);
    await user.click(saveButton(dialog));
    const tooLong = msg('MSG02', { field_name: 'Department name', max_length: 50 });
    expect(await within(dialog).findByText(tooLong)).toBeInTheDocument();
    // The MSG01 of the blank try fades out first.
    await waitFor(() => expect(input).toHaveAccessibleDescription(tooLong));
    expect(input).toHaveValue(value);
    expect(screen.getByRole('dialog', { name: 'New Department' })).toBe(dialog);
    expect(requests).toHaveLength(0);
  });

  it('AC-002.8 sends exactly the trimmed name in one POST however many times Save is clicked', async () => {
    let finish: (() => void) | undefined;
    const pending = new Promise<void>((resolve) => {
      finish = resolve;
    });
    const bodies: unknown[] = [];
    server.use(
      http.post(DEPARTMENTS_URL, async ({ request }) => {
        bodies.push(await request.json());
        await pending;
        return HttpResponse.json({ departmentId: 'd-2', name: 'IT Support' }, { status: 201 });
      }),
    );
    const user = userEvent.setup();
    const { queryClient } = renderApp('/workspace-settings', { role: 'ADMIN' });
    try {
      const dialog = await openDepartmentModal(user);
      await user.click(departmentName(dialog));
      await user.paste('  IT Support  ');
      const save = saveButton(dialog);
      await user.dblClick(save);
      await waitFor(() => expect(bodies).toEqual([{ name: 'IT Support' }]));
      await user.click(save);
      expect(bodies).toHaveLength(1);
      expect(screen.getByRole('dialog', { name: 'New Department' })).toBe(dialog);
    } finally {
      finish?.();
      await waitFor(() => expect(queryClient.isMutating()).toBe(0));
    }
    await expectModalClosed();
    expect(bodies).toHaveLength(1);
  });

  it('AC-002.9 closes on 201, shows MSG05 and refreshes every query and the table', async () => {
    const departments: DepartmentRef[] = [{ departmentId: 'd-1', name: 'IT' }];
    let getCalls = 0;
    let getCallsAtPost = 0;
    server.use(
      http.get(DEPARTMENT_LIST_URL, () => {
        getCalls++;
        return HttpResponse.json(departments);
      }),
      http.post(DEPARTMENTS_URL, () => {
        getCallsAtPost = getCalls;
        const created: DepartmentRef = { departmentId: 'd-2', name: 'IT Support' };
        departments.push(created);
        return HttpResponse.json(created, { status: 201 });
      }),
    );
    const user = userEvent.setup();
    const { queryClient } = renderApp('/workspace-settings', { role: 'ADMIN' });
    const table = await screen.findByRole('table', { name: 'Departments' }, { timeout: 5000 });
    expect(await within(table).findByRole('row', { name: 'IT' })).toBeInTheDocument();
    const dialog = await openDepartmentModal(user);
    await user.click(departmentName(dialog));
    await user.paste('IT Support');
    await user.click(saveButton(dialog));
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    await expectModalClosed();
    const refreshedTable = screen.getByRole('table', { name: 'Departments' });
    expect(
      await within(refreshedTable).findByRole('row', { name: 'IT Support' }),
    ).toBeInTheDocument();
    expect(getCallsAtPost).toBeGreaterThan(0);
    expect(getCalls).toBeGreaterThan(getCallsAtPost);
    expect(queryClient.getQueryData(getListDepartmentsQueryKey())).toEqual(departments);
  });

  it('AC-002.10 shows MSG43 below the name on 409 and keeps the popup and typed name', async () => {
    server.use(
      http.post(DEPARTMENTS_URL, () =>
        problem(409, 'MSG43', { fieldErrors: [{ field: 'name', code: 'MSG43' }] }),
      ),
    );
    const user = userEvent.setup();
    renderApp('/workspace-settings', { role: 'ADMIN' });
    const dialog = await openDepartmentModal(user);
    const input = departmentName(dialog);
    await user.click(input);
    await user.paste('IT');
    await user.click(saveButton(dialog));
    expect(await within(dialog).findByText(msg('MSG43'))).toBeInTheDocument();
    expect(input).toHaveAccessibleDescription(msg('MSG43'));
    expect(input).toHaveValue('IT');
    expect(screen.getByRole('dialog', { name: 'New Department' })).toBe(dialog);
  });

  it.each([[500, 'MSG06']] as const)(
    'AC-002.11 shows %s %s and keeps the popup and typed name',
    async (status, code) => {
      server.use(http.post(DEPARTMENTS_URL, () => problem(status, code)));
      const user = userEvent.setup();
      renderApp('/workspace-settings', { role: 'ADMIN' });
      const dialog = await openDepartmentModal(user);
      const input = departmentName(dialog);
      await user.click(input);
      await user.paste('IT Support');
      await user.click(saveButton(dialog));
      expect(await screen.findByText(msg(code))).toBeInTheDocument();
      expect(screen.getByRole('dialog', { name: 'New Department' })).toBe(dialog);
      expect(input).toHaveValue('IT Support');
    },
  );

  it.each(['Cancel'] as const)(
    'AC-002.12 closes with %s without a POST and reopens with an empty name',
    async (action) => {
      const requests = recordDepartmentPosts();
      const user = userEvent.setup();
      renderApp('/workspace-settings', { role: 'ADMIN' });
      const dialog = await openDepartmentModal(user);
      await user.click(departmentName(dialog));
      await user.paste('Unsaved Department');
      await user.click(within(dialog).getByRole('button', { name: action }));
      await expectModalClosed();
      expect(requests).toHaveLength(0);
      const reopened = await openDepartmentModal(user);
      expect(departmentName(reopened)).toHaveValue('');
      expect(requests).toHaveLength(0);
    },
  );

  it('AC-002.13 shows MSG08 and no New Department button for an Employee', async () => {
    renderApp('/workspace-settings', { role: 'EMPLOYEE' });
    expect(await screen.findByText(msg('MSG08'), {}, { timeout: 5000 })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'New Department' })).not.toBeInTheDocument();
  });

  it('AC-002.14 ignores Cancel and Close while saving and closes after success', async () => {
    let finish: (() => void) | undefined;
    const pending = new Promise<void>((resolve) => {
      finish = resolve;
    });
    const requests = recordDepartmentPosts();
    server.use(
      http.post(DEPARTMENTS_URL, async () => {
        await pending;
        return HttpResponse.json({ departmentId: 'd-2', name: 'IT Support' }, { status: 201 });
      }),
    );
    const user = userEvent.setup();
    const { queryClient } = renderApp('/workspace-settings', { role: 'ADMIN' });
    try {
      const dialog = await openDepartmentModal(user);
      await user.click(departmentName(dialog));
      await user.paste('IT Support');
      await user.click(saveButton(dialog));
      await waitFor(() => expect(requests).toHaveLength(1));
      await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
      expect(screen.getByRole('dialog', { name: 'New Department' })).toBe(dialog);
      await user.click(within(dialog).getByRole('button', { name: 'Close' }));
      await user.keyboard('{Escape}');
      expect(screen.getByRole('dialog', { name: 'New Department' })).toBe(dialog);
      expect(departmentName(dialog)).toHaveValue('IT Support');
      expect(requests).toHaveLength(1);
    } finally {
      finish?.();
      await waitFor(() => expect(queryClient.isMutating()).toBe(0));
    }
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    await expectModalClosed();
  });
});

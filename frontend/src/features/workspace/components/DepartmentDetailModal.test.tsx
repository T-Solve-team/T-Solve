import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { delay, http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import {
  createDepartment,
  getDepartment,
  getGetUserDepartmentsQueryKey,
  getGetUsersQueryKey,
  updateDepartment,
  type DepartmentDetail,
  type DepartmentProjectOption,
} from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { paths } from '@/shared/routing';
import { renderApp } from '@/test/render';
import { resetMockData } from '../mocks/handlers';

const IT_ID = '00000000-0000-4000-8000-0000000000d1';
const HR_ID = '00000000-0000-4000-8000-0000000000d2';
const ONE_URL = `*/api/v1/departments/${IT_ID}`;
const OPS: DepartmentProjectOption = {
  projectId: '00000000-0000-4000-8000-0000000000e1',
  jiraProjectKey: 'OPS',
};
const SUP: DepartmentProjectOption = {
  projectId: '00000000-0000-4000-8000-0000000000e2',
  jiraProjectKey: 'SUP',
};
const HELP =
  'Leave it as None for a Department that does not handle support requests. Issues from the Knowledge Chatbot are created in this Project with the type Task.';

/** The IT Department as the server answers it, with OPS and SUP and no default Project unless given. */
const itDetail = (
  name = 'IT',
  defaultProject: DepartmentProjectOption | null = null,
): DepartmentDetail => ({ departmentId: IT_ID, name, defaultProject, projects: [OPS, SUP] });

const popup = () => screen.findByRole('dialog', { name: 'Department Detail' }, { timeout: 5000 });
/** Queries inside the open popup: the Departments table on 2.2 also shows the Department names. */
const inPopup = () => within(screen.getByRole('dialog', { name: 'Department Detail' }));
const nameField = () => screen.findByRole('textbox', { name: 'Department name' });
const editButton = () => screen.findByRole('button', { name: 'Edit' }, { timeout: 5000 });
const saveButton = () => screen.getByRole('button', { name: 'Save' });
const projectSelect = () => screen.getByRole('combobox', { name: 'Default Project' });
const projectOptions = () => screen.getAllByRole('option').map((option) => option.textContent);

type User = ReturnType<typeof userEvent.setup>;

function openIt(role: 'ADMIN' | 'EMPLOYEE' = 'ADMIN') {
  return renderApp(paths.departmentDetail(IT_ID), { role });
}

async function startEdit(user: User) {
  await user.click(await editButton());
  return nameField();
}

async function chooseProject(user: User, key: string) {
  await user.click(projectSelect());
  await user.click(await screen.findByRole('option', { name: key }));
}

async function typeName(user: User, text: string) {
  const input = await nameField();
  await user.clear(input);
  if (text) await user.paste(text);
  return input;
}

function recordPuts() {
  const requests: Request[] = [];
  const onStart = ({ request }: { request: Request }) => {
    if (
      request.method === 'PUT' &&
      new URL(request.url).pathname === `/api/v1/departments/${IT_ID}`
    )
      requests.push(request);
  };
  server.events.on('request:start', onStart);
  onTestFinished(() => server.events.removeListener('request:start', onStart));
  return requests;
}

describe('DepartmentDetailModal', () => {
  it('AC-004.1 opens the popup from the Department name on 2.2 and keeps it in the address', async () => {
    const user = userEvent.setup();
    const { router } = renderApp(paths.workspaceSettings, { role: 'ADMIN' });
    await user.click(await screen.findByRole('link', { name: 'IT' }, { timeout: 5000 }));
    expect(await popup()).toBeInTheDocument();
    expect(await editButton()).toBeInTheDocument();
    expect(router.state.location.pathname).toBe(paths.workspaceSettings);
    expect(router.state.location.search).toBe(`?department=${IT_ID}`);
  });

  it.each([
    [IT_ID, 'IT'],
    [HR_ID, 'HR'],
  ])(
    'AC-004.2 shows %s %s with Edit and Close in the popup on 2.2 when opened by URL',
    async (id, name) => {
      renderApp(paths.departmentDetail(id), { role: 'ADMIN' });
      expect(await editButton()).toBeInTheDocument();
      expect(inPopup().getByText(name)).toBeInTheDocument();
      expect(inPopup().getByText('Close').closest('button')).toBeInTheDocument();
      expect(screen.getByRole('button', { name: 'New Department' })).toBeInTheDocument();
      expect(
        screen.queryByRole('link', { name: 'Back to Workspace Settings' }),
      ).not.toBeInTheDocument();
    },
  );

  it('AC-004.3 shows the loading state while the GET is held', async () => {
    let getCalls = 0;
    server.use(
      http.get(ONE_URL, async () => {
        getCalls++;
        await delay('infinite');
        return HttpResponse.json({});
      }),
    );
    openIt();
    await waitFor(() => expect(getCalls).toBe(1), { timeout: 5000 });
    await popup();
    expect(inPopup().getByText('Loading ...')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Edit' })).not.toBeInTheDocument();
  });

  it('AC-004.4 shows MSG04 for 404 with Try again and no Edit', async () => {
    server.use(http.get(ONE_URL, () => problem(404, 'MSG04')));
    openIt();
    expect(await screen.findByText(msg('MSG04'), {}, { timeout: 5000 })).toBeInTheDocument();
    expect(inPopup().getByRole('button', { name: 'Try again' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Edit' })).not.toBeInTheDocument();
  });

  it('AC-004.4 shows MSG06 for 500 and retries', async () => {
    server.use(http.get(ONE_URL, () => problem(500, 'MSG06'), { once: true }));
    const user = userEvent.setup();
    openIt();
    expect(await screen.findByText(msg('MSG06'), {}, { timeout: 5000 })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Edit' })).not.toBeInTheDocument();
    await user.click(inPopup().getByRole('button', { name: 'Try again' }));
    expect(await editButton()).toBeInTheDocument();
  });

  it('AC-004.5 Edit shows the field with the current name, Save and Cancel, and hides Edit', async () => {
    const user = userEvent.setup();
    openIt();
    const input = await startEdit(user);
    expect(input).toHaveValue('IT');
    expect(input).toBeRequired();
    expect(saveButton()).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Cancel' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Edit' })).not.toBeInTheDocument();
  });

  it('AC-004.5 Edit focuses the name field without moving focus on first load', async () => {
    const user = userEvent.setup();
    openIt();
    expect(await editButton()).not.toHaveFocus();
    expect(await startEdit(user)).toHaveFocus();
  });

  it.each([[''], ['   ']])(
    'AC-004.6 shows MSG01 for %j, sends no PUT and keeps the form',
    async (text) => {
      const requests = recordPuts();
      const user = userEvent.setup();
      openIt();
      await startEdit(user);
      const input = await typeName(user, text);
      await user.click(saveButton());
      const message = msg('MSG01', { field_name: 'Department name' });
      expect(await screen.findByText(message)).toBeInTheDocument();
      expect(input).toHaveAccessibleDescription(message);
      expect(input).toBeInTheDocument();
      expect(requests).toHaveLength(0);
      expect(saveButton()).toBeInTheDocument();
    },
  );

  it('AC-004.7 shows MSG02 for 51 characters, keeps the text and sends no PUT', async () => {
    const requests = recordPuts();
    const user = userEvent.setup();
    openIt();
    await startEdit(user);
    const name = 'a'.repeat(51);
    const input = await typeName(user, name);
    await user.click(saveButton());
    const message = msg('MSG02', { field_name: 'Department name', max_length: 50 });
    expect(await screen.findByText(message)).toBeInTheDocument();
    expect(input).toHaveAccessibleDescription(message);
    expect(input).toHaveValue(name);
    expect(saveButton()).toBeInTheDocument();
    expect(requests).toHaveLength(0);
  });

  it('AC-004.8 sends the trimmed name in one PUT however many times Save is clicked', async () => {
    const bodies: unknown[] = [];
    let finish: (() => void) | undefined;
    const pending = new Promise<void>((resolve) => {
      finish = resolve;
    });
    server.use(
      http.put(ONE_URL, async ({ request }) => {
        bodies.push(await request.json());
        await pending;
        return HttpResponse.json<DepartmentDetail>(itDetail('IT Support'));
      }),
    );
    const user = userEvent.setup();
    const { queryClient } = openIt();
    try {
      await startEdit(user);
      const input = await typeName(user, '  IT Support  ');
      const save = saveButton();
      await user.dblClick(save);
      await waitFor(() => expect(bodies).toEqual([{ name: 'IT Support', defaultProjectId: null }]));
      expect(save).toBeDisabled();
      await user.click(save);
      expect(input).toBeInTheDocument();
      expect(bodies).toHaveLength(1);
    } finally {
      finish?.();
      await waitFor(() => expect(queryClient.isMutating()).toBe(0));
    }
    expect(await editButton()).toBeInTheDocument();
    expect(bodies).toHaveLength(1);
  });

  it('AC-004.9 waits for the refreshed GET, closes with MSG05 and the stored name, and invalidates every query', async () => {
    let stored = 'IT';
    let gets = 0;
    let getsAtPut = 0;
    let finish: (() => void) | undefined;
    const pending = new Promise<void>((resolve) => {
      finish = resolve;
    });
    server.use(
      http.get(ONE_URL, async () => {
        gets++;
        if (getsAtPut > 0) await pending;
        return HttpResponse.json<DepartmentDetail>(itDetail(stored));
      }),
      http.put(ONE_URL, () => {
        getsAtPut = gets;
        stored = 'IT Support';
        return HttpResponse.json<DepartmentDetail>(itDetail(stored));
      }),
    );
    const user = userEvent.setup();
    const { queryClient } = openIt();
    const departmentsKey = getGetUserDepartmentsQueryKey();
    const usersKey = getGetUsersQueryKey({ q: 'cached' });
    queryClient.setQueryData(departmentsKey, [{ departmentId: IT_ID, name: 'IT' }]);
    queryClient.setQueryData(usersKey, { content: [] });
    try {
      await startEdit(user);
      await typeName(user, 'it support');
      const savedAt = Date.now();
      await user.click(saveButton());
      expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
      await waitFor(() => expect(gets).toBeGreaterThan(getsAtPut));
      expect(getsAtPut).toBeGreaterThan(0);
      // The form is still open while the refreshed GET is held (the popup survives the page's refresh, KAN-493).
      expect(await nameField()).toHaveValue('it support');
      expect(screen.getByRole('button', { name: /Save/ })).toBeDisabled();
      // 2.2 shows the Departments table under the popup, so that list is refetched at once rather than left
      // invalidated; a query no screen shows stays invalidated until it is next used.
      await waitFor(() =>
        expect(queryClient.getQueryState(departmentsKey)?.dataUpdatedAt).toBeGreaterThanOrEqual(
          savedAt,
        ),
      );
      expect(queryClient.getQueryState(usersKey)?.isInvalidated).toBe(true);
    } finally {
      finish?.();
      await waitFor(() => expect(queryClient.isMutating()).toBe(0));
    }
    await waitFor(() => expect(inPopup().getByText('IT Support')).toBeInTheDocument());
    expect(screen.queryByRole('textbox', { name: 'Department name' })).not.toBeInTheDocument();
    expect(await editButton()).toBeInTheDocument();
    await waitFor(() => expect(screen.getByRole('button', { name: 'Edit' })).toHaveFocus());
    await waitFor(() => expect(gets).toBeGreaterThan(getsAtPut));
  });

  it('AC-004.9 keeps the saved name when the refetch after a save fails', async () => {
    let gets = 0;
    server.use(
      http.get(ONE_URL, () => {
        gets++;
        if (gets > 1) return problem(500, 'MSG06');
        return HttpResponse.json<DepartmentDetail>(itDetail());
      }),
      http.put(ONE_URL, () => HttpResponse.json<DepartmentDetail>(itDetail('IT Support'))),
    );
    const user = userEvent.setup();
    const { queryClient } = openIt();
    await startEdit(user);
    await typeName(user, 'it support');
    await user.click(saveButton());
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    await waitFor(() => expect(queryClient.isMutating()).toBe(0));
    expect(gets).toBeGreaterThan(1);
    expect(inPopup().queryByText('IT Support')).toBeInTheDocument();
    await waitFor(() => expect(screen.getByRole('button', { name: 'Edit' })).toHaveFocus());
    expect(screen.queryByRole('textbox', { name: 'Department name' })).not.toBeInTheDocument();
    // In the popup only: 2.2 behind it has its own company information, whose state is not checked here.
    expect(inPopup().queryByRole('button', { name: 'Try again' })).not.toBeInTheDocument();
    expect(inPopup().queryByText(msg('MSG06'))).not.toBeInTheDocument();
  });

  it('AC-004.10 shows MSG43 below the field on 409 and keeps the form and text', async () => {
    server.use(
      http.put(ONE_URL, () =>
        problem(409, 'MSG43', { fieldErrors: [{ field: 'name', code: 'MSG43' }] }),
      ),
    );
    const user = userEvent.setup();
    openIt();
    await startEdit(user);
    const input = await typeName(user, 'HR');
    await user.click(saveButton());
    expect(await screen.findByText(msg('MSG43'))).toBeInTheDocument();
    expect(input).toHaveAccessibleDescription(msg('MSG43'));
    expect(input).toHaveValue('HR');
    // The button reads "loading Save" until the failed request settles.
    expect(await screen.findByRole('button', { name: 'Save' })).toBeInTheDocument();
  });

  it.each([
    [404, 'MSG04'],
    [403, 'MSG08'],
    [500, 'MSG06'],
  ] as const)('AC-004.11 shows %s %s on Save and keeps the form and text', async (status, code) => {
    server.use(http.put(ONE_URL, () => problem(status, code)));
    const user = userEvent.setup();
    openIt();
    await startEdit(user);
    const input = await typeName(user, 'IT Support');
    await user.click(saveButton());
    expect(await screen.findByText(msg(code))).toBeInTheDocument();
    expect(input).toHaveValue('IT Support');
    expect(await screen.findByRole('button', { name: 'Save' })).toBeInTheDocument();
  });

  it('AC-004.12 Cancel sends nothing, shows the current name, and the next Edit shows it again', async () => {
    const requests = recordPuts();
    const user = userEvent.setup();
    openIt();
    await startEdit(user);
    await typeName(user, 'Typed');
    await user.click(screen.getByRole('button', { name: 'Cancel' }));
    expect(await editButton()).toBeInTheDocument();
    expect(screen.queryByRole('textbox', { name: 'Department name' })).not.toBeInTheDocument();
    expect(inPopup().getByText('IT')).toBeInTheDocument();
    expect(await startEdit(user)).toHaveValue('IT');
    expect(requests).toHaveLength(0);
  });

  it('AC-004.12 Cancel returns focus to Edit', async () => {
    const user = userEvent.setup();
    openIt();
    await startEdit(user);
    await user.click(screen.getByRole('button', { name: 'Cancel' }));
    await waitFor(() => expect(screen.getByRole('button', { name: 'Edit' })).toHaveFocus());
  });

  it('AC-004.12 reopens with the saved current name after Cancel, with no stale errors', async () => {
    const requests = recordPuts();
    const user = userEvent.setup();
    openIt();
    await startEdit(user);
    await typeName(user, 'IT Support');
    await user.click(saveButton());
    expect(await editButton()).toBeInTheDocument();
    await startEdit(user);
    const input = await typeName(user, 'HR');
    await user.click(saveButton());
    expect(await screen.findByText(msg('MSG43'))).toBeInTheDocument();
    expect(input).toHaveValue('HR');
    await user.click(screen.getByRole('button', { name: 'Cancel' }));
    await waitFor(() => expect(inPopup().getByText('IT Support')).toBeInTheDocument());
    expect(await startEdit(user)).toHaveValue('IT Support');
    expect(screen.queryByText(msg('MSG43'))).not.toBeInTheDocument();
    expect(requests).toHaveLength(2);
  });

  it('AC-004.12 closing the popup in edit mode discards the typing; the next opening shows no form', async () => {
    const requests = recordPuts();
    const user = userEvent.setup();
    const { router } = openIt();
    await startEdit(user);
    await typeName(user, 'Typed');
    await user.keyboard('{Escape}');
    await waitFor(() => expect(router.state.location.search).toBe(''));
    await user.click(await screen.findByRole('link', { name: 'IT' }));
    expect(await editButton()).toBeInTheDocument();
    expect(screen.queryByRole('textbox', { name: 'Department name' })).not.toBeInTheDocument();
    expect(await startEdit(user)).toHaveValue('IT');
    expect(requests).toHaveLength(0);
  });

  it('AC-004.13 ignores Cancel and closing the popup while a save is running', async () => {
    let finish: (() => void) | undefined;
    const pending = new Promise<void>((resolve) => {
      finish = resolve;
    });
    const requests = recordPuts();
    server.use(
      http.put(ONE_URL, async () => {
        await pending;
        return HttpResponse.json<DepartmentDetail>(itDetail('IT Support'));
      }),
    );
    const user = userEvent.setup();
    const { queryClient, router } = openIt();
    try {
      await startEdit(user);
      const input = await typeName(user, 'IT Support');
      await user.click(saveButton());
      await waitFor(() => expect(requests).toHaveLength(1));
      await user.click(screen.getByRole('button', { name: 'Cancel' }));
      await user.keyboard('{Escape}');
      expect(input).toBeInTheDocument();
      expect(input).toHaveValue('IT Support');
      expect(screen.queryByRole('button', { name: 'Edit' })).not.toBeInTheDocument();
      expect(router.state.location.search).toBe(`?department=${IT_ID}`);
    } finally {
      finish?.();
      await waitFor(() => expect(queryClient.isMutating()).toBe(0));
    }
    expect(await editButton()).toBeInTheDocument();
  });

  it('AC-004.14 shows MSG08, no popup and no Edit to a user without the Admin role', async () => {
    openIt('EMPLOYEE');
    expect(await screen.findByText(msg('MSG08'), {}, { timeout: 5000 })).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Edit' })).not.toBeInTheDocument();
  });

  it('AC-004.15 Close removes the department parameter and keeps 2.2', async () => {
    const user = userEvent.setup();
    const { router } = openIt();
    await editButton();
    await user.click(inPopup().getByText('Close'));
    await waitFor(() => expect(router.state.location.search).toBe(''));
    expect(router.state.location.pathname).toBe(paths.workspaceSettings);
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(screen.getByRole('button', { name: 'New Department' })).toBeInTheDocument();
  });

  it('AC-004.15 browser Back after opening the popup closes it', async () => {
    const user = userEvent.setup();
    const { router } = renderApp(paths.workspaceSettings, { role: 'ADMIN' });
    await user.click(await screen.findByRole('link', { name: 'IT' }, { timeout: 5000 }));
    await editButton();
    await router.navigate(-1);
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(router.state.location.search).toBe('');
  });

  it('AC-004.15 saving keeps the address', async () => {
    const user = userEvent.setup();
    const { router } = openIt();
    await startEdit(user);
    await typeName(user, 'IT Support');
    await user.click(saveButton());
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    expect(router.state.location.search).toBe(`?department=${IT_ID}`);
  });

  it('AC-004.16 shows the not-found page for the old Department Detail path', async () => {
    renderApp(`/workspace-settings/departments/${IT_ID}`, { role: 'ADMIN' });
    expect(await screen.findByText('404', {}, { timeout: 5000 })).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('AC-013.1 shows the key of the default Project below the name', async () => {
    server.use(http.get(ONE_URL, () => HttpResponse.json<DepartmentDetail>(itDetail('IT', SUP))));
    openIt();
    expect(await editButton()).toBeInTheDocument();
    expect(inPopup().getByText('Default Project')).toBeInTheDocument();
    expect(inPopup().getByText('SUP')).toBeInTheDocument();
  });

  it('AC-013.1 shows None on HR, which has no default Project', async () => {
    renderApp(paths.departmentDetail(HR_ID), { role: 'ADMIN' });
    expect(await editButton()).toBeInTheDocument();
    expect(inPopup().getByText('Default Project')).toBeInTheDocument();
    expect(inPopup().getByText('None')).toBeInTheDocument();
  });

  it('AC-013.2 Edit shows the select below the name, holding the current default, with None, OPS and SUP', async () => {
    server.use(http.get(ONE_URL, () => HttpResponse.json<DepartmentDetail>(itDetail('IT', SUP))));
    const user = userEvent.setup();
    openIt();
    const name = await startEdit(user);
    const select = projectSelect();
    expect(name.compareDocumentPosition(select) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(select).not.toBeRequired();
    expect(screen.getByTitle('SUP')).toBeInTheDocument();
    await user.click(select);
    await screen.findByRole('option', { name: 'OPS' });
    expect(projectOptions()).toEqual(['None', 'OPS', 'SUP']);
  });

  it('AC-013.3 offers only None when the Department has no Active Project', async () => {
    const user = userEvent.setup();
    renderApp(paths.departmentDetail(HR_ID), { role: 'ADMIN' });
    await startEdit(user);
    expect(screen.getByTitle('None')).toBeInTheDocument();
    await user.click(projectSelect());
    await screen.findByRole('option', { name: 'None' });
    expect(projectOptions()).toEqual(['None']);
  });

  it('AC-013.4 shows the help text of the select', async () => {
    const user = userEvent.setup();
    openIt();
    await startEdit(user);
    expect(screen.getByText(HELP)).toBeInTheDocument();
  });

  it.each([
    [null, 'OPS', OPS.projectId],
    [SUP, 'None', null],
  ] as const)(
    'AC-013.5 sends the trimmed name and the chosen Project (from %j, choose %s) in one PUT',
    async (current, choice, sent) => {
      const bodies: unknown[] = [];
      server.use(
        http.get(ONE_URL, () => HttpResponse.json<DepartmentDetail>(itDetail('IT', current))),
        http.put(ONE_URL, async ({ request }) => {
          bodies.push(await request.json());
          return HttpResponse.json<DepartmentDetail>(itDetail('IT Support'));
        }),
      );
      const user = userEvent.setup();
      openIt();
      await startEdit(user);
      await typeName(user, '  IT Support  ');
      await chooseProject(user, choice);
      await user.click(saveButton());
      expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
      expect(bodies).toEqual([{ name: 'IT Support', defaultProjectId: sent }]);
    },
  );

  it('AC-013.6 closes with MSG05 and shows the stored default Project', async () => {
    const user = userEvent.setup();
    openIt();
    await startEdit(user);
    await chooseProject(user, 'SUP');
    await user.click(saveButton());
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    expect(await editButton()).toBeInTheDocument();
    await waitFor(() => expect(inPopup().getByText('SUP')).toBeInTheDocument());
    expect(screen.queryByRole('combobox', { name: 'Default Project' })).not.toBeInTheDocument();
    await startEdit(user);
    expect(screen.getByTitle('SUP')).toBeInTheDocument();
  });

  it.each([
    ['MSG156', { tracker_name: 'Jira' }],
    ['MSG157', { project_name: 'SUP' }],
    ['MSG04', undefined],
  ] as const)(
    'AC-013.7 shows %s below the select and keeps the form, the name and the choice',
    async (code, params) => {
      server.use(
        http.put(ONE_URL, () =>
          problem(400, code, {
            params,
            fieldErrors: [{ field: 'defaultProjectId', code, params }],
          }),
        ),
      );
      const user = userEvent.setup();
      openIt();
      await startEdit(user);
      const input = await typeName(user, 'IT Support');
      await chooseProject(user, 'SUP');
      await user.click(saveButton());
      const message = msg(code, params);
      expect(await screen.findByText(message)).toBeInTheDocument();
      expect(projectSelect()).toHaveAccessibleDescription(`${message} ${HELP}`);
      expect(input).toHaveValue('IT Support');
      expect(screen.getByRole('option', { name: 'SUP', selected: true })).toBeInTheDocument();
      expect(await screen.findByRole('button', { name: 'Save' })).toBeInTheDocument();
    },
  );

  it('AC-013.8 Cancel after changing the select shows the stored default, and the next Edit holds it', async () => {
    const requests = recordPuts();
    const user = userEvent.setup();
    openIt();
    await startEdit(user);
    await chooseProject(user, 'OPS');
    await user.click(screen.getByRole('button', { name: 'Cancel' }));
    expect(await editButton()).toBeInTheDocument();
    expect(inPopup().getByText('None')).toBeInTheDocument();
    expect(inPopup().queryByText('OPS')).not.toBeInTheDocument();
    await startEdit(user);
    expect(screen.getByTitle('None')).toBeInTheDocument();
    expect(requests).toHaveLength(0);
  });

  it('AC-013.9 disables the select while the save is running', async () => {
    let finish: (() => void) | undefined;
    const pending = new Promise<void>((resolve) => {
      finish = resolve;
    });
    const requests = recordPuts();
    server.use(
      http.put(ONE_URL, async () => {
        await pending;
        return HttpResponse.json<DepartmentDetail>(itDetail('IT', OPS));
      }),
    );
    const user = userEvent.setup();
    const { queryClient } = openIt();
    try {
      await startEdit(user);
      expect(projectSelect()).toBeEnabled();
      await chooseProject(user, 'OPS');
      await user.click(saveButton());
      await waitFor(() => expect(requests).toHaveLength(1));
      expect(projectSelect()).toBeDisabled();
    } finally {
      finish?.();
      await waitFor(() => expect(queryClient.isMutating()).toBe(0));
    }
    expect(await editButton()).toBeInTheDocument();
  });
});

describe('Department mock handlers', () => {
  it('returns MSG04 for an unknown Department on GET and PUT', async () => {
    const id = '00000000-0000-4000-8000-0000000000ff';
    await expect(getDepartment(id)).rejects.toMatchObject({ status: 404, code: 'MSG04' });
    await expect(updateDepartment(id, { name: 'Support' })).rejects.toMatchObject({
      status: 404,
      code: 'MSG04',
    });
  });

  it.each([
    ['', 'MSG01'],
    ['   ', 'MSG01'],
    ['a'.repeat(51), 'MSG02'],
  ])('validates %j with %s on POST and PUT', async (name, code) => {
    for (const save of [
      () => createDepartment({ name }),
      () => updateDepartment(IT_ID, { name }),
    ]) {
      await expect(save()).rejects.toMatchObject({
        status: 400,
        code,
        fieldErrors: [{ field: 'name', code }],
      });
    }
    expect(await getDepartment(IT_ID)).toEqual({
      departmentId: IT_ID,
      name: 'IT',
      defaultProject: null,
      projects: [OPS, SUP],
    });
  });

  it('reserves seeded and newly created names ignoring case, and allows a case-only rename of itself', async () => {
    const conflict = {
      status: 409,
      code: 'MSG43',
      fieldErrors: [{ field: 'name', code: 'MSG43' }],
    };
    await expect(createDepartment({ name: ' it ' })).rejects.toMatchObject(conflict);
    await expect(updateDepartment(IT_ID, { name: ' hr ' })).rejects.toMatchObject(conflict);
    const created = await createDepartment({ name: '  Support  ' });
    expect(created.name).toBe('Support');
    await expect(updateDepartment(IT_ID, { name: 'support' })).rejects.toMatchObject(conflict);
    expect(await updateDepartment(IT_ID, { name: ' it ' })).toEqual({
      departmentId: IT_ID,
      name: 'it',
      defaultProject: null,
      projects: [OPS, SUP],
    });
    expect(await getDepartment(IT_ID)).toEqual({
      departmentId: IT_ID,
      name: 'it',
      defaultProject: null,
      projects: [OPS, SUP],
    });
  });

  it('stores, clears and rejects a default Project outside the Department with MSG04', async () => {
    expect(await updateDepartment(IT_ID, { name: 'IT', defaultProjectId: SUP.projectId })).toEqual(
      itDetail('IT', SUP),
    );
    await expect(
      updateDepartment(HR_ID, { name: 'HR', defaultProjectId: SUP.projectId }),
    ).rejects.toMatchObject({
      status: 400,
      code: 'MSG04',
      fieldErrors: [{ field: 'defaultProjectId', code: 'MSG04' }],
    });
    expect(await updateDepartment(IT_ID, { name: 'IT', defaultProjectId: null })).toEqual(
      itDetail(),
    );
    await updateDepartment(IT_ID, { name: 'IT', defaultProjectId: OPS.projectId });
    resetMockData();
    expect(await getDepartment(IT_ID)).toEqual(itDetail());
  });

  it('restores both seeds and removes created Departments on reset', async () => {
    const created = await createDepartment({ name: 'Support' });
    await updateDepartment(IT_ID, { name: 'Engineering' });
    await updateDepartment(HR_ID, { name: 'People' });
    resetMockData();
    expect(await getDepartment(IT_ID)).toEqual({
      departmentId: IT_ID,
      name: 'IT',
      defaultProject: null,
      projects: [OPS, SUP],
    });
    expect(await getDepartment(HR_ID)).toEqual({
      departmentId: HR_ID,
      name: 'HR',
      defaultProject: null,
      projects: [],
    });
    await expect(getDepartment(created.departmentId)).rejects.toMatchObject({
      status: 404,
      code: 'MSG04',
    });
  });
});

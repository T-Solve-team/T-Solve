import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { paths } from '@/shared/routing';
import { renderApp } from '@/test/render';
import { initialProjectSettings, ITNET_ID, ITSUP_ID } from '../mocks/data';

const TASK = '10001';
const BUG = '10002';
const EPIC = '10000';
const GONE = '777';

async function openSettings(projectId = ITSUP_ID) {
  renderApp(`${paths.projectDetail(projectId)}?tab=settings`, { role: 'PROJECT_MANAGER' });
  await screen.findByRole('switch', { name: 'Issue Assist' }, { timeout: 5000 });
}

async function typesGroup() {
  return within(await screen.findByRole('group', { name: 'Issue types' }));
}

async function checkedTypes() {
  const group = await typesGroup();
  return group
    .getAllByRole('checkbox', { checked: true })
    .map((box) => box.closest('label')?.textContent);
}

function storeIssueTypes(issueTypeIds: string[] | null) {
  server.use(
    http.get('*/api/v1/projects/:projectId/settings', () =>
      HttpResponse.json({ ...initialProjectSettings()[ITSUP_ID], issueTypeIds }),
    ),
  );
}

/** The `issueTypeIds` of every PUT .../settings of this test. */
function recordSaves() {
  const saves: unknown[] = [];
  server.events.on('request:start', async ({ request }) => {
    if (request.method === 'PUT' && new URL(request.url).pathname.endsWith('/settings')) {
      const body = (await request.clone().json()) as { issueTypeIds?: unknown };
      saves.push(body.issueTypeIds);
    }
  });
  return saves;
}

/** After a save the button keeps its loading icon for a while, which adds "loading" to its name. */
const save = (user: ReturnType<typeof userEvent.setup>) =>
  user.click(screen.getByRole('button', { name: /Save$/ }));

describe('IssueTypesField', () => {
  beforeAll(async () => {
    await import('../pages/ProjectDetailPage');
  });

  afterEach(() => {
    server.events.removeAllListeners();
  });

  it('AC-024.6 AC-024.7 checks the standard types while the default applies and saves null unchanged', async () => {
    const user = userEvent.setup();
    const saves = recordSaves();
    await openSettings();

    expect(await checkedTypes()).toEqual(['Task', 'Bug']);
    expect((await typesGroup()).getAllByRole('checkbox')).toHaveLength(4);
    expect(screen.getByText('T-Solve answers only new Issues of these types.')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Use default' })).not.toBeInTheDocument();

    await save(user);
    await waitFor(() => expect(saves).toEqual([null]));
  });

  it('AC-024.7 AC-024.8 sends the checked ids, and null after Use default', async () => {
    const user = userEvent.setup();
    const saves = recordSaves();
    await openSettings();

    await user.click((await typesGroup()).getByRole('checkbox', { name: 'Epic' }));
    await user.click((await typesGroup()).getByRole('checkbox', { name: 'Task' }));
    await save(user);
    await waitFor(() => expect(saves).toHaveLength(1));
    expect([...(saves[0] as string[])].sort()).toEqual([EPIC, BUG]);
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Use default' }));
    expect(await checkedTypes()).toEqual(['Task', 'Bug']);
    expect(screen.queryByRole('button', { name: 'Use default' })).not.toBeInTheDocument();
    await save(user);
    await waitFor(() => expect(saves[1]).toBeNull());
  });

  it('AC-024.6 AC-024.7 shows the stored list and keeps a type Jira no longer has until a change', async () => {
    const user = userEvent.setup();
    const saves = recordSaves();
    storeIssueTypes([TASK, GONE]);
    server.use(http.put('*/api/v1/projects/:projectId/settings', () => problem(409, 'MSG06')));
    await openSettings();

    expect(await checkedTypes()).toEqual(['Task']);
    await save(user);
    await waitFor(() => expect(saves).toEqual([[TASK, GONE]]));

    await user.click((await typesGroup()).getByRole('checkbox', { name: 'Epic' }));
    await save(user);
    await waitFor(() => expect(saves).toHaveLength(2));
    expect(saves[1]).toEqual(expect.arrayContaining([TASK, EPIC]));
    expect(saves[1]).not.toContain(GONE);
  });

  it('AC-024.9 asks for at least one type and sends nothing', async () => {
    const user = userEvent.setup();
    const saves = recordSaves();
    storeIssueTypes([TASK]);
    await openSettings();

    await user.click((await typesGroup()).getByRole('checkbox', { name: 'Task' }));
    await save(user);

    expect(
      await screen.findByText(msg('MSG01', { field_name: 'Issue types' })),
    ).toBeInTheDocument();
    expect(saves).toEqual([]);
  });

  it('AC-024.4 shows a refused type below the checkboxes', async () => {
    const user = userEvent.setup();
    server.use(
      http.put('*/api/v1/projects/:projectId/settings', () =>
        problem(400, 'MSG_NEW_PI_15', {
          fieldErrors: [{ field: 'issueTypeIds', code: 'MSG_NEW_PI_15', params: {} }],
        }),
      ),
    );
    await openSettings();
    await user.click((await typesGroup()).getByRole('checkbox', { name: 'Epic' }));
    await save(user);

    expect(await screen.findByText(msg('MSG_NEW_PI_15'))).toBeInTheDocument();
  });

  it('AC-024.10 shows MSG06 with Try again, saves the stored list, then loads the types', async () => {
    const user = userEvent.setup();
    const saves = recordSaves();
    storeIssueTypes([EPIC]);
    server.use(
      http.get('*/api/v1/projects/:projectId/issue-types', () => problem(503, 'MSG06'), {
        once: true,
      }),
    );
    await openSettings();

    const retry = await screen.findByRole('button', { name: 'Try again' });
    expect(screen.getByText(msg('MSG06'))).toBeInTheDocument();
    await save(user);
    await waitFor(() => expect(saves).toEqual([[EPIC]]));

    await user.click(retry);
    expect(await checkedTypes()).toEqual(['Epic']);
  });

  it('AC-024.10 makes the types read-only while Issue Assist is off', async () => {
    const user = userEvent.setup();
    await openSettings();
    const task = (await typesGroup()).getByRole('checkbox', { name: 'Task' });
    expect(task).toBeEnabled();

    await user.click(screen.getByRole('switch', { name: 'Issue Assist' }));
    expect(task).toBeDisabled();
  });

  it('AC-024.10 makes the types read-only for a Removed Project', async () => {
    await openSettings(ITNET_ID);
    expect((await typesGroup()).getByRole('checkbox', { name: 'Task' })).toBeDisabled();
  });
});

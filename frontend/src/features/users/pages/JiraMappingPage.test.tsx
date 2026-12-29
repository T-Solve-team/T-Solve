import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import type { DepartmentRef, JiraMapping, JiraMappingOptions, JiraSyncRun } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';

const mappingUrl = '*/api/v1/identity/jira-mapping';
const syncUrl = '*/api/v1/identity/jira-sync';
const emptyRun: JiraSyncRun = {
  status: null,
  startedAt: null,
  finishedAt: null,
  created: 0,
  updated: 0,
  deactivated: 0,
  reactivated: 0,
  skipped: [],
  warnings: [],
};
const itDepartment: DepartmentRef = {
  departmentId: '00000000-0000-4000-8000-0000000000d1',
  name: 'IT',
};
const hrDepartment: DepartmentRef = {
  departmentId: '00000000-0000-4000-8000-0000000000d2',
  name: 'HR',
};
const stored: JiraMapping = {
  projectRoles: [
    { jiraRoleId: '10001', jiraRoleName: 'Team Leads', projectRole: 'PROJECT_MANAGER' },
  ],
  groups: [{ jiraGroupId: 'g1', jiraGroupName: 'it-support', department: itDepartment }],
  categories: [{ jiraCategoryId: '20001', jiraCategoryName: 'Internal', department: hrDepartment }],
};
const options: JiraMappingOptions = {
  projectRoles: [
    { id: '10002', name: 'Developers' },
    { id: '10001', name: 'Team Leads' },
  ],
  groups: [{ id: 'g1', name: 'it-support' }],
  categories: [{ id: '20001', name: 'Internal' }],
  departments: [hrDepartment, itDepartment],
};

async function openChoices(user: ReturnType<typeof userEvent.setup>, field: string) {
  const input = screen.getByRole('combobox', { name: field });
  await user.click(input);
  const listbox = document.getElementById(input.getAttribute('aria-controls') ?? '');
  if (!listbox) throw new Error(`No choices for ${field}`);
  return within(listbox);
}

async function choose(user: ReturnType<typeof userEvent.setup>, field: string, option: string) {
  const choices = await openChoices(user, field);
  await user.click(choices.getByRole('option', { name: option }));
}

describe('Jira mapping', () => {
  beforeEach(() => {
    server.use(
      http.get(mappingUrl, () => HttpResponse.json(stored)),
      http.get(`${mappingUrl}/options`, () => HttpResponse.json(options)),
    );
  });

  it('rendersThreeSectionsAndSavesWithMSG05_AC_012_9', async () => {
    const expected: JiraMapping = {
      projectRoles: [{ jiraRoleId: '10002', jiraRoleName: 'Developers', projectRole: 'RESOLVER' }],
      groups: [{ jiraGroupId: 'g1', jiraGroupName: 'it-support', department: hrDepartment }],
      categories: [
        { jiraCategoryId: '20001', jiraCategoryName: 'Internal', department: itDepartment },
      ],
    };
    let submitted: unknown;
    let saved = stored;
    server.use(
      http.get(mappingUrl, () => HttpResponse.json(saved)),
      http.put(mappingUrl, async ({ request }) => {
        submitted = await request.json();
        saved = expected;
        return HttpResponse.json(saved);
      }),
    );
    const user = userEvent.setup();
    const { router } = renderApp('/users', { role: 'ADMIN' });
    await user.click(await screen.findByRole('tab', { name: 'Jira mapping' }, { timeout: 5000 }));
    expect(await screen.findByRole('heading', { name: 'Jira project roles' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/users/jira-mapping');
    expect(screen.getByRole('heading', { name: 'Jira groups' })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Jira project categories' })).toBeInTheDocument();
    expect(screen.getByText('Project Manager', { exact: true })).toBeInTheDocument();
    await choose(user, 'Team Leads', 'Not mapped');
    await choose(user, 'Developers', 'Resolver');
    await choose(user, 'it-support', 'HR');
    await choose(user, 'Internal', 'IT');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    expect(submitted).toEqual(expected);
  });

  it('AC-012.12 asks before the first role mapping replaces the members chosen in T-Solve', async () => {
    const submitted: unknown[] = [];
    server.use(
      http.get(mappingUrl, () => HttpResponse.json({ ...stored, projectRoles: [] })),
      http.put(mappingUrl, async ({ request }) => {
        submitted.push(await request.json());
        return HttpResponse.json(stored);
      }),
    );
    const user = userEvent.setup();
    renderApp('/users/jira-mapping', { role: 'ADMIN' });
    await screen.findByRole('heading', { name: 'Jira project roles' }, { timeout: 5000 });
    await choose(user, 'Developers', 'Resolver');

    await user.click(screen.getByRole('button', { name: 'Save' }));
    const question = await screen.findByRole('dialog');
    expect(within(question).getByText(msg('MSG_NEW_IDENTITY_3'))).toBeInTheDocument();
    await user.click(within(question).getByRole('button', { name: 'Cancel' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(submitted).toEqual([]);

    await user.click(screen.getByRole('button', { name: 'Save' }));
    await user.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Save mapping' }),
    );
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    expect(submitted).toEqual([
      {
        ...stored,
        projectRoles: [
          { jiraRoleId: '10002', jiraRoleName: 'Developers', projectRole: 'RESOLVER' },
        ],
      },
    ]);
  });

  it('AC-012.11 orders role labels by project key and saves plain names (BUG-665)', async () => {
    const savedRole = {
      jiraRoleId: '10001',
      jiraRoleName: 'Administrator',
      projectRole: 'PROJECT_MANAGER',
    };
    const projectRoles = [
      { id: '10003', name: 'Administrator' },
      { id: '10002', name: 'Administrator', projectKey: 'HR' },
      { id: '10001', name: 'Administrator', projectKey: 'IT' },
    ];
    let submitted: unknown;
    server.use(
      http.get(mappingUrl, () => HttpResponse.json({ ...stored, projectRoles: [savedRole] })),
      http.get(`${mappingUrl}/options`, () => HttpResponse.json({ ...options, projectRoles })),
      http.put(mappingUrl, async ({ request }) => {
        submitted = await request.json();
        return HttpResponse.json(stored);
      }),
    );
    const user = userEvent.setup();
    renderApp('/users/jira-mapping', { role: 'ADMIN' });
    const roles = await screen.findAllByRole(
      'combobox',
      { name: /^Administrator/ },
      { timeout: 5000 },
    );
    expect(roles).toHaveLength(3);
    expect(roles[0]).toHaveAccessibleName('Administrator');
    expect(roles[1]).toHaveAccessibleName('Administrator (HR)');
    expect(roles[2]).toHaveAccessibleName('Administrator (IT)');
    await choose(user, 'Administrator (HR)', 'Resolver');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await waitFor(() =>
      expect(submitted).toEqual({
        ...stored,
        projectRoles: [
          { jiraRoleId: '10002', jiraRoleName: 'Administrator', projectRole: 'RESOLVER' },
          savedRole,
        ],
      }),
    );
  });

  it('queuesSyncNowAndRefreshesStatus_AC_013_2', async () => {
    const previous: JiraSyncRun = {
      ...emptyRun,
      status: 'SUCCEEDED',
      startedAt: '2026-12-01T03:00:00Z',
      finishedAt: '2026-12-01T03:05:00Z',
      created: 4,
    };
    const running: JiraSyncRun = {
      ...emptyRun,
      status: 'RUNNING',
      startedAt: '2026-12-02T03:00:00Z',
    };
    let current = previous;
    let posts = 0;
    let startFails = true;
    let queuedStatusReads = 0;
    server.use(
      http.get(syncUrl, () => {
        if (posts > 0 && current === previous) queuedStatusReads += 1;
        return HttpResponse.json(current);
      }),
      http.post(syncUrl, () => {
        if (startFails) return problem(500);
        posts += 1;
        return new HttpResponse(null, { status: 202 });
      }),
    );
    const user = userEvent.setup();
    renderApp('/users/jira-mapping', { role: 'ADMIN' });
    const panel = await screen.findByRole('region', { name: 'Jira sync' }, { timeout: 5000 });
    expect(await within(panel).findByText('Succeeded')).toBeInTheDocument();
    await choose(user, 'Team Leads', 'Resolver');

    // A refused start is shown, then the next one is accepted.
    await user.click(within(panel).getByRole('button', { name: 'Sync now' }));
    expect(await within(panel).findByRole('alert')).toHaveTextContent(msg('MSG06'));
    startFails = false;
    await user.click(within(panel).getByRole('button', { name: 'Sync now' }));
    await waitFor(() => expect(posts).toBe(1));
    await waitFor(() => expect(within(panel).queryByRole('alert')).not.toBeInTheDocument());
    // While the accepted run is queued the previous result stays on screen.
    await waitFor(() => expect(queuedStatusReads).toBeGreaterThan(0));
    expect(within(panel).getByText('Succeeded')).toBeInTheDocument();

    current = running;
    await user.click(within(panel).getByRole('button', { name: 'Refresh' }));
    expect(await within(panel).findByText('Running')).toBeInTheDocument();
    expect(within(panel).getByRole('button', { name: 'Sync now' })).toBeDisabled();
    // Unsaved mapping edits survive the status refresh.
    const choices = await openChoices(user, 'Team Leads');
    expect(choices.getByRole('option', { name: 'Resolver', selected: true })).toBeInTheDocument();
  });

  it('showsLatestRunCountsSkipsWarningsAndErrors_AC_013_19', async () => {
    const failed: JiraSyncRun = {
      status: 'FAILED',
      startedAt: '2026-12-01T03:00:00Z',
      finishedAt: '2026-12-01T03:05:00Z',
      created: 4,
      updated: 3,
      deactivated: 2,
      reactivated: 1,
      skipped: [
        { jiraDisplayName: 'Ada Lovelace', reason: 'IDENTITY_CONFLICT' },
        { jiraDisplayName: 'Bot Account', reason: 'NOT_A_PERSON' },
      ],
      warnings: ['LAST_ADMIN_REMOVED_FROM_JIRA', 'UNKNOWN_WARNING_CODE'],
    };
    let run: JiraSyncRun = emptyRun;
    let failStatus = false;
    server.use(
      http.get(syncUrl, () => (failStatus ? problem(503, 'MSG06') : HttpResponse.json(run))),
      // No Jira project category: that section shows an empty state.
      http.get(mappingUrl, () => HttpResponse.json({ ...stored, categories: [] })),
      http.get(`${mappingUrl}/options`, () => HttpResponse.json({ ...options, categories: [] })),
    );
    const user = userEvent.setup();
    renderApp('/users/jira-mapping', { role: 'ADMIN' });
    const panel = await screen.findByRole('region', { name: 'Jira sync' }, { timeout: 5000 });

    // Before the first run: no status, no times, an empty state.
    expect(await within(panel).findByText(msg('MSG04'))).toBeInTheDocument();
    await waitFor(() => expect(screen.getAllByText(msg('MSG04'))).toHaveLength(2));
    expect(within(panel).queryByText('Running')).not.toBeInTheDocument();
    expect(within(panel).getByRole('button', { name: 'Sync now' })).toBeEnabled();

    run = failed;
    await user.click(within(panel).getByRole('button', { name: 'Refresh' }));
    expect(await within(panel).findByText('Failed')).toBeInTheDocument();
    expect(within(panel).getByText('01/12/2026 10:00')).toBeInTheDocument();
    expect(within(panel).getByText('01/12/2026 10:05')).toBeInTheDocument();
    const counts: Record<string, string> = {
      Created: '4',
      Updated: '3',
      Deactivated: '2',
      Reactivated: '1',
    };
    for (const [label, count] of Object.entries(counts)) {
      expect(within(panel).getByText(label, { exact: true }).nextElementSibling).toHaveTextContent(
        count,
      );
    }
    expect(within(panel).getByText('Ada Lovelace')).toBeInTheDocument();
    expect(
      within(panel).getByText('Identity conflict: the email or Jira account is claimed twice'),
    ).toBeInTheDocument();
    expect(within(panel).getByText('Bot Account')).toBeInTheDocument();
    expect(within(panel).getByText('Not a person (app or bot account)')).toBeInTheDocument();
    expect(
      within(panel).getByText(
        'The last Active Admin was removed from Jira and stays Active until another Admin exists',
      ),
    ).toBeInTheDocument();
    expect(within(panel).getByText('UNKNOWN_WARNING_CODE')).toBeInTheDocument();

    // A failing status query keeps the mapping form and its edits.
    await choose(user, 'Team Leads', 'Resolver');
    failStatus = true;
    await user.click(within(panel).getByRole('button', { name: 'Refresh' }));
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    const choices = await openChoices(user, 'Team Leads');
    expect(choices.getByRole('option', { name: 'Resolver', selected: true })).toBeInTheDocument();
  });

  it('leavesStoredMappingReadOnlyAndRetries_AC_012_10_BUG_803', async () => {
    let optionsFail = true;
    server.use(
      http.get(syncUrl, () => problem(503, 'MSG06'), { once: true }),
      http.get(mappingUrl, () => problem(503, 'MSG06'), { once: true }),
      http.get(`${mappingUrl}/options`, () => (optionsFail ? problem(503, 'MSG06') : undefined)),
    );
    const user = userEvent.setup();
    const { queryClient } = renderApp('/users/jira-mapping', { role: 'ADMIN' });
    // All three lookups fail: one error box and nothing to edit. The options still failing on the retry
    // leave the stored mapping read-only.
    await screen.findByRole('alert', {}, { timeout: 5000 });
    await waitFor(() => expect(queryClient.isFetching()).toBe(0), { timeout: 5000 });
    expect(screen.getAllByRole('alert')).toHaveLength(1);
    expect(screen.queryByRole('button', { name: 'Save' })).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByText('Team Leads', { exact: true })).toBeInTheDocument();
    for (const value of ['Project Manager', 'it-support', 'IT', 'Internal', 'HR']) {
      expect(screen.getByText(value, { exact: true })).toBeInTheDocument();
    }
    expect(screen.queryByRole('combobox')).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Save' })).not.toBeInTheDocument();
    optionsFail = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByRole('combobox', { name: 'Team Leads' })).toBeEnabled();
    expect(screen.getByRole('button', { name: 'Save' })).toBeEnabled();
  });

  it('keepsChoicesOnSaveError_AC_012_10', async () => {
    const params = { field_name: 'Jira mapping' };
    server.use(http.put(mappingUrl, () => problem(400, 'MSG01', { params })));
    const user = userEvent.setup();
    renderApp('/users/jira-mapping', { role: 'ADMIN' });
    await screen.findByRole('combobox', { name: 'Team Leads' }, { timeout: 5000 });
    await choose(user, 'Team Leads', 'Resolver');
    await choose(user, 'it-support', 'Not mapped');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText(msg('MSG01', params))).toBeInTheDocument();
    const roleChoices = await openChoices(user, 'Team Leads');
    expect(
      roleChoices.getByRole('option', { name: 'Resolver', selected: true }),
    ).toBeInTheDocument();
    await user.keyboard('{Escape}');
    const departmentChoices = await openChoices(user, 'it-support');
    expect(
      departmentChoices.getByRole('option', { name: 'Not mapped', selected: true }),
    ).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Save' })).toBeEnabled();
  });
});

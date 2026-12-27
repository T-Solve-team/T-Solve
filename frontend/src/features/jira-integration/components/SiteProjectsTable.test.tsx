import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import { MOCK_USERS } from '@/mocks/session';
import type { CurrentUser, SiteProjectRow } from '@/shared/api';
import { getGetJiraSyncRunMockHandler } from '@/shared/api/generated/identity/identity.msw';
import {
  getActivateProjectMockHandler,
  getDeactivateProjectMockHandler,
  getListSiteProjectsMockHandler,
} from '@/shared/api/generated/projects/projects.msw';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { paths } from '@/shared/routing';
import { renderApp } from '@/test/render';
import { ITNET_ID, ITSUP_ID, LEGACY_ID, WAIT_ID } from '../mocks/data';

const ADMIN_HEADINGS = [
  'Key',
  'Name',
  'Category',
  'Department',
  'Project Managers',
  'State',
  'Action',
];

function cellsOf(row: HTMLElement): string[] {
  return within(row)
    .getAllByRole('cell')
    .map((cell) => cell.textContent ?? '');
}

async function findRow(key: string) {
  return screen.findByRole('row', { name: new RegExp(`\\b${key}\\b`) }, { timeout: 5000 });
}

describe('SiteProjectsTable (Admin Jira Integration)', () => {
  beforeAll(async () => {
    await import('../pages/JiraIntegrationPage');
  });

  afterEach(() => {
    server.events.removeAllListeners();
    vi.useRealTimers();
  });

  it('AC-013.7 AC-013.9 AC-015.6 shows the site columns, states, waiting reason, links and actions for Admin', async () => {
    renderApp(paths.jiraIntegration, { role: 'ADMIN' });

    const itsup = await findRow('ITSUP');
    expect(screen.getAllByRole('columnheader').map((h) => h.textContent)).toEqual(ADMIN_HEADINGS);

    const hr = await findRow('HR');
    expect(cellsOf(hr)).toEqual([
      'HR',
      'People requests',
      'People',
      '',
      '',
      'Not in T-Solve',
      'Activate',
    ]);
    expect(within(hr).queryByRole('link', { name: 'HR' })).not.toBeInTheDocument();

    expect(cellsOf(itsup)).toEqual([
      'ITSUP',
      'IT Support',
      'IT',
      'IT',
      'Đỗ Minh Quân',
      'Active',
      'Deactivate',
    ]);
    expect(within(itsup).getByRole('link', { name: 'ITSUP' })).toHaveAttribute(
      'href',
      paths.projectDetail(ITSUP_ID),
    );

    const itnet = await findRow('ITNET');
    expect(cellsOf(itnet)).toEqual([
      'ITNET',
      'IT Network',
      'IT',
      'IT',
      'Đỗ Minh Quân',
      'Removed',
      'Activate',
    ]);
    expect(within(itnet).getByRole('link', { name: 'ITNET' })).toHaveAttribute(
      'href',
      paths.projectDetail(ITNET_ID),
    );

    const legacy = await findRow('LEGACY');
    expect(cellsOf(legacy)).toEqual([
      'LEGACY',
      '',
      '',
      'IT',
      'Đỗ Minh Quân',
      'Not in Jira',
      'Deactivate',
    ]);
    expect(within(legacy).getByRole('link', { name: 'LEGACY' })).toHaveAttribute(
      'href',
      paths.projectDetail(LEGACY_ID),
    );

    const waitRow = await findRow('WAIT');
    expect(within(waitRow).getByText('Waiting to complete')).toBeInTheDocument();
    expect(within(waitRow).getByText(msg('MSG_NEW_PI_8'))).toBeInTheDocument();
    expect(within(waitRow).getByRole('button', { name: 'Deactivate' })).toBeInTheDocument();
    expect(within(waitRow).getByRole('link', { name: 'WAIT' })).toHaveAttribute(
      'href',
      paths.projectDetail(WAIT_ID),
    );
  });

  it('AC-013.7 shows Deactivate without an ellipsis in the Action cell (BUG-682)', async () => {
    renderApp(paths.jiraIntegration, { role: 'ADMIN' });
    const row = await findRow('ITSUP');
    const button = within(row).getByRole('button', { name: 'Deactivate' });
    expect(button.closest('td')).not.toHaveClass('ant-table-cell-ellipsis');
  });

  it('AC-015.6 shows MSG_NEW_PI_9 and MSG_NEW_PI_10 waiting reasons and handles null name/category safely', async () => {
    const rows: SiteProjectRow[] = [
      {
        jiraProjectKey: 'MULTI',
        name: null,
        categoryName: null,
        state: 'WAITING_TO_COMPLETE',
        notInJira: false,
        projectId: '00000000-0000-4000-8000-000000000801',
        departmentName: null,
        projectManagers: ['Đỗ Minh Quân', 'Võ Thanh Tâm'],
        waitingReason: {
          code: 'PROJECT_MANAGERS_IN_SEVERAL_DEPARTMENTS',
          people: [
            { fullName: 'Đỗ Minh Quân', departmentName: 'IT' },
            { fullName: 'Võ Thanh Tâm', departmentName: 'HR' },
          ],
        },
      },
      {
        jiraProjectKey: 'NODEPT',
        name: null,
        categoryName: null,
        state: 'WAITING_TO_COMPLETE',
        notInJira: false,
        projectId: '00000000-0000-4000-8000-000000000802',
        departmentName: null,
        projectManagers: ['Lê Thu Hương'],
        waitingReason: {
          code: 'PROJECT_MANAGER_WITHOUT_DEPARTMENT',
          people: [{ fullName: 'Lê Thu Hương', departmentName: null }],
        },
      },
    ];
    server.use(getListSiteProjectsMockHandler({ membersSource: 'JIRA', projects: rows }));
    renderApp(paths.jiraIntegration, { role: 'ADMIN' });

    const multi = await findRow('MULTI');
    expect(within(multi).getByText('Waiting to complete')).toBeInTheDocument();
    const multiText = msg('MSG_NEW_PI_9', { people: 'Đỗ Minh Quân (IT), Võ Thanh Tâm (HR)' });
    expect(within(multi).getByText(multiText)).toBeInTheDocument();

    const noDept = await findRow('NODEPT');
    expect(
      within(noDept).getByText(msg('MSG_NEW_PI_10', { user_name: 'Lê Thu Hương' })),
    ).toBeInTheDocument();
  });

  it('AC-017.4 shows the Admin site table when the user is both Admin and Project Manager', async () => {
    const adminPm: CurrentUser = {
      ...MOCK_USERS.pm,
      roles: ['EMPLOYEE', 'ADMIN', 'PROJECT_MANAGER'],
    };
    server.use(http.get('*/api/v1/me', () => HttpResponse.json(adminPm)));
    renderApp(paths.jiraIntegration, { role: 'ADMIN' });

    await findRow('ITSUP');
    expect(screen.getAllByRole('columnheader').map((h) => h.textContent)).toEqual(ADMIN_HEADINGS);
  });

  it('AC-013.8 shows MSG06 with Try again when the site list fails, and MSG04 when empty', async () => {
    const user = userEvent.setup();
    server.use(http.get('*/api/v1/projects/site', () => problem(503, 'MSG06'), { once: true }));
    renderApp(paths.jiraIntegration, { role: 'ADMIN' });

    const alert = await screen.findByRole('alert', {}, { timeout: 5000 });
    expect(alert).toHaveTextContent(msg('MSG06'));

    server.use(getListSiteProjectsMockHandler({ membersSource: 'JIRA', projects: [] }));
    await user.click(within(alert).getByRole('button', { name: 'Try again' }));
    expect(await screen.findByText(msg('MSG04'))).toBeInTheDocument();
    expect(screen.queryByRole('columnheader', { name: 'Key' })).not.toBeInTheDocument();
  });

  it('AC-014.10 shows MSG05 and waits for the first ever sync to finish (BUG-668)', async () => {
    const user = userEvent.setup();
    let siteRequests = 0;
    let syncPolls = 0;
    const activatedRow: SiteProjectRow = {
      jiraProjectKey: 'HR',
      name: 'People requests',
      categoryName: 'People',
      state: 'ACTIVE',
      notInJira: false,
      projectId: '00000000-0000-4000-8000-000000000888',
      departmentName: 'HR',
      projectManagers: ['Võ Thanh Tâm'],
      waitingReason: null,
    };

    server.use(
      getListSiteProjectsMockHandler(() => {
        siteRequests += 1;
        return {
          membersSource: 'JIRA',
          projects: [
            siteRequests === 1
              ? {
                  jiraProjectKey: 'HR',
                  name: 'People requests',
                  categoryName: 'People',
                  state: 'NOT_IN_TSOLVE',
                  notInJira: false,
                  projectId: null,
                  departmentName: null,
                  projectManagers: [],
                  waitingReason: null,
                }
              : activatedRow,
          ],
        };
      }),
      getActivateProjectMockHandler(activatedRow),
      getGetJiraSyncRunMockHandler(() => {
        syncPolls += 1;
        return {
          status: syncPolls === 1 ? null : syncPolls === 2 ? 'RUNNING' : 'SUCCEEDED',
          startedAt: syncPolls === 1 ? null : '2026-12-16T01:00:00Z',
          finishedAt: syncPolls < 3 ? null : '2026-12-16T01:00:05Z',
          created: 0,
          updated: syncPolls < 3 ? 0 : 1,
          deactivated: 0,
          reactivated: 0,
          skipped: [],
          warnings: [],
        };
      }),
    );

    renderApp(paths.jiraIntegration, { role: 'ADMIN' });
    const hr = await findRow('HR');
    await user.click(within(hr).getByRole('button', { name: 'Activate' }));

    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    expect(await within(hr).findByText('Reading people from Jira…')).toBeInTheDocument();

    await waitFor(
      () => {
        expect(siteRequests).toBeGreaterThanOrEqual(2);
        expect(syncPolls).toBeGreaterThanOrEqual(3);
        expect(within(hr).getByText('Active')).toBeInTheDocument();
      },
      { timeout: 5000 },
    );
  });

  it('AC-014.10 ignores the previous run after two activations (BUG-668)', async () => {
    const user = userEvent.setup();
    let run = 0;
    let pollsRemaining = 0;
    const reloads: number[] = [];
    server.events.on('request:start', ({ request }) => {
      if (request.url.endsWith('/projects/activations')) pollsRemaining = 2;
      if (request.url.endsWith('/projects/site')) reloads.push(run);
    });
    server.use(
      getGetJiraSyncRunMockHandler(() => {
        // The first poll after each POST still sees the previous run. The next sees a fast finish.
        if (pollsRemaining > 0) {
          pollsRemaining -= 1;
          if (pollsRemaining === 0) run += 1;
        }
        return {
          status: run === 2 ? 'FAILED' : 'SUCCEEDED',
          startedAt: `2026-12-16T01:0${run}:00Z`,
          finishedAt: `2026-12-16T01:0${run}:05Z`,
          created: 0,
          updated: 0,
          deactivated: 0,
          reactivated: 0,
          skipped: [],
          warnings: [],
        };
      }),
    );

    renderApp(paths.jiraIntegration, { role: 'ADMIN' });
    for (const key of ['HR', 'ITNET']) {
      const project = await findRow(key);
      await user.click(within(project).getByRole('button', { name: 'Activate' }));
      expect(await within(project).findByText('Reading people from Jira…')).toBeInTheDocument();
      expect(
        await within(project).findByRole('button', { name: 'Deactivate' }, { timeout: 5000 }),
      ).toBeInTheDocument();
    }
    expect(reloads).toEqual([0, 1, 2]);
  });

  it('AC-014.11 shows the returned error message and keeps the row unchanged when Activate fails', async () => {
    const user = userEvent.setup();
    server.use(http.post('*/api/v1/projects/activations', () => problem(409, 'MSG_NEW_PI_7')));
    renderApp(paths.jiraIntegration, { role: 'ADMIN' });

    const hr = await findRow('HR');
    await user.click(within(hr).getByRole('button', { name: 'Activate' }));

    expect(await screen.findByText(msg('MSG_NEW_PI_7'))).toBeInTheDocument();
    expect(within(hr).getByText('Not in T-Solve')).toBeInTheDocument();
    // The spinner of the finished request leaves the accessible name as "loading Activate" in jsdom.
    expect(await within(hr).findByRole('button', { name: /Activate/ })).toBeInTheDocument();
  });

  it('AC-016.3 asks MSG_NEW_PI_6 on Deactivate and sends nothing when cancelled', async () => {
    const user = userEvent.setup();
    const deactivateCalls: string[] = [];
    server.events.on('request:start', ({ request }) => {
      if (request.method === 'POST' && request.url.includes('/deactivation')) {
        deactivateCalls.push(request.url);
      }
    });

    renderApp(paths.jiraIntegration, { role: 'ADMIN' });
    const itsup = await findRow('ITSUP');
    await user.click(within(itsup).getByRole('button', { name: 'Deactivate' }));

    const dialog = await screen.findByRole('dialog');
    expect(dialog).toHaveTextContent(msg('MSG_NEW_PI_6', { project_key: 'ITSUP' }));
    expect(deactivateCalls).toHaveLength(0);

    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    expect(deactivateCalls).toHaveLength(0);
    expect(within(itsup).getByText('Active')).toBeInTheDocument();
  });

  it('AC-016.4 shows MSG05 and updates the row to Removed after confirm, and keeps row unchanged on error', async () => {
    const user = userEvent.setup();
    server.use(
      http.post('*/api/v1/projects/:projectId/deactivation', () => problem(409, 'MSG06'), {
        once: true,
      }),
    );

    renderApp(paths.jiraIntegration, { role: 'ADMIN' });
    const itsup = await findRow('ITSUP');
    await user.click(within(itsup).getByRole('button', { name: 'Deactivate' }));
    const dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByRole('button', { name: 'Deactivate' }));

    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    expect(within(itsup).getByText('Active')).toBeInTheDocument();

    const removedRow: SiteProjectRow = {
      jiraProjectKey: 'ITSUP',
      name: 'IT Support',
      categoryName: 'IT',
      state: 'REMOVED',
      notInJira: false,
      projectId: ITSUP_ID,
      departmentName: 'IT',
      projectManagers: ['Đỗ Minh Quân'],
      waitingReason: null,
    };
    server.use(
      getDeactivateProjectMockHandler(removedRow),
      getListSiteProjectsMockHandler({ membersSource: 'JIRA', projects: [removedRow] }),
    );

    await user.click(within(itsup).getByRole('button', { name: 'Deactivate' }));
    const confirm = await screen.findByRole('dialog');
    await user.click(within(confirm).getByRole('button', { name: 'Deactivate' }));

    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    expect(await within(itsup).findByText('Removed')).toBeInTheDocument();
  });
});

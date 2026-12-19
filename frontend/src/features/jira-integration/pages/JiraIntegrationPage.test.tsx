import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import { MOCK_USERS } from '@/mocks/session';
import type { CurrentUser } from '@/shared/api';
import { getListMyProjectsMockHandler } from '@/shared/api/generated/projects/projects.msw';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { paths } from '@/shared/routing';
import { renderApp } from '@/test/render';
import { ITNET_ID, ITSUP_ID, WAIT_ID } from '../mocks/data';

const MY_PROJECT_HEADINGS = [
  'No.',
  'Jira project key',
  'Department',
  'Project Managers',
  'Resolvers',
  'State',
];

function countRequests(pathname: string) {
  const seen = { count: 0 };
  const onStart = ({ request }: { request: Request }) => {
    if (request.method === 'GET' && new URL(request.url).pathname === pathname) {
      seen.count += 1;
    }
  };
  server.events.on('request:start', onStart);
  return seen;
}

function cellsOf(row: HTMLElement): string[] {
  return within(row)
    .getAllByRole('cell')
    .map((cell) => cell.textContent ?? '');
}

async function findRow(key: string) {
  return screen.findByRole('row', { name: new RegExp(`\\b${key}\\b`) }, { timeout: 5000 });
}

describe('JiraIntegrationPage (My Projects)', () => {
  beforeAll(async () => {
    await import('./JiraIntegrationPage');
  });

  afterEach(() => {
    server.events.removeAllListeners();
  });

  it('AC-017.3 shows the My Projects table with exact columns and links for a Project Manager', async () => {
    const myRequests = countRequests('/api/v1/projects');
    const siteRequests = countRequests('/api/v1/projects/site');
    renderApp(paths.jiraIntegration, { role: 'PROJECT_MANAGER' });

    const itnet = await findRow('ITNET');
    expect(myRequests.count).toBe(1);
    expect(siteRequests.count).toBe(0);
    expect(screen.getAllByRole('columnheader').map((h) => h.textContent)).toEqual(
      MY_PROJECT_HEADINGS,
    );

    expect(cellsOf(itnet)).toEqual(['1', 'ITNET', 'IT', 'Đỗ Minh Quân', '0', 'Removed']);
    expect(within(itnet).getByRole('link', { name: 'ITNET' })).toHaveAttribute(
      'href',
      paths.projectDetail(ITNET_ID),
    );

    const itsup = await findRow('ITSUP');
    expect(cellsOf(itsup)).toEqual(['2', 'ITSUP', 'IT', 'Đỗ Minh Quân', '1', 'Active']);
    expect(within(itsup).getByRole('link', { name: 'ITSUP' })).toHaveAttribute(
      'href',
      paths.projectDetail(ITSUP_ID),
    );
  });

  it('AC-017.3 AC-015.6 shows multiple Project Managers, nullable Department and Waiting to complete reason', async () => {
    server.use(
      getListMyProjectsMockHandler([
        {
          projectId: WAIT_ID,
          jiraProjectKey: 'WAIT',
          departmentName: null,
          projectManagers: ['Đỗ Minh Quân', 'Võ Thanh Tâm'],
          resolverCount: 3,
          status: 'ACTIVE',
          state: 'WAITING_TO_COMPLETE',
          waitingReason: {
            code: 'PROJECT_MANAGERS_IN_SEVERAL_DEPARTMENTS',
            people: [
              { fullName: 'Đỗ Minh Quân', departmentName: 'IT' },
              { fullName: 'Võ Thanh Tâm', departmentName: 'HR' },
            ],
          },
        },
      ]),
    );
    renderApp(paths.jiraIntegration, { role: 'PROJECT_MANAGER' });

    const waitRow = await findRow('WAIT');
    const cells = cellsOf(waitRow);
    expect(cells.slice(0, 5)).toEqual(['1', 'WAIT', '', 'Đỗ Minh Quân, Võ Thanh Tâm', '3']);
    expect(within(waitRow).getByText('Waiting to complete')).toBeInTheDocument();
    const reasonText = msg('MSG_NEW_PI_9', { people: 'Đỗ Minh Quân (IT), Võ Thanh Tâm (HR)' });
    expect(within(waitRow).getByText(reasonText)).toBeInTheDocument();
  });

  it('AC-017.3 shows loading state, empty MSG04, and error MSG06 with working Try again', async () => {
    let release: () => void = () => undefined;
    const held = new Promise<void>((resolve) => {
      release = resolve;
    });
    const started = { value: false };
    server.use(
      http.get(
        '*/api/v1/projects',
        async () => {
          started.value = true;
          await held;
          return problem(500, 'MSG06');
        },
        { once: true },
      ),
    );
    const user = userEvent.setup();
    renderApp(paths.jiraIntegration, { role: 'PROJECT_MANAGER' });

    await waitFor(() => expect(started.value).toBe(true), { timeout: 5000 });
    expect(screen.getByText('Loading ...')).toBeInTheDocument();
    release();

    const alert = await screen.findByRole('alert', {}, { timeout: 5000 });
    expect(alert).toHaveTextContent(msg('MSG06'));

    server.use(getListMyProjectsMockHandler([]));
    await user.click(within(alert).getByRole('button', { name: 'Try again' }));
    expect(await screen.findByText(msg('MSG04'))).toBeInTheDocument();
    expect(screen.queryByRole('columnheader', { name: 'No.' })).not.toBeInTheDocument();
  });

  it('AC-017.4 loads the Admin site list instead of My Projects for a user who is both Admin and PM', async () => {
    const adminPm: CurrentUser = {
      ...MOCK_USERS.pm,
      roles: ['EMPLOYEE', 'ADMIN', 'PROJECT_MANAGER'],
    };
    server.use(http.get('*/api/v1/me', () => HttpResponse.json(adminPm)));
    const myRequests = countRequests('/api/v1/projects');
    const siteRequests = countRequests('/api/v1/projects/site');

    renderApp(paths.jiraIntegration, { role: 'ADMIN' });
    await findRow('ITSUP');
    expect(siteRequests.count).toBe(1);
    expect(myRequests.count).toBe(0);
  });

  it('AC-017.3 denies an Employee without calling either Projects endpoint', async () => {
    const myRequests = countRequests('/api/v1/projects');
    const siteRequests = countRequests('/api/v1/projects/site');
    renderApp(paths.jiraIntegration, { role: 'EMPLOYEE' });

    expect(await screen.findByText(msg('MSG08'), {}, { timeout: 5000 })).toBeInTheDocument();
    expect(myRequests.count).toBe(0);
    expect(siteRequests.count).toBe(0);
  });
});

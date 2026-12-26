import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http } from 'msw';
import { server } from '@/mocks/server';
import { getGetProjectMockHandler } from '@/shared/api/generated/projects/projects.msw';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { paths } from '@/shared/routing';
import { renderApp } from '@/test/render';
import { ITNET_ID, ITSUP_ID, LEGACY_ID, WAIT_ID } from '../mocks/data';

const UNKNOWN_ID = '00000000-0000-4000-8000-000000000999';

async function openMembers(
  projectId = ITSUP_ID,
  role: 'PROJECT_MANAGER' | 'ADMIN' = 'PROJECT_MANAGER',
) {
  renderApp(paths.projectDetail(projectId), { role });
  return screen.findByRole('table', { name: 'Members' }, { timeout: 5000 });
}

describe('ProjectDetailPage', () => {
  beforeAll(async () => {
    await import('./ProjectDetailPage');
  });

  afterEach(() => {
    server.events.removeAllListeners();
  });

  it('AC-001.5 AC-001.7 shows the header, two tabs (Members and Settings), and read-only From Jira Members for a PM', async () => {
    const table = await openMembers();
    expect(screen.getByText('ITSUP — IT Support')).toBeInTheDocument();
    expect(screen.getByText('IT')).toBeInTheDocument();
    expect(screen.getByText('Active')).toBeInTheDocument();
    const managersLabel = screen.getByText('Project Managers', {
      selector: '.ant-descriptions-item-label',
    });
    expect(managersLabel.closest('.ant-descriptions-item')).toHaveTextContent('Đỗ Minh Quân');

    expect(screen.getByRole('tab', { name: 'Members' })).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Settings' })).toBeInTheDocument();
    expect(screen.getByText('From Jira')).toBeInTheDocument();

    const headers = within(table)
      .getAllByRole('columnheader')
      .map((header) => header.textContent);
    expect(headers).toEqual(['Full name', 'Email', 'Role', 'Added on']);

    const lan = within(table).getByRole('row', { name: /Trần Thị Lan/ });
    // 2026-10-01T18:30:00Z is 2 October in Vietnam (UTC+7).
    expect(within(lan).getByText('02/10/2026')).toBeInTheDocument();
    expect(within(lan).getByText('lan.tran@company.example')).toBeInTheDocument();
    expect(within(lan).getByText('Member')).toBeInTheDocument();

    const manager = within(table).getByRole('row', { name: /quan.do@company.example/ });
    expect(within(manager).getByText('Project Manager')).toBeInTheDocument();

    expect(screen.queryByRole('button', { name: 'Add member' })).not.toBeInTheDocument();
    expect(within(table).queryByRole('button', { name: /Remove/ })).not.toBeInTheDocument();
  });

  it('AC-001.5 allows an Admin to open Project Detail and shows key alone when jiraProjectName is null', async () => {
    await openMembers(LEGACY_ID, 'ADMIN');
    expect(screen.getByText('LEGACY')).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Members' })).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Settings' })).toBeInTheDocument();
  });

  it('AC-001.5 AC-015.6 shows several Project Managers, nullable Department and Waiting to complete reason in the header', async () => {
    server.use(
      getGetProjectMockHandler({
        id: WAIT_ID,
        jiraProjectKey: 'WAIT',
        jiraProjectName: 'Waiting board',
        departmentName: null,
        projectManagers: ['Đỗ Minh Quân', 'Võ Thanh Tâm'],
        status: 'ACTIVE',
        state: 'WAITING_TO_COMPLETE',
        waitingReason: {
          code: 'PROJECT_MANAGER_WITHOUT_DEPARTMENT',
          people: [{ fullName: 'Đỗ Minh Quân', departmentName: null }],
        },
        membersSource: 'JIRA',
      }),
    );

    await openMembers(WAIT_ID);
    expect(screen.getByText('WAIT — Waiting board')).toBeInTheDocument();
    const managersLabel = screen.getByText('Project Managers', {
      selector: '.ant-descriptions-item-label',
    });
    expect(managersLabel.closest('.ant-descriptions-item')).toHaveTextContent(
      'Đỗ Minh Quân, Võ Thanh Tâm',
    );
    const deptLabel = screen.getByText('Department', {
      selector: '.ant-descriptions-item-label',
    });
    expect(deptLabel.closest('.ant-descriptions-item')).toHaveTextContent(/^Department$/);
    expect(screen.getByText('Waiting to complete')).toBeInTheDocument();
    const missingDeptText = msg('MSG_NEW_PI_10', { user_name: 'Đỗ Minh Quân' });
    expect(screen.getByText(missingDeptText)).toBeInTheDocument();
  });

  it('AC-001.5 AC-001.7 shows Removed state on a Removed Project with read-only Members tab', async () => {
    const table = await openMembers(ITNET_ID);
    expect(screen.getByText('Removed')).toBeInTheDocument();
    expect(screen.getByText('From Jira')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Add member' })).not.toBeInTheDocument();
    expect(within(table).queryByRole('button', { name: /Remove/ })).not.toBeInTheDocument();
  });

  it('AC-001.6 shows MSG08 in place of the screen when the backend answers 403', async () => {
    server.use(http.get('*/api/v1/projects/:projectId', () => problem(403, 'MSG08')));
    renderApp(paths.projectDetail(ITSUP_ID), { role: 'PROJECT_MANAGER' });
    expect(await screen.findByText(msg('MSG08'), {}, { timeout: 5000 })).toBeInTheDocument();
    expect(screen.queryByRole('table', { name: 'Members' })).not.toBeInTheDocument();
  });

  it('AC-001.6 shows MSG04 when the Project does not exist (404)', async () => {
    renderApp(paths.projectDetail(UNKNOWN_ID), { role: 'PROJECT_MANAGER' });
    expect(await screen.findByText(msg('MSG04'), {}, { timeout: 5000 })).toBeInTheDocument();
    expect(screen.queryByRole('table', { name: 'Members' })).not.toBeInTheDocument();
  });

  it('AC-001.6 shows MSG06 when the request fails otherwise, and Try again reloads the screen', async () => {
    const user = userEvent.setup();
    server.use(
      http.get('*/api/v1/projects/:projectId/members', () => problem(500), { once: true }),
    );
    renderApp(paths.projectDetail(ITSUP_ID), { role: 'PROJECT_MANAGER' });
    expect(await screen.findByText(msg('MSG06'), {}, { timeout: 5000 })).toBeInTheDocument();
    expect(screen.queryByRole('table', { name: 'Members' })).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByRole('table', { name: 'Members' })).toBeInTheDocument();
  });
});

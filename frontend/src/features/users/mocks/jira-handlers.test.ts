import {
  getJiraMapping,
  getJiraMappingOptions,
  getJiraSyncRun,
  startJiraSync,
  updateJiraMapping,
  type JiraMapping,
} from '@/shared/api';
import { setDevUser } from '@/shared/auth';
import { HR_DEPARTMENT_ID } from './data';

// Mock-internal: the screens replace these handlers with their own, so the defaults the mock app serves are
// pinned here (and keep the default handlers covered).
describe('Jira mapping and sync mock handlers', () => {
  beforeEach(() => setDevUser('admin'));

  it('serves, validates and replaces the stored Jira mapping, and refuses non-Admins', async () => {
    const initial = await getJiraMapping();
    expect(initial.projectRoles).toEqual([
      { jiraRoleId: '10001', jiraRoleName: 'Team Leads', projectRole: 'PROJECT_MANAGER' },
    ]);
    expect((await getJiraMappingOptions()).departments.map((item) => item.name)).toEqual([
      'IT',
      'HR',
    ]);
    const hr = { departmentId: HR_DEPARTMENT_ID, name: 'HR' };
    const group = { jiraGroupId: 'g', jiraGroupName: 'group', department: hr };
    const invalid: unknown[] = [
      undefined,
      null,
      { projectRoles: 'x', groups: [], categories: [] },
      { projectRoles: [1], groups: [], categories: [] },
      { projectRoles: [{ jiraRoleId: 1, jiraRoleName: 'a', projectRole: 'RESOLVER' }] },
      { projectRoles: [{ jiraRoleId: '1', jiraRoleName: 2, projectRole: 'RESOLVER' }] },
      { projectRoles: [{ jiraRoleId: '1', jiraRoleName: 'a', projectRole: 'OWNER' }] },
      {
        projectRoles: [
          { jiraRoleId: '1', jiraRoleName: 'a', projectRole: 'RESOLVER' },
          { jiraRoleId: '1', jiraRoleName: 'b', projectRole: 'RESOLVER' },
        ],
        groups: [],
        categories: [],
      },
      { projectRoles: [], groups: [{ ...group, department: 'HR' }], categories: [] },
      { projectRoles: [], groups: [{ ...group, department: { departmentId: 'x', name: 'x' } }] },
      { projectRoles: [], groups: [{ ...group, department: { ...hr, name: 1 } }], categories: [] },
      { projectRoles: [], groups: [], categories: [{ ...group, jiraCategoryId: 'c' }] },
    ];
    for (const body of invalid) {
      await expect(Reflect.apply(updateJiraMapping, undefined, [body])).rejects.toMatchObject({
        status: 400,
        code: 'MSG01',
      });
    }
    expect(await getJiraMapping()).toEqual(initial);
    const replacement: JiraMapping = {
      projectRoles: [{ jiraRoleId: '10002', jiraRoleName: 'Developers', projectRole: 'RESOLVER' }],
      groups: [group],
      categories: [{ jiraCategoryId: 'c', jiraCategoryName: 'category', department: hr }],
    };
    expect(await updateJiraMapping(replacement)).toEqual(replacement);
    expect(await getJiraMapping()).toEqual(replacement);

    setDevUser('employee');
    await expect(getJiraMapping()).rejects.toMatchObject({ status: 403 });
    await expect(getJiraMappingOptions()).rejects.toMatchObject({ status: 403 });
    await expect(updateJiraMapping(replacement)).rejects.toMatchObject({ status: 403 });
  });

  it('walks a sync run through queued, running and finished, alternating the outcome, and refuses non-Admins', async () => {
    expect((await getJiraSyncRun()).status).toBeNull();
    await startJiraSync();
    await startJiraSync();
    // Queued: the previous result is served once, then the run is RUNNING, then it has ended.
    expect((await getJiraSyncRun()).status).toBeNull();
    await startJiraSync();
    expect(await getJiraSyncRun()).toMatchObject({ status: 'RUNNING', finishedAt: null });
    expect(await getJiraSyncRun()).toMatchObject({ status: 'SUCCEEDED', created: 1, updated: 2 });
    await startJiraSync();
    expect((await getJiraSyncRun()).status).toBe('SUCCEEDED');
    expect((await getJiraSyncRun()).status).toBe('RUNNING');
    expect((await getJiraSyncRun()).status).toBe('FAILED');

    setDevUser('employee');
    await expect(getJiraSyncRun()).rejects.toMatchObject({ status: 403 });
    await expect(startJiraSync()).rejects.toMatchObject({ status: 403 });
  });
});

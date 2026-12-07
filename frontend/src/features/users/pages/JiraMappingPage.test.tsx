import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import type { DepartmentRef, JiraMapping, JiraMappingOptions } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';

const mappingUrl = '*/api/v1/identity/jira-mapping';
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

  it('leavesStoredMappingReadOnlyAndRetries_AC_012_10', async () => {
    server.use(http.get(`${mappingUrl}/options`, () => problem(503, 'MSG06'), { once: true }));
    const user = userEvent.setup();
    renderApp('/users/jira-mapping', { role: 'ADMIN' });
    expect(await screen.findByText(msg('MSG06'), {}, { timeout: 5000 })).toBeInTheDocument();
    expect(await screen.findByText('Team Leads', { exact: true })).toBeInTheDocument();
    for (const value of ['Project Manager', 'it-support', 'IT', 'Internal', 'HR']) {
      expect(screen.getByText(value, { exact: true })).toBeInTheDocument();
    }
    expect(screen.queryByRole('combobox')).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Save' })).not.toBeInTheDocument();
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

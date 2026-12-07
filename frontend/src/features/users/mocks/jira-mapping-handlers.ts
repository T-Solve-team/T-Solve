import { delay, http, HttpResponse, type HttpHandler } from 'msw';
import type { JiraMapping, JiraMappingOptions } from '@/shared/api';
import { MOCK_DELAY_MS, problem } from '@/shared/api/mocks';
import { DEPARTMENTS } from './data';
import { isRecord } from './handover';
import { accountAccessError } from './state';

const url = '*/api/v1/identity/jira-mapping';
const options: JiraMappingOptions = {
  projectRoles: [
    { id: '10002', name: 'Developers' },
    { id: '10001', name: 'Team Leads' },
  ],
  groups: [{ id: 'jira-group-it', name: 'it-support' }],
  categories: [{ id: '20001', name: 'Internal' }],
  departments: DEPARTMENTS,
};
const initialMapping: JiraMapping = {
  projectRoles: [
    { jiraRoleId: '10001', jiraRoleName: 'Team Leads', projectRole: 'PROJECT_MANAGER' },
  ],
  groups: [],
  categories: [],
};
let mapping = initialMapping;

export function resetJiraMapping(): void {
  mapping = initialMapping;
}

function validRows(
  value: unknown,
  idKey: string,
  nameKey: string,
  validDestination: (row: Record<string, unknown>) => boolean,
) {
  const ids = new Set<string>();
  return (
    Array.isArray(value) &&
    value.every((row: unknown) => {
      if (!isRecord(row)) return false;
      const id = row[idKey];
      if (typeof id !== 'string' || typeof row[nameKey] !== 'string' || ids.has(id)) return false;
      ids.add(id);
      return validDestination(row);
    })
  );
}

function validDepartment({ department }: Record<string, unknown>) {
  return (
    isRecord(department) &&
    typeof department.name === 'string' &&
    DEPARTMENTS.some((option) => option.departmentId === department.departmentId)
  );
}

function isMapping(value: unknown): value is JiraMapping {
  return (
    isRecord(value) &&
    validRows(
      value.projectRoles,
      'jiraRoleId',
      'jiraRoleName',
      ({ projectRole }) => projectRole === 'PROJECT_MANAGER' || projectRole === 'RESOLVER',
    ) &&
    validRows(value.groups, 'jiraGroupId', 'jiraGroupName', validDepartment) &&
    validRows(value.categories, 'jiraCategoryId', 'jiraCategoryName', validDepartment)
  );
}

export const jiraMappingHandlers: HttpHandler[] = [
  http.get(url, async () => {
    await delay(MOCK_DELAY_MS);
    return accountAccessError() ?? HttpResponse.json(mapping);
  }),
  http.get(`${url}/options`, async () => {
    await delay(MOCK_DELAY_MS);
    return accountAccessError() ?? HttpResponse.json(options);
  }),
  http.put(url, async ({ request }) => {
    await delay(MOCK_DELAY_MS);
    const denied = accountAccessError();
    if (denied) return denied;

    const input: unknown = await request.json().catch(() => null);
    if (!isMapping(input)) return problem(400, 'MSG01', { params: { field_name: 'Jira mapping' } });
    mapping = input;
    return HttpResponse.json(mapping);
  }),
];

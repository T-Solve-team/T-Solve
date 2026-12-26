import type { SiteProjectList, SiteProjectRow } from '@/shared/api';

import { replaceRow } from './useSiteProjects';

const row = (overrides: Partial<SiteProjectRow>): SiteProjectRow => ({
  jiraProjectKey: 'ITSM',
  name: 'IT Service Desk',
  categoryName: 'Support',
  state: 'NOT_IN_TSOLVE',
  notInJira: false,
  projectId: null,
  departmentName: null,
  projectManagers: [],
  waitingReason: null,
  ...overrides,
});

describe('replaceRow', () => {
  it('AC-014.11 keeps the Jira name and category when the activated row comes back without them', () => {
    const list: SiteProjectList = {
      membersSource: 'JIRA',
      projects: [row({}), row({ jiraProjectKey: 'HR', name: 'People' })],
    };
    const updated = row({ name: null, categoryName: null, state: 'ACTIVE', projectId: 'p1' });

    expect(replaceRow(list, updated)?.projects).toEqual([
      { ...updated, name: 'IT Service Desk', categoryName: 'Support' },
      list.projects[1],
    ]);
  });

  it('AC-014.11 returns an unloaded list unchanged', () => {
    expect(replaceRow(undefined, row({}))).toBeUndefined();
  });
});

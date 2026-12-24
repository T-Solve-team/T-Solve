import type { ProjectMembership } from '@/shared/api';
import {
  issueAssistProjects,
  readIssueAssistFilters,
  updateIssueAssistFilters,
} from './issue-assist-filters';

describe('Issue Assist URL filters', () => {
  it('AC-009.9 reads the URL with one-based paging, ignores unknown values, and resets the page on a change', () => {
    expect(
      readIssueAssistFilters(
        new URLSearchParams(
          'outcome=REOPENED&classification=SIMPLE&from=2026-12-01&to=2026-12-10&page=3',
        ),
      ),
    ).toEqual({
      page: 3,
      range: { valid: true, from: '2026-12-01', to: '2026-12-10' },
      apiParams: {
        outcome: 'REOPENED',
        classification: 'SIMPLE',
        from: '2026-12-01',
        to: '2026-12-10',
        page: 2,
        size: 20,
      },
    });

    const unknown = readIssueAssistFilters(
      new URLSearchParams(
        'outcome=UNKNOWN&classification=UNKNOWN&from=2026-02-30&to=2026-03-04&page=Infinity',
      ),
    );
    expect(unknown.range.valid).toBe(false);
    expect(unknown.apiParams).toEqual({ page: 0, size: 20 });

    const original = new URLSearchParams(
      'classification=SIMPLE&page=2&from=2026-12-01&to=2026-12-10',
    );
    const next = updateIssueAssistFilters(original, { from: null, to: null });
    expect(next.toString()).toBe('classification=SIMPLE');
    expect(original.get('page')).toBe('2');
  });

  it('offers a Project only for a role the user holds in it', () => {
    const project = (projectId: string, roleInProject: ProjectMembership['roleInProject']) => ({
      projectId,
      roleInProject,
      jiraProjectKey: projectId,
      departmentId: 'it',
      departmentName: 'IT',
    });
    const managed = project('managed', 'PROJECT_MANAGER');
    const member = project('member', 'MEMBER');

    expect(issueAssistProjects([managed, member], ['PROJECT_MANAGER'])).toEqual([managed]);
    expect(issueAssistProjects([managed, member], ['TICKET_RESOLVER'])).toEqual([member]);
    expect(issueAssistProjects([managed, member], ['EMPLOYEE'])).toEqual([]);
  });
});

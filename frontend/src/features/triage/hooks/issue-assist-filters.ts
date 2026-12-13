import {
  IssueAssistClassification,
  IssueAssistOutcome,
  type ListIssueAssistParams,
  type ProjectMembership,
} from '@/shared/api';
import { PAGE_SIZE } from '@/shared/lib';
import { historyDateRange } from './history-filters';

export function issueAssistProjects(
  projects: readonly ProjectMembership[],
  roles: readonly string[],
) {
  return projects.filter(
    (project) =>
      (roles.includes('PROJECT_MANAGER') && project.roleInProject === 'PROJECT_MANAGER') ||
      (roles.includes('TICKET_RESOLVER') && project.roleInProject === 'MEMBER'),
  );
}

export function readIssueAssistFilters(search: URLSearchParams) {
  const rawPage = Number(search.get('page'));
  const page = Number.isSafeInteger(rawPage) && rawPage >= 1 ? rawPage : 1;
  const range = historyDateRange(search.get('from'), search.get('to'));
  const apiParams: ListIssueAssistParams = {
    page: page - 1,
    size: PAGE_SIZE,
    outcome: Object.values(IssueAssistOutcome).find((value) => value === search.get('outcome')),
    classification: Object.values(IssueAssistClassification).find(
      (value) => value === search.get('classification'),
    ),
    projectId: search.get('projectId') || undefined,
    from: range.valid ? range.from : undefined,
    to: range.valid ? range.to : undefined,
  };
  return { page, range, apiParams };
}

export function updateIssueAssistFilters(
  current: URLSearchParams,
  changes: Partial<
    Record<'projectId' | 'outcome' | 'classification' | 'from' | 'to', string | null>
  >,
) {
  const next = new URLSearchParams(current);
  next.delete('page');
  for (const [name, value] of Object.entries(changes)) {
    if (value) next.set(name, value);
    else next.delete(name);
  }
  return next;
}

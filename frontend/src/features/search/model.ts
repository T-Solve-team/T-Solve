import type { SolutionScope } from '@/shared/api';

/** UI label of each Solution scope (spec AC-001.3, AC-001.16, AC-002.7). */
export const SOLUTION_SCOPE_LABELS: Record<SolutionScope, string> = {
  DEPARTMENT: 'Department',
  COMPANY: 'Whole company',
  PROJECT: 'This Project only',
};

/** Maximum length of the Search box query (spec AC-002.4). */
export const SOLUTIONS_QUERY_MAX = 200;

/** The filters of the Solutions screen; each is a URL search param. */
export type SolutionFilter =
  'q' | 'projectId' | 'departmentId' | 'status' | 'scope' | 'source' | 'mine';

import { useGetSolutionFilterOptions } from '@/shared/api';

/** Distinct Projects and Departments of the Solutions the user may see (AC-001.19, AC-001.20). */
export function useSolutionFilterOptions() {
  return useGetSolutionFilterOptions();
}

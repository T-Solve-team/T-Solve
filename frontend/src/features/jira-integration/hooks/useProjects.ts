import { useListMyProjects } from '@/shared/api';

/** Every Project of which the signed-in Project Manager is a Project Manager, ordered by key (AC-017.1). */
export function useProjects() {
  return useListMyProjects();
}

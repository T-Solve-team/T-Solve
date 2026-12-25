import { useListImportDrafts, type ImportDraftSummary } from '@/shared/api';
import { useManagedProjectOptions } from './useManagedProjects';

export type DraftRow = ImportDraftSummary & { project: string };

/** The caller's Drafts with their Project, newest first. */
export function useOwnDrafts() {
  const projects = useManagedProjectOptions();
  const query = useListImportDrafts();
  // a Draft of a Project the user no longer manages cannot be opened (AC-002.9): hide it (BUG-195)
  const rows: DraftRow[] | undefined = query.data?.flatMap((draft) => {
    const project = projects.find((item) => item.value === draft.projectId)?.label;
    return project === undefined ? [] : [{ ...draft, project }];
  });
  return { query, rows };
}

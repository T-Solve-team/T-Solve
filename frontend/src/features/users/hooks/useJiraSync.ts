import { useQueryClient } from '@tanstack/react-query';
import { getGetJiraSyncRunQueryKey, useGetJiraSyncRun, useStartJiraSync } from '@/shared/api';

export function useJiraSync() {
  const client = useQueryClient();
  const run = useGetJiraSyncRun();
  const start = useStartJiraSync({
    mutation: {
      meta: { handlesOwnErrors: true },
      // The 202 only queues a run; the previous result stays in the cache until the next read replaces it.
      onSuccess: () => client.invalidateQueries({ queryKey: getGetJiraSyncRunQueryKey() }),
    },
  });

  return { run, start };
}

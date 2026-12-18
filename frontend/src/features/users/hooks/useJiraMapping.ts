import { useQueryClient } from '@tanstack/react-query';
import {
  getGetJiraMappingQueryKey,
  useGetJiraMapping,
  useGetJiraMappingOptions,
  useUpdateJiraMapping,
} from '@/shared/api';
import { showMessage } from '@/shared/messages';

export function useJiraMapping() {
  const client = useQueryClient();
  const mapping = useGetJiraMapping();
  const options = useGetJiraMappingOptions();
  const save = useUpdateJiraMapping({
    mutation: {
      meta: { handlesOwnErrors: true },
      onSuccess: async (saved) => {
        const queryKey = getGetJiraMappingQueryKey();
        await client.cancelQueries({ queryKey });
        client.setQueryData(queryKey, saved);
        showMessage('MSG05');
        await client.invalidateQueries({ queryKey });
      },
    },
  });

  return { mapping, options, save };
}

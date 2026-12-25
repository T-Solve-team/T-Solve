import { useQueryClient } from '@tanstack/react-query';
import {
  getGetDepartmentQueryKey,
  useCreateDepartment,
  useDeleteDepartment,
  useRestoreDepartment,
  useUpdateDepartment,
} from '@/shared/api';
import { showMessage } from '@/shared/messages';

export function useAddDepartment() {
  const client = useQueryClient();
  return useCreateDepartment({
    mutation: {
      meta: { handlesOwnErrors: true },
      onSuccess: () => {
        showMessage('MSG05');
        // The 2.2 table and the Add User form read different queries (AC-002.9).
        return client.invalidateQueries();
      },
    },
  });
}

export function useSaveDepartment() {
  const client = useQueryClient();
  return useUpdateDepartment({
    mutation: {
      meta: { handlesOwnErrors: true },
      onSuccess: (data, variables) => {
        client.setQueryData(getGetDepartmentQueryKey(variables.departmentId), data);
        showMessage('MSG05');
        return client.invalidateQueries();
      },
    },
  });
}

/** UC-14: errors go to the app's handler, which shows the message of the code (AC-020.6). */
export function useRemoveDepartment() {
  const client = useQueryClient();
  return useDeleteDepartment({
    mutation: {
      onSuccess: (_, { departmentId }) => {
        showMessage('MSG46');
        // The open popup still reads the deleted Department; reading it again would only answer 404.
        const [deleted] = getGetDepartmentQueryKey(departmentId);
        void client.invalidateQueries({ queryKey: [deleted], refetchType: 'none' });
        void client.invalidateQueries({ predicate: (query) => query.queryKey[0] !== deleted });
      },
    },
  });
}

/** UC-15: errors go to the app's handler, which shows the message of the code (AC-022.8). */
export function useRestoreDepartmentAction() {
  const client = useQueryClient();
  return useRestoreDepartment({
    mutation: {
      onSuccess: () => {
        showMessage('MSG52');
        void client.invalidateQueries();
      },
    },
  });
}

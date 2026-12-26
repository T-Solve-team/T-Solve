import { useQueryClient } from '@tanstack/react-query';
import {
  getGetProjectQueryKey,
  getListMemberCandidatesQueryKey,
  getListMyProjectsQueryKey,
  getListProjectMembersQueryKey,
  getListSiteProjectsQueryKey,
  isUnauthorizedError,
  useAddProjectMembers,
  useRemoveProjectMember,
  type ApiError,
  type ProjectMemberResponse,
} from '@/shared/api';
import { showMessage } from '@/shared/messages';

/** Adds and removes Project members (AC-023.17): MSG05 and the returned list, or the message of the error code. */
export function useMemberChanges(projectId: string) {
  const client = useQueryClient();

  const mutation = {
    meta: { handlesOwnErrors: true },
    onSuccess: (members: ProjectMemberResponse[]) => {
      showMessage('MSG05');
      client.setQueryData(getListProjectMembersQueryKey(projectId), members);
      // The Project Managers and the state shown on these screens follow from the members.
      for (const queryKey of [
        getGetProjectQueryKey(projectId),
        getListMemberCandidatesQueryKey(projectId),
        getListSiteProjectsQueryKey(),
        getListMyProjectsQueryKey(),
      ]) {
        void client.invalidateQueries({ queryKey });
      }
    },
    onError: (error: ApiError) => {
      if (!isUnauthorizedError(error)) showMessage(error.code, error.params);
    },
  };

  return {
    add: useAddProjectMembers({ mutation }),
    remove: useRemoveProjectMember({ mutation }),
  };
}

import { useQueryClient } from '@tanstack/react-query';
import {
  getGetProjectQueryKey,
  getGetProjectSettingsQueryKey,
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
      // Removing a member can also clear the Project's default Resolver (AC-023.14).
      for (const queryKey of [
        getGetProjectQueryKey(projectId),
        getGetProjectSettingsQueryKey(projectId),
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

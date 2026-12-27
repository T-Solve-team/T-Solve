import type { ProjectMemberResponse } from '@/shared/api';
import { ConfirmDialog } from '@/shared/ui';
import { useMemberChanges } from '../hooks/useMemberChanges';

type RemoveMemberConfirmProps = {
  projectId: string;
  projectKey: string;
  member: ProjectMemberResponse;
  onClose: () => void;
};

/** Asks before a member is removed: MSG55 for a Resolver, MSG_NEW_PI_14 for a Project Manager (AC-023.17). */
export function RemoveMemberConfirm({
  projectId,
  projectKey,
  member,
  onClose,
}: RemoveMemberConfirmProps) {
  const { remove } = useMemberChanges(projectId);
  return (
    <ConfirmDialog
      isOpen
      code={member.role === 'PROJECT_MANAGER' ? 'MSG_NEW_PI_14' : 'MSG55'}
      params={{ user_name: member.fullName ?? member.email, project_key: projectKey }}
      isDanger
      okText="Remove"
      isConfirming={remove.isPending}
      onConfirm={() => remove.mutate({ projectId, userId: member.userId }, { onSuccess: onClose })}
      onCancel={() => {
        if (!remove.isPending) onClose();
      }}
    />
  );
}

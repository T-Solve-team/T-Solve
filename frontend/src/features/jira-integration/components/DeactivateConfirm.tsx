import type { SiteProjectRow } from '@/shared/api';
import { ConfirmDialog } from '@/shared/ui';

type DeactivateConfirmProps = {
  project: SiteProjectRow | null;
  isConfirming: boolean;
  onConfirm: (project: SiteProjectRow) => void;
  onCancel: () => void;
};

/** Confirmation popup before deactivating a Project (AC-016.3, MSG_NEW_PI_6). */
export function DeactivateConfirm({
  project,
  isConfirming,
  onConfirm,
  onCancel,
}: DeactivateConfirmProps) {
  return (
    <ConfirmDialog
      isOpen={project !== null}
      code="MSG_NEW_PI_6"
      params={{ project_key: project?.jiraProjectKey ?? '' }}
      isDanger
      okText="Deactivate"
      isConfirming={isConfirming}
      onConfirm={() => {
        if (project) onConfirm(project);
      }}
      onCancel={() => {
        if (!isConfirming) onCancel();
      }}
    />
  );
}

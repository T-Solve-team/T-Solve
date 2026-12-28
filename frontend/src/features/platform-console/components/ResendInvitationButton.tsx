import { Button, Flex, Typography } from 'antd';
import { isUnauthorizedError, useResendFirstAdminInvitation } from '@/shared/api';
import { msg, showMessage } from '@/shared/messages';
import styles from './WorkspaceTable.module.css';

/**
 * "Resend invitation" of a Workspace whose Admin has not signed in yet (STORY-009). The answer is shown next to the
 * button: "Invitation sent to <email>." or MSG140 once an Admin has signed in meanwhile.
 */
export function ResendInvitationButton({ workspaceId }: { workspaceId: string }) {
  // MSG140 is shown next to the button; the global handler still takes 401.
  const resend = useResendFirstAdminInvitation({ mutation: { meta: { handlesOwnErrors: true } } });
  const refused = resend.error?.code === 'MSG140';

  return (
    <Flex vertical align="start">
      <Button
        type="link"
        size="small"
        className={styles.action}
        loading={resend.isPending}
        disabled={refused}
        onClick={() =>
          resend.mutate(
            { workspaceId },
            {
              onError: (error) => {
                if (error.code !== 'MSG140' && !isUnauthorizedError(error)) {
                  showMessage(error.code, error.params);
                }
              },
            },
          )
        }
      >
        Resend invitation
      </Button>
      {resend.data && (
        <Typography.Text type="success" className={styles.invitationConfirmation}>
          Invitation sent to {resend.data.email}.
        </Typography.Text>
      )}
      {refused && <Typography.Text type="secondary">{msg('MSG140')}</Typography.Text>}
    </Flex>
  );
}

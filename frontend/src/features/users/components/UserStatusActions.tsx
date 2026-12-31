import { LoadingOutlined } from '@ant-design/icons';
import { Button, Flex, Typography } from 'antd';
import { useId, useRef, useState } from 'react';
import { flushSync } from 'react-dom';
import {
  isUnauthorizedError,
  UserAccountDeactivationReason,
  UserAccountStatus,
  type ApiError,
  type UpdateUserStatusRequest,
  type UserDetail,
} from '@/shared/api';
import { msg, showMessage } from '@/shared/messages';
import { ConfirmDialog, ErrorState, LoadingState } from '@/shared/ui';
import { useUserHandoverOptions } from '../hooks/useUserDetail';
import { useChangeUserStatus } from '../hooks/useUserMutations';
import { HandOverResponsibilitiesModal } from './HandOverResponsibilitiesModal';
import styles from './UserScreens.module.css';

type UserStatusActionsProps = { user: UserDetail };

export function UserStatusActions({ user }: UserStatusActionsProps) {
  const selfHelpId = useId();
  const [dialog, setDialog] = useState<'confirm' | 'handover' | null>(null);
  const change = useChangeUserStatus();
  const submitting = useRef(false);
  const isActive = user.status === UserAccountStatus.ACTIVE;
  const isSelfDeactivation = isActive && user.isCurrentUser;
  const options = useUserHandoverOptions(user.id, false);
  const [lookupStatus, setLookupStatus] = useState<'idle' | 'checking' | 'error'>('idle');
  const isChecking = lookupStatus === 'checking';
  const checking = useRef(false);
  const statusButton = useRef<HTMLButtonElement>(null);
  const [soleManagerOf, setSoleManagerOf] = useState<string | null>(null);
  const isRemovedFromJira =
    !isActive && user.deactivationReason === UserAccountDeactivationReason.REMOVED_FROM_JIRA;
  const needsHandoverCompletion = !isActive && user.handoverOpen;
  const explanation = isRemovedFromJira
    ? msg('MSG_NEW_IDENTITY_1')
    : soleManagerOf
      ? msg('MSG_NEW_IDENTITY_2', { project_names: soleManagerOf })
      : isSelfDeactivation
        ? msg('MSG112')
        : null;

  async function checkHandover() {
    if (checking.current || submitting.current) return;
    checking.current = true;
    setSoleManagerOf(null);
    setLookupStatus('checking');
    const result = await options.refetch();
    checking.current = false;
    // The browser drops the focus of the button disabled while checking: give it back before a popup records
    // its opener (BUG-800).
    flushSync(() => setLookupStatus(result.isSuccess ? 'idle' : 'error'));
    if (document.activeElement === document.body) statusButton.current?.focus();
    if (!result.isSuccess) return;
    // AC-006.6: a sole Project Manager is explained before any hand-over is offered; no Project is handed over.
    const protectedProjects = result.data.projects.map((item) => item.project.name);
    setSoleManagerOf(protectedProjects.length ? protectedProjects.join(', ') : null);
    if (protectedProjects.length) return;
    setDialog(result.data.spaces.length ? 'handover' : 'confirm');
  }

  function save(data: UpdateUserStatusRequest, onError?: (error: ApiError) => void) {
    if (submitting.current) return;
    submitting.current = true;
    change.mutate(
      { userId: user.id, data },
      {
        onSuccess: () => setDialog(null),
        onError:
          onError ??
          ((error) => {
            if (isUnauthorizedError(error)) return;
            showMessage(error.code, error.params);
          }),
        onSettled: () => {
          submitting.current = false;
        },
      },
    );
  }

  function close() {
    setDialog(null);
  }

  return (
    <>
      <Flex vertical align="end" gap="small">
        <Button
          ref={statusButton}
          aria-describedby={explanation ? selfHelpId : undefined}
          danger={isActive}
          disabled={isSelfDeactivation || isRemovedFromJira || change.isPending || isChecking}
          icon={change.isPending ? <LoadingOutlined aria-hidden /> : undefined}
          aria-busy={change.isPending}
          onClick={() => {
            if (isActive) void checkHandover();
            else save({ status: UserAccountStatus.ACTIVE });
          }}
        >
          {isActive ? 'Deactivate' : 'Reactivate'}
        </Button>
        {explanation && (
          <Typography.Text id={selfHelpId} className={styles.explanation}>
            {explanation}
          </Typography.Text>
        )}
        {needsHandoverCompletion && (
          <Button disabled={change.isPending} onClick={() => setDialog('handover')}>
            Hand over responsibilities
          </Button>
        )}
      </Flex>
      {isChecking && <LoadingState />}
      {lookupStatus === 'error' && options.isError && (
        <ErrorState error={options.error} onRetry={() => void checkHandover()} />
      )}
      {dialog === 'confirm' && (
        <ConfirmDialog
          isOpen={dialog === 'confirm'}
          code="MSG57"
          okText="Deactivate"
          params={{ user_name: user.fullName ?? user.email }}
          isDanger
          isConfirming={change.isPending}
          onCancel={close}
          onConfirm={() => save({ status: UserAccountStatus.DEACTIVATED })}
        />
      )}
      {dialog === 'handover' && (
        <HandOverResponsibilitiesModal
          userId={user.id}
          userName={user.fullName ?? user.email}
          isSubmitting={change.isPending}
          isCompletion={!isActive}
          onCancel={close}
          onSubmit={(handovers, onError) =>
            save({ ...handovers, status: UserAccountStatus.DEACTIVATED }, onError)
          }
        />
      )}
    </>
  );
}

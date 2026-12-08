import { Form, Select } from 'antd';
import { useRef } from 'react';
import { isUnauthorizedError } from '@/shared/api';
import { applyApiErrors, rules } from '@/shared/forms';
import { showMessage } from '@/shared/messages';
import { ErrorState, FormField, FormModal } from '@/shared/ui';
import { useAssignUpdateAction } from '../hooks/useNeedsUpdateActions';
import { useNeedsUpdateAssignees } from '../hooks/useNeedsUpdateAssignees';

type AssignUpdateFormValues = {
  assigneeId: string;
};

type AssignUpdateModalProps = {
  ticketId: string | null;
  isDisabled?: boolean;
  isOpen: boolean;
  onClose: () => void;
  /** After a successful assignment (MSG_NEW_REVIEW_3 is already shown). */
  onAssigned: () => void;
};

/**
 * Assign update popup (STORY-018, AC-018.9): loads eligible accounts (D-R6) for one Needs update ticket.
 */
export function AssignUpdateModal({
  ticketId,
  isOpen,
  onClose,
  onAssigned,
  isDisabled = false,
}: AssignUpdateModalProps) {
  const [form] = Form.useForm<AssignUpdateFormValues>();
  const assignees = useNeedsUpdateAssignees(ticketId, isOpen);
  const assignUpdate = useAssignUpdateAction();
  const submitting = useRef(false);

  const options = (assignees.data ?? []).map((account) => ({
    value: account.id,
    label: account.fullName ? `${account.fullName} (${account.email})` : account.email,
  }));

  const okDisabled =
    isDisabled ||
    ticketId === null ||
    assignees.isPending ||
    assignees.isError ||
    options.length === 0;

  function handleSubmit(values: AssignUpdateFormValues) {
    if (okDisabled || submitting.current || ticketId === null) return;
    submitting.current = true;
    const selected = assignees.data?.find((account) => account.id === values.assigneeId);
    const name = selected?.fullName || selected?.email || '';
    assignUpdate.mutate(
      { data: { ticketId, assigneeId: values.assigneeId } },
      {
        onSuccess: () => {
          showMessage('MSG_NEW_REVIEW_3', { name });
          onAssigned();
        },
        onSettled: () => {
          submitting.current = false;
        },
        onError: (error) => {
          if (isUnauthorizedError(error)) return;
          if (!applyApiErrors(form, error)) showMessage(error.code, error.params);
        },
      },
    );
  }

  return (
    <FormModal<AssignUpdateFormValues>
      isOpen={isOpen}
      title="Assign update"
      width={520}
      form={form}
      okText="Assign"
      isSubmitting={assignUpdate.isPending}
      isOkDisabled={okDisabled}
      onSubmit={handleSubmit}
      onCancel={() => {
        if (!submitting.current) onClose();
      }}
    >
      {assignees.isError ? (
        <ErrorState error={assignees.error} onRetry={() => void assignees.refetch()} />
      ) : (
        <FormField<AssignUpdateFormValues>
          name="assigneeId"
          label="Assignee"
          rules={[rules.required('Assignee')]}
        >
          <Select
            aria-label="Assignee"
            placeholder="Select an assignee"
            loading={assignees.isPending}
            virtual={false}
            options={options}
          />
        </FormField>
      )}
    </FormModal>
  );
}

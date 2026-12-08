import { Form, Input } from 'antd';
import { useRef } from 'react';
import { isUnauthorizedError, type StillRightRequest } from '@/shared/api';
import { applyApiErrors, rules } from '@/shared/forms';
import { showMessage } from '@/shared/messages';
import { FormField, FormModal } from '@/shared/ui';
import { useStillRightAction } from '../hooks/useNeedsUpdateActions';

type StillRightFormValues = Pick<StillRightRequest, 'reason'>;
const REASON_MAX = 1000;

type StillRightModalProps = {
  ticketIds: string[];
  isDisabled?: boolean;
  isOpen: boolean;
  onClose: () => void;
  /** After confirmation succeeds (MSG_NEW_REVIEW_4 is already shown). */
  onConfirmed: () => void;
};

/**
 * Still right popup (STORY-018, AC-018.4 / AC-018.9): requires one reason (≤ 1,000 chars) for all selected tickets.
 */
export function StillRightModal({
  ticketIds,
  isOpen,
  onClose,
  onConfirmed,
  isDisabled = false,
}: StillRightModalProps) {
  const [form] = Form.useForm<StillRightFormValues>();
  const stillRight = useStillRightAction();
  const submitting = useRef(false);

  function handleSubmit(values: StillRightFormValues) {
    if (isDisabled || submitting.current) return;
    submitting.current = true;
    stillRight.mutate(
      { data: { ticketIds, reason: values.reason } },
      {
        onSuccess: onConfirmed,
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
    <FormModal<StillRightFormValues>
      isOpen={isOpen}
      title="Still right"
      width={600}
      form={form}
      okText="Confirm"
      isSubmitting={stillRight.isPending}
      isOkDisabled={isDisabled}
      onSubmit={handleSubmit}
      onCancel={() => {
        if (!submitting.current) onClose();
      }}
    >
      <FormField<StillRightFormValues>
        name="reason"
        label="Reason"
        rules={[rules.required('Reason'), rules.maxLength('Reason', REASON_MAX)]}
      >
        <Input.TextArea rows={3} count={{ show: true, max: REASON_MAX }} />
      </FormField>
    </FormModal>
  );
}

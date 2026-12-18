import { Form, Input, Select } from 'antd';
import { useRef } from 'react';
import { isUnauthorizedError, type ApiError, type WrongMarkRequest } from '@/shared/api';
import { applyApiErrors, rules } from '@/shared/forms';
import { showMessage } from '@/shared/messages';
import { FormField, FormModal } from '@/shared/ui';
import { WRONG_MARK_LABELS } from '../lib/issue-assist-labels';

const REASONS = Object.entries(WRONG_MARK_LABELS).map(([value, label]) => ({ value, label }));
const TEXT_LIMIT = 500;

type Props = {
  isOpen: boolean;
  isSubmitting: boolean;
  onSubmit: (
    data: WrongMarkRequest,
    callbacks: { onSuccess: () => void; onError: (error: ApiError) => void; onSettled: () => void },
  ) => void;
  onClose: () => void;
};

export function WrongMarkDialog({ isOpen, isSubmitting, onSubmit, onClose }: Props) {
  const [form] = Form.useForm<WrongMarkRequest>();
  const reason = Form.useWatch('reason', form);
  const submitting = useRef(false);

  function submit({ reason, text }: WrongMarkRequest) {
    if (submitting.current) return;
    submitting.current = true;
    onSubmit(reason === 'OTHER' ? { reason, text: text?.trim() } : { reason }, {
      onSuccess: onClose,
      onError: (error) => {
        if (isUnauthorizedError(error) || applyApiErrors(form, error)) return;
        showMessage(error.code, error.params);
      },
      onSettled: () => {
        submitting.current = false;
      },
    });
  }

  return (
    <FormModal
      isOpen={isOpen}
      title="Mark as wrong"
      form={form}
      okText="Mark as wrong"
      isOkDanger
      isSubmitting={isSubmitting}
      onSubmit={submit}
      onCancel={() => {
        if (!submitting.current) onClose();
      }}
    >
      <FormField<WrongMarkRequest> name="reason" label="Reason" rules={[rules.required('Reason')]}>
        <Select options={REASONS} virtual={false} disabled={isSubmitting} />
      </FormField>
      {reason === 'OTHER' && (
        <FormField<WrongMarkRequest>
          name="text"
          label="Details"
          preserve={false}
          rules={[rules.required('Details'), rules.maxLength('Details', TEXT_LIMIT)]}
        >
          <Input.TextArea
            rows={4}
            count={{ show: true, max: TEXT_LIMIT }}
            disabled={isSubmitting}
          />
        </FormField>
      )}
    </FormModal>
  );
}

import { Alert, Flex, Form, Input } from 'antd';
import { useState } from 'react';
import {
  isUnauthorizedError,
  useRejectSignup,
  type SignupRejected,
  type SignupReview,
} from '@/shared/api';
import { applyApiErrors, rules } from '@/shared/forms';
import { showMessage } from '@/shared/messages';
import { FormField, FormModal } from '@/shared/ui';
import { conflictText, REVIEW_TEXTS } from '../hooks/signup-review';

type RejectValues = { reason: string };

const REASON_MAX = 500;

type RejectSignupDialogProps = {
  signup: SignupReview;
  /** The reason the dialog opens with (AC-004.6, AC-004.9). */
  reason: string;
  onClose: () => void;
  /** After the reject or a 409: the list is out of date. */
  onChanged: (result?: SignupRejected) => void;
};

/** Reject a Sign-up with a reason of 1–500 characters (STORY-005); a 409 tells who decided first (AC-005.3). */
export function RejectSignupDialog({
  signup,
  reason,
  onClose,
  onChanged,
}: RejectSignupDialogProps) {
  const [form] = Form.useForm<RejectValues>();
  const [conflict, setConflict] = useState<string | null>(null);
  const reject = useRejectSignup({ mutation: { meta: { handlesOwnErrors: true } } });

  function submit({ reason: text }: RejectValues) {
    reject.mutate(
      { signupId: signup.signupId, data: { reason: text.trim(), version: signup.version } },
      {
        onSuccess: (result) => {
          onChanged(result);
          onClose();
        },
        onError: (error) => {
          if (isUnauthorizedError(error)) return;
          if (error.status === 409) {
            setConflict(conflictText(error));
            onChanged();
          } else if (error.params.reason === 'REASON_TOO_LONG') {
            form.setFields([{ name: 'reason', errors: [REVIEW_TEXTS.reasonTooLong] }]);
          } else if (!applyApiErrors(form, error)) {
            showMessage(error.code, error.params);
          }
        },
      },
    );
  }

  return (
    <FormModal<RejectValues>
      isOpen
      title="Reject Sign-up"
      kind="danger"
      width={600}
      form={form}
      okText="Reject"
      isOkDanger
      isOkDisabled={conflict !== null}
      isSubmitting={reject.isPending}
      onSubmit={submit}
      onCancel={onClose}
    >
      <Flex vertical gap="middle">
        {conflict && <Alert type="error" showIcon title={conflict} />}
        <FormField<RejectValues>
          name="reason"
          label="Reason"
          initialValue={reason}
          rules={[
            rules.required('Reason'),
            { max: REASON_MAX, message: REVIEW_TEXTS.reasonTooLong },
          ]}
        >
          <Input.TextArea aria-label="Reason" rows={4} count={{ show: true, max: REASON_MAX }} />
        </FormField>
      </Flex>
    </FormModal>
  );
}

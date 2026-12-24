import { Alert, Checkbox, Flex, Form, Typography } from 'antd';
import { useEffect } from 'react';
import { msg } from '@/shared/messages';
import { FormField, FormModal } from '@/shared/ui';
import { offPageText } from '../lib/offPageText';

/** What an unticked box means (glossary "Solution scope", AC-016.5). */
const DEPARTMENT_SCOPE_HINT =
  'If not ticked, the Solutions screen and the automatic answers use a Department Solution only in its Department; the Knowledge Chatbot can use it to answer anyone in the company. A Solution restricted to its Project stays there.';

type ApproveFormValues = {
  useForWholeCompany?: boolean;
};

type ApproveDialogProps = {
  isOpen: boolean;
  count: number;
  /** Selected tickets on other pages of the queue, which the user does not see now. */
  offPageCount?: number;
  allProjectScoped: boolean;
  isSubmitting?: boolean;
  isDisabled?: boolean;
  onConfirm: (useForWholeCompany: boolean) => void;
  onCancel: () => void;
};

/**
 * Approve confirmation dialog with the "Use for the whole company" option (STORY-016, AC-016.5).
 * Always opens with the checkbox unchecked; disables it when every selected Ticket is PROJECT-scoped.
 */
export function ApproveDialog({
  isOpen,
  count,
  offPageCount = 0,
  allProjectScoped,
  isSubmitting = false,
  isDisabled = false,
  onConfirm,
  onCancel,
}: ApproveDialogProps) {
  const [form] = Form.useForm<ApproveFormValues>();

  useEffect(() => {
    if (isOpen) {
      form.setFieldsValue({ useForWholeCompany: false });
    }
  }, [form, isOpen]);

  function handleSubmit(values: ApproveFormValues) {
    if (isDisabled || isSubmitting) return;
    onConfirm(!allProjectScoped && Boolean(values.useForWholeCompany));
  }

  return (
    <FormModal<ApproveFormValues>
      isOpen={isOpen}
      title="Approve"
      form={form}
      okText={count === 1 ? 'Approve ticket' : `Approve ${count} tickets`}
      isSubmitting={isSubmitting}
      isOkDisabled={isDisabled}
      onSubmit={handleSubmit}
      onCancel={onCancel}
    >
      <Flex vertical gap="small">
        <Typography.Paragraph>{msg('MSG19', { count })}</Typography.Paragraph>
        {offPageCount > 0 && <Alert type="warning" showIcon title={offPageText(offPageCount)} />}
        <FormField<ApproveFormValues>
          name="useForWholeCompany"
          valuePropName="checked"
          initialValue={false}
        >
          <Checkbox disabled={allProjectScoped}>Use for the whole company</Checkbox>
        </FormField>
        <Typography.Text type="secondary">
          {allProjectScoped ? 'Restricted in Jira: this Project only' : DEPARTMENT_SCOPE_HINT}
        </Typography.Text>
      </Flex>
    </FormModal>
  );
}

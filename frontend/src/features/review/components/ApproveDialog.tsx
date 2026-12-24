import { Checkbox, Flex, Form, Typography } from 'antd';
import { useEffect } from 'react';
import { msg } from '@/shared/messages';
import { FormField, FormModal } from '@/shared/ui';

type ApproveFormValues = {
  useForWholeCompany?: boolean;
};

type ApproveDialogProps = {
  isOpen: boolean;
  count: number;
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
        <FormField<ApproveFormValues>
          name="useForWholeCompany"
          valuePropName="checked"
          initialValue={false}
        >
          <Checkbox disabled={allProjectScoped}>Use for the whole company</Checkbox>
        </FormField>
        {allProjectScoped && (
          <Typography.Text type="secondary">Restricted in Jira: this Project only</Typography.Text>
        )}
      </Flex>
    </FormModal>
  );
}

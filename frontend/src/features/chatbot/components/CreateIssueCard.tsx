import { CloseOutlined } from '@ant-design/icons';
import { Alert, Button, Flex, Form, Input, Select, Typography, type FormInstance } from 'antd';
import type { ChatbotIssueDraft, ChatbotIssueRequest } from '@/shared/api';
import { rules } from '@/shared/forms';
import { msg, type MsgParams } from '@/shared/messages';
import { AppForm, FormField } from '@/shared/ui';
import type { InlineIssueErrorCode, IssueFormValues } from '../hooks/useChatbotIssue';
import { ISSUE_DESCRIPTION_MAX_LENGTH, ISSUE_SUMMARY_MAX_LENGTH } from '../model';
import styles from './Conversation.module.css';

type CreateIssueCardProps = {
  draft: ChatbotIssueDraft;
  inlineError?: { code: InlineIssueErrorCode; params: MsgParams };
  isSubmitting: boolean;
  onSubmit: (values: ChatbotIssueRequest, form: FormInstance<IssueFormValues>) => void;
  onCancel: () => void;
};

/** 12.1 inline Jira issue form card directly under an answer (STORY-016, variant C). */
export function CreateIssueCard({
  draft,
  inlineError,
  isSubmitting,
  onSubmit,
  onCancel,
}: CreateIssueCardProps) {
  const [form] = Form.useForm<IssueFormValues>();
  const hasDepartments = draft.departments.length > 0;
  const initialDepartmentId =
    draft.departmentId !== null &&
    draft.departments.some((department) => department.departmentId === draft.departmentId)
      ? draft.departmentId
      : undefined;

  function handleFinish(values: IssueFormValues) {
    if (values.departmentId === undefined) return;
    onSubmit(
      {
        summary: values.summary,
        description: values.description ?? '',
        departmentId: values.departmentId,
      },
      form,
    );
  }

  return (
    <section aria-label="Create Jira issue" className={styles.issueCard}>
      <header className={styles.issueHeader}>
        <span>Create Jira issue</span>
        <Button
          type="text"
          size="small"
          icon={<CloseOutlined aria-hidden />}
          aria-label="Close"
          disabled={isSubmitting}
          onClick={onCancel}
        />
      </header>
      <div className={styles.issueBody}>
        <Typography.Paragraph type="secondary" className={styles.issueIntro}>
          {msg('MSG144')}
        </Typography.Paragraph>
        {inlineError && (
          <Alert
            type="error"
            title={msg(inlineError.code, inlineError.params)}
            className={styles.issueAlert}
          />
        )}
        <AppForm<IssueFormValues>
          form={form}
          disabled={isSubmitting}
          initialValues={{
            summary: draft.summary,
            description: draft.description,
            departmentId: initialDepartmentId,
          }}
          onFinish={handleFinish}
        >
          <FormField<IssueFormValues>
            name="summary"
            label="Summary"
            rules={[
              rules.required('Summary'),
              rules.maxLength('Summary', ISSUE_SUMMARY_MAX_LENGTH),
            ]}
          >
            <Input count={{ show: true, max: ISSUE_SUMMARY_MAX_LENGTH }} />
          </FormField>
          <FormField<IssueFormValues>
            name="description"
            label="Description"
            rules={[rules.maxLength('Description', ISSUE_DESCRIPTION_MAX_LENGTH)]}
          >
            <Input.TextArea rows={4} count={{ show: true, max: ISSUE_DESCRIPTION_MAX_LENGTH }} />
          </FormField>
          <FormField<IssueFormValues>
            name="departmentId"
            label="Department"
            rules={[{ required: true, message: msg('MSG01', { field_name: 'Department' }) }]}
          >
            <Select
              virtual={false}
              options={draft.departments.map((department) => ({
                value: department.departmentId,
                label: department.name,
              }))}
            />
          </FormField>
          <Flex justify="end" gap="small">
            <Button disabled={isSubmitting} onClick={onCancel}>
              Cancel
            </Button>
            <Button
              type="primary"
              htmlType="submit"
              loading={isSubmitting}
              disabled={isSubmitting || !hasDepartments}
            >
              Create in Jira
            </Button>
          </Flex>
        </AppForm>
      </div>
    </section>
  );
}

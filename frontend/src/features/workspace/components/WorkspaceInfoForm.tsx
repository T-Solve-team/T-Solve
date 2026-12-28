import { Button, Flex, Form, Input } from 'antd';
import type { WorkspaceInfo, WorkspaceUpdateRequest } from '@/shared/api';
import { rules } from '@/shared/forms';
import { showMessage } from '@/shared/messages';
import { AppForm, FormField, SectionCard } from '@/shared/ui';
import { useUpdateWorkspaceInfo } from '../hooks/useWorkspace';
import { applyWorkspaceErrors } from '../lib/workingHours';
import styles from './CompanyForm.module.css';
import { WorkingHoursFields } from './WorkingHoursFields';

type WorkspaceInfoFormProps = { workspace: WorkspaceInfo };

/** 2.2 "Company information" section (STORY-010). */
export function WorkspaceInfoForm({ workspace }: WorkspaceInfoFormProps) {
  const [form] = Form.useForm<WorkspaceUpdateRequest>();
  const update = useUpdateWorkspaceInfo();
  // The company name and the Working hours are edited (AC-010.3); the Jira site is in the Ticket trackers section
  // (AC-010.1, KAN-494). Cancel restores both (AC-017.6).
  const loaded: WorkspaceUpdateRequest = {
    companyName: workspace.companyName,
    workingHours: workspace.workingHours,
  };

  function submit(values: WorkspaceUpdateRequest) {
    update.mutate(
      { data: { companyName: values.companyName, workingHours: values.workingHours } },
      {
        onError: (error) => {
          if (!applyWorkspaceErrors(form, error)) showMessage(error.code, error.params);
        },
      },
    );
  }

  return (
    <SectionCard title="Company information">
      <AppForm<WorkspaceUpdateRequest>
        form={form}
        initialValues={loaded}
        onFinish={submit}
        disabled={update.isPending}
      >
        <div className={styles.cols}>
          <div>
            <FormField<WorkspaceUpdateRequest>
              name="companyName"
              label="Company name"
              rules={[rules.required('Company name'), rules.maxLength('Company name', 100)]}
            >
              <Input autoComplete="organization" count={{ show: true, max: 100 }} />
            </FormField>
          </div>
          <WorkingHoursFields timeZone={workspace.workingHours.timeZone} />
        </div>
        <Flex justify="end" gap="small" className={styles.actions}>
          <Button onClick={() => form.resetFields()}>Cancel</Button>
          <Button
            type="primary"
            htmlType="submit"
            loading={update.isPending}
            aria-busy={update.isPending}
          >
            Save
          </Button>
        </Flex>
      </AppForm>
    </SectionCard>
  );
}

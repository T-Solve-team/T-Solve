import { Button, Flex, Form, Input } from 'antd';
import { useRef } from 'react';
import type { WorkspaceSetupRequest } from '@/shared/api';
import { rules } from '@/shared/forms';
import { showMessage } from '@/shared/messages';
import { AppForm, FormField, SectionCard } from '@/shared/ui';
import { isWorkspaceAlreadySetUp, useSetUpWorkspace } from '../hooks/useWorkspace';
import { applyWorkspaceErrors, DEFAULT_WORKING_HOURS } from '../lib/workingHours';
import styles from './CompanyForm.module.css';
import { WorkingHoursFields } from './WorkingHoursFields';

// AC-017.2: Setup starts with the default Working hours and sends them with the other fields.
const INITIAL: Partial<WorkspaceSetupRequest> = { workingHours: DEFAULT_WORKING_HOURS };

export function WorkspaceSetupForm() {
  const [form] = Form.useForm<WorkspaceSetupRequest>();
  const setup = useSetUpWorkspace();
  const submitting = useRef(false);

  function submit(values: WorkspaceSetupRequest) {
    if (submitting.current) return;
    submitting.current = true;
    setup.mutate(
      { data: values },
      {
        onError: (error) => {
          if (isWorkspaceAlreadySetUp(error)) return;
          if (!applyWorkspaceErrors(form, error)) showMessage(error.code, error.params);
        },
        onSettled: () => {
          submitting.current = false;
        },
      },
    );
  }

  return (
    <SectionCard title="Company information">
      <AppForm<WorkspaceSetupRequest>
        form={form}
        initialValues={INITIAL}
        onFinish={submit}
        disabled={setup.isPending}
      >
        <div className={styles.cols}>
          <div>
            <FormField<WorkspaceSetupRequest>
              name="companyName"
              label="Company name"
              rules={[rules.required('Company name'), rules.maxLength('Company name', 100)]}
            >
              <Input autoComplete="organization" count={{ show: true, max: 100 }} />
            </FormField>
            <FormField<WorkspaceSetupRequest>
              name="jiraSiteUrl"
              label="Jira site address"
              rules={[
                rules.required('Jira site address'),
                rules.maxLength('Jira site address', 200),
              ]}
            >
              <Input placeholder="https://company.atlassian.net" count={{ show: true, max: 200 }} />
            </FormField>
          </div>
          <WorkingHoursFields timeZone={DEFAULT_WORKING_HOURS.timeZone} />
        </div>
        <Flex justify="end" className={styles.actions}>
          <Button
            aria-label="Save"
            aria-busy={setup.isPending}
            type="primary"
            htmlType="submit"
            loading={setup.isPending}
            disabled={setup.isPending}
          >
            Save
          </Button>
        </Flex>
      </AppForm>
    </SectionCard>
  );
}

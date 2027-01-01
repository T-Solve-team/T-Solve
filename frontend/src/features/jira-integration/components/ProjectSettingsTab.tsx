import { Button, Form, InputNumber, Select, Switch, Typography } from 'antd';
import { useEffect } from 'react';
import type { ProjectMemberResponse, ProjectSettings } from '@/shared/api';
import { useSession } from '@/shared/auth';
import { showMessage } from '@/shared/messages';
import { AppForm, ErrorState, FormField, LoadingState } from '@/shared/ui';
import { useProjectSettings, useSaveProjectSettings } from '../hooks/useProjectSettings';
import {
  DEFAULT_THRESHOLD,
  LABELS,
  NO_RESOLVER,
  requiredNumber,
  THRESHOLDS,
  applyFieldErrors,
  toFormValues,
  toRequest,
  type SettingsFormValues,
} from './projectSettingsForm';
import { IssueTypesField } from './IssueTypesField';
import { SuggestionAccuracyTable } from './SuggestionAccuracyTable';
import styles from './ProjectSettingsTab.module.css';

/** AC-018.7: the review deadline help text. */
const REVIEW_DEADLINE_HELP =
  'Working days the Project Manager has to review a Solution before it expires.';

type ProjectSettingsTabProps = {
  projectId: string;
  /** A Removed Project shows its settings read-only (AC-018.6). */
  isRemoved: boolean;
  members: readonly ProjectMemberResponse[];
};

/** 3.2 Project Detail — Settings tab (STORY-018 to STORY-021, STORY-024). */
export function ProjectSettingsTab({ projectId, isRemoved, members }: ProjectSettingsTabProps) {
  const settings = useProjectSettings(projectId);
  if (settings.isPending) return <LoadingState />;
  if (settings.isError) {
    return (
      <ErrorState
        sectionName="Settings"
        error={settings.error}
        onRetry={() => void settings.refetch()}
      />
    );
  }
  return (
    <SettingsForm
      projectId={projectId}
      settings={settings.data}
      isRemoved={isRemoved}
      members={members}
    />
  );
}

type SettingsFormProps = {
  projectId: string;
  settings: ProjectSettings;
  isRemoved: boolean;
  members: readonly ProjectMemberResponse[];
};

function SettingsForm({ projectId, settings, isRemoved, members }: SettingsFormProps) {
  const [form] = Form.useForm<SettingsFormValues>();
  const { reminderHours, closeHours } = Form.useWatch('autoClose', form) ?? settings.autoClose;
  const autoCloseHelp =
    typeof reminderHours === 'number' && typeof closeHours === 'number'
      ? `T-Solve reminds the Reporter after ${reminderHours} working hours ` +
        `and closes the Issue ${closeHours} working hours later if nobody answers.`
      : 'T-Solve reminds the Reporter, then closes the Issue if nobody answers.';
  const assistEnabled = Form.useWatch('assistEnabled', form) ?? settings.assistEnabled;
  const save = useSaveProjectSettings(projectId);
  const { defaults } = settings;
  const { session } = useSession();
  // Only a Project Manager of this Project may read the figures; an Admin sees no table (AC-018.12).
  const isProjectManager = members.some(
    (member) => member.userId === session?.user.id && member.role === 'PROJECT_MANAGER',
  );

  const thresholdOptions = [
    {
      value: DEFAULT_THRESHOLD,
      label: `Workspace default (${defaults.confidenceThreshold.toFixed(2)})`,
    },
    ...THRESHOLDS.map((value) => ({ value, label: value })),
  ];
  const resolverOptions = [
    { value: NO_RESOLVER, label: 'None' },
    ...members
      .filter((member) => member.role === 'MEMBER')
      .map((member) => ({ value: member.userId, label: member.fullName ?? member.email })),
  ];

  const resolverIds = new Set(resolverOptions.map((option) => option.value));

  // Tabs keep the form mounted, so new initialValues cannot clear a removed Resolver.
  useEffect(() => {
    const selected: unknown = form.getFieldValue('defaultResolverId');
    if (
      selected !== NO_RESOLVER &&
      !members.some((member) => member.role === 'MEMBER' && member.userId === selected)
    ) {
      form.setFieldValue('defaultResolverId', NO_RESOLVER);
    }
  }, [form, members]);

  function handleFinish(values: SettingsFormValues) {
    const data = toRequest(values);
    if (!data) return;
    save.mutate(
      { projectId, data },
      {
        onSuccess: (stored) => form.setFieldsValue(toFormValues(stored, resolverIds)),
        onError: (error) => {
          if (error.status === 401) return;
          if (error.fieldErrors.length > 0) applyFieldErrors(form, error);
          else showMessage(error.code, error.params);
        },
      },
    );
  }

  return (
    <AppForm<SettingsFormValues>
      form={form}
      disabled={isRemoved}
      initialValues={toFormValues(settings, resolverIds)}
      onFinish={handleFinish}
    >
      <div className={styles.group}>
        <FormField name="assistEnabled" label={LABELS.assistEnabled} valuePropName="checked">
          <Switch />
        </FormField>
        <IssueTypesField projectId={projectId} readOnly={isRemoved || !assistEnabled} />
        <FormField name="confidenceThreshold" label={LABELS.confidenceThreshold}>
          <Select className={styles.select} options={thresholdOptions} virtual={false} />
        </FormField>
        {isProjectManager && <SuggestionAccuracyTable projectId={projectId} />}
      </div>

      <div className={styles.group}>
        <FormField
          name={['autoClose', 'enabled']}
          label={LABELS.autoCloseEnabled}
          valuePropName="checked"
        >
          <Switch />
        </FormField>
        <Typography.Paragraph type="secondary">{autoCloseHelp}</Typography.Paragraph>
        <div className={styles.fields}>
          <FormField
            name={['autoClose', 'reminderHours']}
            label={LABELS.reminderHours}
            rules={[requiredNumber(LABELS.reminderHours)]}
          >
            <InputNumber />
          </FormField>
          <FormField
            name={['autoClose', 'closeHours']}
            label={LABELS.closeHours}
            rules={[requiredNumber(LABELS.closeHours)]}
          >
            <InputNumber />
          </FormField>
        </div>
      </div>

      <div className={styles.group}>
        <FormField name="defaultResolverId" label={LABELS.defaultResolverId}>
          <Select className={styles.select} options={resolverOptions} />
        </FormField>
      </div>

      <div className={styles.group}>
        <Typography.Title level={3} className={styles.title}>
          Needs update
        </Typography.Title>
        <div className={styles.four}>
          <FormField name={['needsUpdate', 'helpfulRate']} label={LABELS.helpfulRate}>
            <InputNumber step={0.01} placeholder={String(defaults.helpfulRate)} />
          </FormField>
          <FormField name={['needsUpdate', 'minRatings']} label={LABELS.minRatings}>
            <InputNumber placeholder={String(defaults.minRatings)} />
          </FormField>
          <FormField name={['needsUpdate', 'wrongMarks']} label={LABELS.wrongMarks}>
            <InputNumber placeholder={String(defaults.wrongMarks)} />
          </FormField>
          <FormField name={['needsUpdate', 'wrongDays']} label={LABELS.wrongDays}>
            <InputNumber placeholder={String(defaults.wrongDays)} />
          </FormField>
        </div>
      </div>

      <div className={styles.group}>
        <FormField
          name="reviewRange"
          label={LABELS.reviewRange}
          extra={REVIEW_DEADLINE_HELP}
          rules={[requiredNumber(LABELS.reviewRange)]}
        >
          <InputNumber />
        </FormField>
      </div>

      {!isRemoved && (
        <div className={styles.group}>
          <Form.Item>
            <Button type="primary" htmlType="submit" loading={save.isPending}>
              Save
            </Button>
          </Form.Item>
        </div>
      )}
    </AppForm>
  );
}

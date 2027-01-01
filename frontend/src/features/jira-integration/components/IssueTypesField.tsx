import { Button, Checkbox, Form } from 'antd';
import type { ProjectIssueType } from '@/shared/api';
import { msg } from '@/shared/messages';
import { ErrorState, FormField, LoadingState } from '@/shared/ui';
import { useProjectIssueTypes } from '../hooks/useProjectSettings';
import { LABELS, type SettingsFormValues } from './projectSettingsForm';

const HELP = 'T-Solve answers only new Issues of these types.';

/** The types that are checked: the chosen ones, or the standard ones while the default applies (AC-024.6). */
function checkedIds(types: readonly ProjectIssueType[], chosen: string[] | null | undefined) {
  return types
    .filter((type) => (chosen ? chosen.includes(type.id) : type.standard))
    .map((type) => type.id);
}

type IssueTypesFieldProps = {
  projectId: string;
  /** Read-only while Issue Assist is off or the Project is Removed (AC-024.10). */
  readOnly: boolean;
};

/** "Issue types" of the Settings tab (project-integration STORY-024). */
export function IssueTypesField({ projectId, readOnly }: IssueTypesFieldProps) {
  const types = useProjectIssueTypes(projectId);

  if (types.isPending || types.isError) {
    return (
      <Form.Item label={LABELS.issueTypeIds}>
        {/* Registers the stored value, so Save sends it unchanged (AC-024.10). */}
        <Form.Item<SettingsFormValues> name="issueTypeIds" noStyle>
          <StoredValue />
        </Form.Item>
        {types.isPending ? (
          <LoadingState />
        ) : (
          <ErrorState
            sectionName={LABELS.issueTypeIds}
            error={null}
            onRetry={() => void types.refetch()}
          />
        )}
      </Form.Item>
    );
  }
  return (
    <FormField<SettingsFormValues>
      name="issueTypeIds"
      label={LABELS.issueTypeIds}
      extra={HELP}
      rules={[
        {
          validator: (_, chosen: string[] | null) =>
            checkedIds(types.data, chosen).length > 0
              ? Promise.resolve()
              : Promise.reject(new Error(msg('MSG01', { field_name: LABELS.issueTypeIds }))),
        },
      ]}
    >
      <IssueTypeChecks types={types.data} readOnly={readOnly} />
    </FormField>
  );
}

function StoredValue() {
  return null;
}

type IssueTypeChecksProps = {
  types: ProjectIssueType[];
  readOnly: boolean;
  /** Given by the form item. */
  value?: string[] | null;
  onChange?: (value: string[] | null) => void;
};

function IssueTypeChecks({ types, readOnly, value, onChange }: IssueTypeChecksProps) {
  return (
    <>
      <div role="group" aria-label={LABELS.issueTypeIds}>
        <Checkbox.Group
          disabled={readOnly}
          options={types.map((type) => ({ value: type.id, label: type.name }))}
          value={checkedIds(types, value)}
          onChange={(ids) => onChange?.(ids)}
        />
      </div>
      {value && (
        <Button type="link" disabled={readOnly} onClick={() => onChange?.(null)}>
          Use default
        </Button>
      )}
    </>
  );
}

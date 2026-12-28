import { Button, Descriptions, Select } from 'antd';
import { useState } from 'react';
import {
  JiraProjectRoleMappingProjectRole as ProjectRole,
  type ApiError,
  type JiraMapping,
  type JiraMappingOption,
  type JiraMappingOptions,
} from '@/shared/api';
import { AppForm, ConfirmDialog, EmptyState, ErrorState, FormField } from '@/shared/ui';
import { Section } from './Section';
import styles from './UserScreens.module.css';

const ROLE_LABELS: Record<ProjectRole, string> = {
  PROJECT_MANAGER: 'Project Manager',
  RESOLVER: 'Resolver',
};
const UNMAPPED = { value: '', label: 'Not mapped' };
const ROLE_CHOICES = [
  UNMAPPED,
  ...Object.values(ProjectRole).map((value) => ({ value, label: ROLE_LABELS[value] })),
];

type Choice = { value: string; label: string };
type Row = JiraMappingOption & { saved?: Choice };
type MappingFields = Record<keyof JiraMapping, Record<string, Choice>>;
type JiraMappingFormProps = {
  mapping: JiraMapping;
  options?: JiraMappingOptions;
  saveError: ApiError | null;
  saving: boolean;
  onSave: (mapping: JiraMapping) => void;
};

function mappingRows(stored: Row[], available: JiraMappingOption[] = []): Row[] {
  // A full replacement must keep saved rows even when Jira no longer lists their IDs.
  const rows = new Map(stored.map((row) => [row.id, row]));
  for (const item of available) rows.set(item.id, { ...rows.get(item.id), ...item });
  return [...rows.values()].sort(
    (a, b) =>
      a.name.localeCompare(b.name, undefined, { sensitivity: 'base' }) ||
      (a.projectKey ?? '').localeCompare(b.projectKey ?? ''),
  );
}

export function JiraMappingForm({
  mapping,
  options,
  saveError,
  saving,
  onSave,
}: JiraMappingFormProps) {
  const [toConfirm, setToConfirm] = useState<JiraMapping | null>(null);
  const roles = mappingRows(
    mapping.projectRoles.map(({ jiraRoleId: id, jiraRoleName: name, projectRole }) => ({
      id,
      name,
      saved: { value: projectRole, label: ROLE_LABELS[projectRole] },
    })),
    options?.projectRoles,
  );
  const groups = mappingRows(
    mapping.groups.map(({ jiraGroupId: id, jiraGroupName: name, department }) => ({
      id,
      name,
      saved: { value: department.departmentId, label: department.name },
    })),
    options?.groups,
  );
  const categories = mappingRows(
    mapping.categories.map(({ jiraCategoryId: id, jiraCategoryName: name, department }) => ({
      id,
      name,
      saved: { value: department.departmentId, label: department.name },
    })),
    options?.categories,
  );
  const departments = [
    UNMAPPED,
    ...(options?.departments ?? []).map(({ departmentId, name }) => ({
      value: departmentId,
      label: name,
    })),
  ];

  function submit(values: MappingFields) {
    const mappedDepartments = (key: 'groups' | 'categories', rows: Row[]) =>
      rows.flatMap(({ id, name }) => {
        const choice = values[key]?.[`jira-${id}`];
        return choice?.value
          ? [{ id, name, department: { departmentId: choice.value, name: choice.label } }]
          : [];
      });

    const next: JiraMapping = {
      projectRoles: roles.flatMap(({ id, name }) => {
        const role = values.projectRoles?.[`jira-${id}`]?.value;
        return role === ProjectRole.PROJECT_MANAGER || role === ProjectRole.RESOLVER
          ? [{ jiraRoleId: id, jiraRoleName: name, projectRole: role }]
          : [];
      }),
      groups: mappedDepartments('groups', groups).map(({ id, name, department }) => ({
        jiraGroupId: id,
        jiraGroupName: name,
        department,
      })),
      categories: mappedDepartments('categories', categories).map(({ id, name, department }) => ({
        jiraCategoryId: id,
        jiraCategoryName: name,
        department,
      })),
    };
    // The first role mapping makes Jira the source of every Project's members (AC-012.12).
    if (mapping.projectRoles.length === 0 && next.projectRoles.length > 0) setToConfirm(next);
    else onSave(next);
  }

  function section(title: string, field: keyof JiraMapping, rows: Row[], choices: Choice[]) {
    return (
      <Section title={title} className={styles.part}>
        {rows.length === 0 ? (
          <EmptyState />
        ) : options ? (
          rows.map(({ id, name, projectKey, saved }) => (
            <FormField<MappingFields>
              key={id}
              name={[field, `jira-${id}`]}
              label={field === 'projectRoles' && projectKey ? `${name} (${projectKey})` : name}
              initialValue={saved ?? UNMAPPED}
              className={styles.map}
              layout="horizontal"
              labelAlign="left"
              colon={false}
              labelCol={{ xs: 24, md: { flex: '0 0 320px' } }}
              wrapperCol={{ xs: 24, md: { flex: '1 1 0' } }}
            >
              <Select<Choice>
                labelInValue
                options={choices}
                virtual={false}
                className={styles.choice}
              />
            </FormField>
          ))
        ) : (
          <Descriptions
            column={1}
            colon={false}
            className={styles.rows}
            classNames={{ label: styles.label }}
            items={rows.map(({ id, name, saved }) => ({
              key: id,
              label: name,
              children: saved?.label,
            }))}
          />
        )}
      </Section>
    );
  }

  return (
    <AppForm<MappingFields> name="jira-mapping" labelWrap disabled={saving} onFinish={submit}>
      {section('Jira project roles', 'projectRoles', roles, ROLE_CHOICES)}
      {section('Jira groups', 'groups', groups, departments)}
      {section('Jira project categories', 'categories', categories, departments)}
      {options && (
        <>
          {saveError && <ErrorState error={saveError} />}
          <div className={styles.foot}>
            <Button type="primary" htmlType="submit" loading={saving}>
              Save
            </Button>
          </div>
        </>
      )}
      {toConfirm && (
        <ConfirmDialog
          isOpen
          code="MSG_NEW_IDENTITY_3"
          okText="Save mapping"
          onConfirm={() => {
            onSave(toConfirm);
            setToConfirm(null);
          }}
          onCancel={() => setToConfirm(null)}
        />
      )}
    </AppForm>
  );
}

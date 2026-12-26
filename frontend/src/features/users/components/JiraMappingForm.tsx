import { Button, Descriptions, Flex, Select } from 'antd';
import {
  JiraProjectRoleMappingProjectRole as ProjectRole,
  type ApiError,
  type JiraMapping,
  type JiraMappingOption,
  type JiraMappingOptions,
} from '@/shared/api';
import { AppForm, EmptyState, ErrorState, FormField, SectionCard } from '@/shared/ui';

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

    onSave({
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
    });
  }

  function section(title: string, field: keyof JiraMapping, rows: Row[], choices: Choice[]) {
    return (
      <SectionCard title={title}>
        {rows.length === 0 ? (
          <EmptyState />
        ) : options ? (
          rows.map(({ id, name, projectKey, saved }) => (
            <FormField<MappingFields>
              key={id}
              name={[field, `jira-${id}`]}
              label={field === 'projectRoles' && projectKey ? `${name} (${projectKey})` : name}
              initialValue={saved ?? UNMAPPED}
            >
              <Select<Choice> labelInValue options={choices} virtual={false} />
            </FormField>
          ))
        ) : (
          <Descriptions
            column={1}
            items={rows.map(({ id, name, saved }) => ({
              key: id,
              label: name,
              children: saved?.label,
            }))}
          />
        )}
      </SectionCard>
    );
  }

  return (
    <AppForm<MappingFields> name="jira-mapping" disabled={saving} onFinish={submit}>
      <Flex vertical gap="middle">
        {section('Jira project roles', 'projectRoles', roles, ROLE_CHOICES)}
        {section('Jira groups', 'groups', groups, departments)}
        {section('Jira project categories', 'categories', categories, departments)}
        {options && (
          <>
            {saveError && <ErrorState error={saveError} />}
            <Flex justify="end">
              <Button type="primary" htmlType="submit" loading={saving}>
                Save
              </Button>
            </Flex>
          </>
        )}
      </Flex>
    </AppForm>
  );
}

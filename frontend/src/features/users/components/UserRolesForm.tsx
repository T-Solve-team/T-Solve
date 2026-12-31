import { LoadingOutlined } from '@ant-design/icons';
import { Button, Checkbox, Flex, Form, Select, Typography } from 'antd';
import { useId } from 'react';
import {
  Role,
  UserAccountSource,
  useGetJiraMapping,
  useGetUserCreationOptions,
  useGetUserDepartments,
  type UpdateUserRolesRequest,
  type UserDetail,
} from '@/shared/api';
import { ROLE_LABELS, ROLES } from '@/shared/auth';
import { applyApiErrors, rules } from '@/shared/forms';
import { msg, showMessage } from '@/shared/messages';
import { AppForm, EmptyState, ErrorState, FormField, LoadingState } from '@/shared/ui';
import { Section } from './Section';
import styles from './UserScreens.module.css';
import { useRoleUpdateFlow } from '../hooks/useRoleUpdateFlow';
import { FromJiraLabel } from './FromJiraLabel';
import { HandOverResponsibilitiesModal } from './HandOverResponsibilitiesModal';
import { onMultiSelectKeyDown } from './multi-select-keyboard';

type UserRolesFormProps = { user: UserDetail };

/** AC-014.2: these Roles come from the Jira synchronisation and are never assigned by hand. */
const DERIVED_ROLES: readonly string[] = [Role.PROJECT_MANAGER, Role.TICKET_RESOLVER];

export function UserRolesForm({ user }: UserRolesFormProps) {
  const adminHelpId = useId();
  const [form] = Form.useForm<UpdateUserRolesRequest>();
  const roles: UpdateUserRolesRequest['roles'] = Form.useWatch('roles', form) ?? user.roles;
  const departments = useGetUserDepartments();
  const options = useGetUserCreationOptions();
  const mapping = useGetJiraMapping();
  const flow = useRoleUpdateFlow(user, (error) => {
    if (!applyApiErrors(form, error)) showMessage(error.code, error.params);
  });
  const derivedHelpId = useId();
  const isJira = user.source === UserAccountSource.JIRA;
  const rolesSource = mapping.data?.projectRoles.length === 0 ? 'Projects' : 'Jira';
  const isKnowledgeManager = roles.includes(Role.KNOWLEDGE_MANAGER);
  const isBusy = flow.isPending || flow.step !== null;
  const protectsAdmin = user.isCurrentUser && user.roles.includes(Role.ADMIN);

  if (departments.isPending || options.isPending) return <LoadingState />;
  if (departments.isError)
    return (
      <ErrorState
        sectionName="Roles"
        error={departments.error}
        onRetry={() => void departments.refetch()}
      />
    );
  if (options.isError)
    return (
      <ErrorState
        sectionName="Roles"
        error={options.error}
        onRetry={() => void options.refetch()}
      />
    );

  const departmentLabels = new Map(
    departments.data.map(({ departmentId, name }) => [departmentId, name]),
  );
  // Jira owns these assignments, so even deleted Departments must round-trip unchanged.
  if (isJira) {
    for (const { departmentId, name } of user.departments) {
      if (!departmentLabels.has(departmentId))
        departmentLabels.set(departmentId, `${name} (Deleted)`);
    }
  }
  const departmentIds = user.departments
    .map(({ departmentId }) => departmentId)
    .filter((id) => departmentLabels.has(id));

  return (
    <Section title="Roles">
      {flow.step === 'checking' && <LoadingState />}
      {flow.step === 'options-error' && flow.optionsError && (
        <ErrorState error={flow.optionsError} onRetry={flow.retryOptions} />
      )}
      <AppForm<UpdateUserRolesRequest>
        aria-label="User roles"
        form={form}
        disabled={isBusy}
        onFinish={flow.submit}
        initialValues={{
          roles: user.roles,
          departmentIds,
          spaceIds: user.managedSpaces.map((space) => space.spaceId),
        }}
      >
        <FormField<UpdateUserRolesRequest>
          name="departmentIds"
          label="Department"
          extra={isJira ? <FromJiraLabel /> : undefined}
        >
          <Select
            mode="multiple"
            onInputKeyDown={onMultiSelectKeyDown}
            allowClear
            disabled={isJira}
            virtual={false}
            optionFilterProp="label"
            options={Array.from(departmentLabels, ([value, label]) => ({ value, label }))}
          />
        </FormField>
        {!departmentLabels.size && <EmptyState />}
        <FormField<UpdateUserRolesRequest>
          name="roles"
          label="Roles"
          rules={[{ ...rules.required('Roles'), type: 'array' }]}
          extra={
            protectsAdmin ? (
              <Typography.Text id={adminHelpId}>{msg('MSG113')}</Typography.Text>
            ) : undefined
          }
        >
          <Checkbox.Group className={styles.checks}>
            {ROLES.map((value) => {
              const isDerived = DERIVED_ROLES.includes(value);
              const labelId = `${derivedHelpId}-${value}`;
              return (
                <Flex key={value} gap="small" wrap align="center">
                  <Checkbox
                    value={value}
                    disabled={
                      isBusy ||
                      value === Role.EMPLOYEE ||
                      isDerived ||
                      (value === Role.ADMIN && protectsAdmin)
                    }
                    aria-describedby={
                      isDerived && isJira
                        ? labelId
                        : value === Role.ADMIN && protectsAdmin
                          ? adminHelpId
                          : undefined
                    }
                  >
                    {ROLE_LABELS[value]}
                  </Checkbox>
                  {isDerived && isJira && <FromJiraLabel id={labelId} source={rolesSource} />}
                </Flex>
              );
            })}
          </Checkbox.Group>
        </FormField>
        {isKnowledgeManager && (
          <FormField<UpdateUserRolesRequest>
            name="spaceIds"
            label="Spaces"
            rules={[{ ...rules.required('Spaces'), type: 'array' }]}
          >
            <Select
              mode="multiple"
              onInputKeyDown={onMultiSelectKeyDown}
              virtual={false}
              optionFilterProp="label"
              options={options.data.spaces.map((space) => ({
                value: space.spaceId,
                label: space.name,
              }))}
            />
          </FormField>
        )}
        {isKnowledgeManager && !options.data.spaces.length && <EmptyState />}
        <Flex justify="end" gap="small" className={styles.actions}>
          <Button disabled={isBusy} onClick={() => form.resetFields()}>
            Cancel
          </Button>
          <Button
            type="primary"
            htmlType="submit"
            icon={flow.isPending ? <LoadingOutlined aria-hidden /> : undefined}
            aria-busy={flow.isPending}
            disabled={isBusy}
          >
            Save
          </Button>
        </Flex>
      </AppForm>
      {flow.step === 'handover' && (
        <HandOverResponsibilitiesModal
          userId={user.id}
          userName={user.fullName ?? user.email}
          isSubmitting={flow.isPending}
          scope={flow.handoverScope}
          onCancel={flow.cancelStep}
          onSubmit={flow.handover}
        />
      )}
    </Section>
  );
}

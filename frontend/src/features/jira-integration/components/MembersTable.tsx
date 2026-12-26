import { Button, Flex, Typography } from 'antd';
import { useState } from 'react';
import type { ProjectMemberResponse, ProjectRole, ProjectSummaryResponse } from '@/shared/api';
import { useSession } from '@/shared/auth';
import { formatDate } from '@/shared/lib';
import { cells, DataTable, type DataTableColumn } from '@/shared/ui';
import { AddMemberModal } from './AddMemberModal';
import { RemoveMemberConfirm } from './RemoveMemberConfirm';

const ROLE_LABELS: Record<ProjectRole, string> = {
  PROJECT_MANAGER: 'Project Manager',
  MEMBER: 'Member',
};

const COLUMNS: DataTableColumn<ProjectMemberResponse>[] = [
  { key: 'fullName', title: 'Full name', render: (_, row) => cells.text(row.fullName) },
  { key: 'email', title: 'Email', render: (_, row) => cells.text(row.email) },
  { key: 'role', title: 'Role', render: (_, row) => ROLE_LABELS[row.role] },
  { key: 'dateAdded', title: 'Added on', render: (_, row) => formatDate(row.dateAdded) },
];

type MembersTableProps = {
  project: ProjectSummaryResponse;
  members: readonly ProjectMemberResponse[];
};

/**
 * 3.2 Project Detail — Members tab: read-only and labelled "From Jira" while a Jira project role is mapped (AC-001.5,
 * AC-001.7), else with "Add member" and "Remove" (AC-023.16).
 */
export function MembersTable({ project, members }: MembersTableProps) {
  const { hasRole } = useSession();
  const [isAdding, setIsAdding] = useState(false);
  const [toRemove, setToRemove] = useState<ProjectMemberResponse | null>(null);
  const isAdmin = hasRole('ADMIN');
  const canChange = project.membersSource === 'T_SOLVE' && project.status === 'ACTIVE';

  const action: DataTableColumn<ProjectMemberResponse> = {
    key: 'action',
    title: 'Action',
    width: 120,
    render: (_, row) =>
      isAdmin || row.role === 'MEMBER' ? (
        <Button
          type="link"
          danger
          aria-label={`Remove ${row.fullName ?? row.email}`}
          onClick={() => setToRemove(row)}
        >
          Remove
        </Button>
      ) : null,
  };

  return (
    <Flex vertical gap="small">
      {project.membersSource === 'JIRA' && (
        <Typography.Text type="secondary">From Jira</Typography.Text>
      )}
      {canChange && (
        <Flex justify="end">
          <Button type="primary" onClick={() => setIsAdding(true)}>
            Add member
          </Button>
        </Flex>
      )}
      <DataTable
        label="Members"
        columns={canChange ? [...COLUMNS, action] : COLUMNS}
        rows={members}
        rowKey={(row) => row.userId}
      />
      {canChange && isAdding && (
        <AddMemberModal
          projectId={project.id}
          canAddManager={isAdmin}
          onClose={() => setIsAdding(false)}
        />
      )}
      {canChange && toRemove && (
        <RemoveMemberConfirm
          projectId={project.id}
          projectKey={project.jiraProjectKey}
          member={toRemove}
          onClose={() => setToRemove(null)}
        />
      )}
    </Flex>
  );
}

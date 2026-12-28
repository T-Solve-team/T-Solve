import { Button, Flex, Typography } from 'antd';
import { useState } from 'react';
import type { ProjectMemberResponse, ProjectRole, ProjectSummaryResponse } from '@/shared/api';
import { useSession } from '@/shared/auth';
import { formatDate } from '@/shared/lib';
import { DataTable, type DataTableColumn } from '@/shared/ui';
import { AddMemberModal } from './AddMemberModal';
import { RemoveMemberConfirm } from './RemoveMemberConfirm';
import styles from './MembersTable.module.css';

const ROLE_LABELS: Record<ProjectRole, string> = {
  PROJECT_MANAGER: 'Project Manager',
  MEMBER: 'Member',
};

const COLUMNS: DataTableColumn<ProjectMemberResponse>[] = [
  {
    key: 'fullName',
    title: 'Full name',
    width: 220,
    ellipsis: false,
    render: (_, row) => row.fullName,
  },
  { key: 'email', title: 'Email', width: 360, ellipsis: false, render: (_, row) => row.email },
  {
    key: 'role',
    title: 'Role',
    width: 140,
    ellipsis: false,
    render: (_, row) => ROLE_LABELS[row.role],
  },
  {
    key: 'dateAdded',
    title: 'Added on',
    width: 110,
    ellipsis: false,
    render: (_, row) => formatDate(row.dateAdded),
  },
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
    width: 100,
    ellipsis: false,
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
    <div className={styles.panel}>
      {(project.membersSource === 'JIRA' || canChange) && (
        <Flex className={styles.toolbar} wrap align="center" gap="small">
          {project.membersSource === 'JIRA' && (
            <Typography.Text type="secondary">From Jira</Typography.Text>
          )}
          {canChange && (
            <Button type="primary" className={styles.add} onClick={() => setIsAdding(true)}>
              Add member
            </Button>
          )}
        </Flex>
      )}
      <DataTable
        label="Members"
        columns={canChange ? [...COLUMNS, action] : COLUMNS}
        rows={members}
        rowKey={(row) => row.userId}
        scrollX={canChange ? 930 : 830}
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
    </div>
  );
}

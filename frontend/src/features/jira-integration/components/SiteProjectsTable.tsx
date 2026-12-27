import { Button, Flex, Typography } from 'antd';
import { useState } from 'react';
import type { MembersSource, SiteProjectRow } from '@/shared/api';
import { paths } from '@/shared/routing';
import {
  cells,
  DataTable,
  EmptyState,
  ErrorState,
  LoadingState,
  StatusTag,
  type DataTableColumn,
} from '@/shared/ui';
import { useSiteProjects } from '../hooks/useSiteProjects';
import { DeactivateConfirm } from './DeactivateConfirm';
import { waitingReasonText } from './waitingReasonText';

function renderState(row: SiteProjectRow, membersSource: MembersSource, isSyncing: boolean) {
  if (isSyncing) {
    return <Typography.Text type="secondary">Reading people from Jira…</Typography.Text>;
  }
  if (row.notInJira) {
    return <Typography.Text type="danger">Not in Jira</Typography.Text>;
  }
  if (row.state === 'NOT_IN_TSOLVE') {
    return <Typography.Text type="secondary">Not in T-Solve</Typography.Text>;
  }
  if (row.state === 'ACTIVE' || row.state === 'REMOVED') {
    return <StatusTag status={row.state} />;
  }
  const reason = waitingReasonText(row.waitingReason, membersSource);
  return (
    <Flex vertical>
      <Typography.Text type="warning">Waiting to complete</Typography.Text>
      {reason && <Typography.Text type="secondary">{reason}</Typography.Text>}
    </Flex>
  );
}

/**
 * 3.1 Jira Integration — Admin view of every Jira project on the Workspace's site
 * (STORY-013, STORY-014, STORY-016).
 */
export function SiteProjectsTable() {
  const { query, syncingKeys, activatingKey, isDeactivating, activate, deactivate } =
    useSiteProjects();
  const [toDeactivate, setToDeactivate] = useState<SiteProjectRow | null>(null);

  if (query.isPending) return <LoadingState />;
  if (query.isError) {
    return <ErrorState error={query.error} onRetry={() => void query.refetch()} />;
  }
  if (query.data.projects.length === 0) return <EmptyState />;

  const { membersSource } = query.data;
  const columns: DataTableColumn<SiteProjectRow>[] = [
    {
      key: 'jiraProjectKey',
      title: 'Key',
      width: 130,
      render: (_, row) =>
        row.projectId
          ? cells.link(paths.projectDetail(row.projectId), row.jiraProjectKey)
          : cells.text(row.jiraProjectKey),
    },
    { key: 'name', title: 'Name', width: 180, render: (_, row) => cells.text(row.name) },
    {
      key: 'categoryName',
      title: 'Category',
      width: 140,
      render: (_, row) => cells.text(row.categoryName),
    },
    {
      key: 'departmentName',
      title: 'Department',
      width: 140,
      render: (_, row) => cells.text(row.departmentName),
    },
    {
      key: 'projectManagers',
      title: 'Project Managers',
      width: 180,
      render: (_, row) => cells.text(row.projectManagers.join(', ')),
    },
    {
      key: 'state',
      title: 'State',
      ellipsis: false,
      render: (_, row) => renderState(row, membersSource, syncingKeys.includes(row.jiraProjectKey)),
    },
    {
      key: 'action',
      title: 'Action',
      width: 140,
      ellipsis: false,
      render: (_, row) => {
        if (syncingKeys.includes(row.jiraProjectKey)) return null;
        if (row.state === 'NOT_IN_TSOLVE' || row.state === 'REMOVED') {
          return (
            <Button
              type="link"
              loading={activatingKey === row.jiraProjectKey}
              disabled={activatingKey !== null}
              onClick={() => activate(row.jiraProjectKey)}
            >
              Activate
            </Button>
          );
        }
        if ((row.state === 'ACTIVE' || row.state === 'WAITING_TO_COMPLETE') && row.projectId) {
          return (
            <Button
              type="link"
              danger
              disabled={isDeactivating}
              onClick={() => setToDeactivate(row)}
            >
              Deactivate
            </Button>
          );
        }
        return null;
      },
    },
  ];

  return (
    <>
      <DataTable<SiteProjectRow>
        label="Jira site projects"
        columns={columns}
        rows={query.data.projects}
        rowKey={(row) => row.jiraProjectKey}
        scrollX={1080}
      />
      <DeactivateConfirm
        project={toDeactivate}
        isConfirming={isDeactivating}
        onConfirm={(project) => {
          if (!project.projectId) return;
          deactivate(project.projectId, () => setToDeactivate(null));
        }}
        onCancel={() => setToDeactivate(null)}
      />
    </>
  );
}

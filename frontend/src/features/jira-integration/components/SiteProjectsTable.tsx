import { Button, Typography } from 'antd';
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
import { WaitingState } from './WaitingState';
import { waitingReasonText } from './waitingReasonText';
import styles from './JiraTables.module.css';

function renderState(row: SiteProjectRow, membersSource: MembersSource, isSyncing: boolean) {
  if (isSyncing) {
    return <Typography.Text type="secondary">Reading people from Jira…</Typography.Text>;
  }
  if (row.notInJira) {
    return <StatusTag status="NOT_IN_JIRA" />;
  }
  if (row.state === 'WAITING_TO_COMPLETE') {
    return <WaitingState reason={waitingReasonText(row.waitingReason, membersSource)} />;
  }
  return <StatusTag status={row.state} />;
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
    return (
      <ErrorState
        sectionName="Jira site projects"
        error={query.error}
        onRetry={() => void query.refetch()}
      />
    );
  }
  if (query.data.projects.length === 0) return <EmptyState />;

  const { membersSource } = query.data;
  const columns: DataTableColumn<SiteProjectRow>[] = [
    {
      key: 'jiraProjectKey',
      title: 'Key',
      width: 96,
      ellipsis: false,
      render: (_, row) =>
        row.projectId
          ? cells.link(paths.projectDetail(row.projectId), row.jiraProjectKey)
          : row.jiraProjectKey,
    },
    {
      key: 'name',
      title: 'Name',
      width: 170,
      ellipsis: false,
      className: styles.wide,
      render: (_, row) => row.name,
    },
    {
      key: 'categoryName',
      title: 'Category',
      width: 106,
      ellipsis: false,
      render: (_, row) => row.categoryName,
    },
    {
      key: 'departmentName',
      title: 'Department',
      width: 116,
      ellipsis: false,
      render: (_, row) => row.departmentName,
    },
    {
      key: 'projectManagers',
      title: 'Project Managers',
      width: 150,
      ellipsis: false,
      className: styles.wide,
      render: (_, row) => row.projectManagers.join(', '),
    },
    {
      key: 'state',
      title: 'State',
      ellipsis: false,
      className: styles.wide,
      render: (_, row) => renderState(row, membersSource, syncingKeys.includes(row.jiraProjectKey)),
    },
    {
      key: 'action',
      title: 'Action',
      width: 140,
      ellipsis: false,
      className: styles.wide,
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
        scrollX={960}
        stacked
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

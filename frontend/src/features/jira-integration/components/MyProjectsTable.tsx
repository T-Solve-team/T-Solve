import { Flex, Typography } from 'antd';
import type { MyProjectRow } from '@/shared/api';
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
import { useProjects } from '../hooks/useProjects';
import { waitingReasonText } from './waitingReasonText';

function renderState(row: MyProjectRow) {
  if (row.state === 'ACTIVE' || row.state === 'REMOVED') {
    return <StatusTag status={row.state} />;
  }
  const reason = waitingReasonText(row.waitingReason);
  return (
    <Flex vertical>
      <Typography.Text type="warning">Waiting to complete</Typography.Text>
      {reason && <Typography.Text type="secondary">{reason}</Typography.Text>}
    </Flex>
  );
}

const COLUMNS: DataTableColumn<MyProjectRow>[] = [
  {
    key: 'rowNumber',
    title: 'No.',
    width: 64,
    ellipsis: false,
    render: (_, _row, index) => index + 1,
  },
  {
    key: 'jiraProjectKey',
    title: 'Jira project key',
    width: 160,
    render: (_, row) => cells.link(paths.projectDetail(row.projectId), row.jiraProjectKey),
  },
  {
    key: 'departmentName',
    title: 'Department',
    width: 160,
    render: (_, row) => cells.text(row.departmentName),
  },
  {
    key: 'projectManagers',
    title: 'Project Managers',
    width: 200,
    render: (_, row) => cells.text(row.projectManagers.join(', ')),
  },
  {
    key: 'resolverCount',
    title: 'Resolvers',
    width: 110,
    render: (_, row) => row.resolverCount,
  },
  {
    key: 'state',
    title: 'State',
    ellipsis: false,
    render: (_, row) => renderState(row),
  },
];

/** 3.1 Jira Integration — Project Manager view listing the Projects they manage (AC-017.3). */
export function MyProjectsTable() {
  const projects = useProjects();

  if (projects.isPending) return <LoadingState />;
  if (projects.isError) {
    return <ErrorState error={projects.error} onRetry={() => void projects.refetch()} />;
  }
  if (projects.data.length === 0) return <EmptyState />;

  return (
    <DataTable<MyProjectRow>
      label="My Projects"
      columns={COLUMNS}
      rows={projects.data}
      rowKey={(row) => row.projectId}
    />
  );
}

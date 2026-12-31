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
import { WaitingState } from './WaitingState';
import { waitingReasonText } from './waitingReasonText';
import styles from './JiraTables.module.css';

function renderState(row: MyProjectRow) {
  if (row.state === 'ACTIVE' || row.state === 'REMOVED') {
    return <StatusTag status={row.state} />;
  }
  return <WaitingState reason={waitingReasonText(row.waitingReason)} />;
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
    width: 150,
    ellipsis: false,
    render: (_, row) => cells.link(paths.projectDetail(row.projectId), row.jiraProjectKey),
  },
  {
    key: 'departmentName',
    title: 'Department',
    width: 150,
    ellipsis: false,
    render: (_, row) => row.departmentName,
  },
  {
    key: 'projectManagers',
    title: 'Project Managers',
    width: 200,
    ellipsis: false,
    className: styles.wide,
    render: (_, row) => row.projectManagers.join(', '),
  },
  {
    key: 'resolverCount',
    title: 'Resolvers',
    width: 100,
    ellipsis: false,
    render: (_, row) => row.resolverCount,
  },
  {
    key: 'state',
    title: 'State',
    ellipsis: false,
    className: styles.wide,
    render: (_, row) => renderState(row),
  },
];

/** 3.1 Jira Integration — Project Manager view listing the Projects they manage (AC-017.3). */
export function MyProjectsTable() {
  const projects = useProjects();

  if (projects.isPending) return <LoadingState />;
  if (projects.isError) {
    return (
      <ErrorState
        sectionName="My Projects"
        error={projects.error}
        onRetry={() => void projects.refetch()}
      />
    );
  }
  if (projects.data.length === 0) return <EmptyState />;

  return (
    <DataTable<MyProjectRow>
      label="My Projects"
      columns={COLUMNS}
      rows={projects.data}
      rowKey={(row) => row.projectId}
      stacked
    />
  );
}

import type { WorkspaceLoadRow } from '@/shared/api';
import type { TableSort } from '@/shared/lib';
import { cells, DataTable, type DataTableColumn } from '@/shared/ui';
import { figure, percent, storage } from '../hooks/workspace-load';
import { HealthFlags } from './HealthFlag';

const STATUS = { ACTIVE: 'Active', SUSPENDED: 'Suspended' } as const;

function lastSync(row: WorkspaceLoadRow): string {
  if (row.lastSyncAt === null) return figure(null);
  return `${cells.dateTime(row.lastSyncAt)} · ${row.lastSyncResult === 'FAILED' ? 'Failed' : 'Succeeded'}`;
}

/** Sortable on the server by the row field name (AC-007.5). */
const COLUMNS: DataTableColumn<WorkspaceLoadRow>[] = [
  {
    key: 'companyName',
    title: 'Workspace',
    width: 280,
    sortable: true,
    render: (_, row) => cells.text(`${row.companyName} · ${row.siteName} · ${row.googleDomain}`),
  },
  {
    key: 'flags',
    title: 'Health',
    width: 140,
    render: (_, row) => <HealthFlags flags={row.flags} />,
  },
  {
    key: 'status',
    title: 'Status',
    width: 110,
    sortable: true,
    render: (_, row) => STATUS[row.status],
  },
  {
    key: 'users',
    title: 'Users',
    width: 90,
    sortable: true,
    render: (_, row) => figure(row.users),
  },
  {
    key: 'requestsPerMinute',
    title: 'Requests / min',
    width: 130,
    sortable: true,
    render: (_, row) => figure(row.requestsPerMinute),
  },
  {
    key: 'errorRate',
    title: 'Error rate',
    width: 110,
    sortable: true,
    render: (_, row) => figure(row.errorRate, percent),
  },
  {
    key: 'activeUsers24h',
    title: 'Active users 24 h',
    width: 140,
    sortable: true,
    render: (_, row) => figure(row.activeUsers24h),
  },
  {
    key: 'jobsWaiting',
    title: 'Jobs waiting',
    width: 120,
    sortable: true,
    render: (_, row) => figure(row.jobsWaiting),
  },
  {
    key: 'jobsFailed24h',
    title: 'Jobs failed 24 h',
    width: 130,
    sortable: true,
    render: (_, row) => figure(row.jobsFailed24h),
  },
  {
    key: 'aiCallsToday',
    title: 'AI calls today',
    width: 120,
    sortable: true,
    render: (_, row) => figure(row.aiCallsToday),
  },
  {
    key: 'storageBytes',
    title: 'Storage',
    width: 110,
    sortable: true,
    render: (_, row) => figure(row.storageBytes, storage),
  },
  {
    key: 'lastSyncAt',
    title: 'Last Jira sync',
    width: 210,
    sortable: true,
    render: (_, row) => lastSync(row),
  },
  {
    key: 'grafanaUrl',
    title: 'Grafana',
    width: 100,
    render: (_, row) =>
      row.grafanaUrl && (
        <a href={row.grafanaUrl} target="_blank" rel="noreferrer">
          Open
        </a>
      ),
  },
];

type WorkspaceTableProps = {
  rows: readonly WorkspaceLoadRow[] | undefined;
  loading: boolean;
  sort: TableSort | null;
  onSortChange: (sort: TableSort | null) => void;
};

/** Every Workspace with its load and health (STORY-007); not paged. */
export function WorkspaceTable({ rows, loading, sort, onSortChange }: WorkspaceTableProps) {
  return (
    <DataTable<WorkspaceLoadRow>
      label="Workspaces"
      columns={COLUMNS}
      rows={rows}
      rowKey={(row) => row.workspaceId}
      loading={loading}
      sort={sort}
      onSortChange={onSortChange}
      scrollX={1890}
    />
  );
}

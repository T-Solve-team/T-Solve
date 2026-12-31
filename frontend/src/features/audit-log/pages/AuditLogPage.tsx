/** 9.2 Audit Log — SRS III.9.2 */
import { Flex, Tooltip } from 'antd';
import type { AuditEntry } from '@/shared/api';
import { useListSearchParams } from '@/shared/routing';
import { cells, DataTable, LoadingState, type DataTableColumn } from '@/shared/ui';
import { AuditLogToolbar } from '../components/AuditLogToolbar';
import { ACTION_LABELS, dateRange, isAuditAction } from '../hooks/audit-filters';
import { useAuditLog } from '../hooks/useAuditLog';
import styles from './AuditLogPage.module.css';

const SHORT_ID_LENGTH = 8;
const TARGET_LABELS = new Map([
  ['TICKET', 'Ticket'],
  ['USER', 'User'],
  ['PROJECT', 'Project'],
  ['DEPARTMENT', 'Department'],
  ['WIKI_SPACE', 'Space'],
  ['WIKI_FOLDER', 'Folder'],
  ['WIKI_DOCUMENT', 'Wiki document'],
  ['WORKSPACE', 'Workspace'],
  ['JIRA_MAPPING', 'Jira mapping'],
  ['chat_session', 'Conversation'],
]);

function target({ resourceType, resourceId, resourceName }: AuditEntry) {
  const type = TARGET_LABELS.get(resourceType) ?? resourceType;
  if (!resourceId) return type;
  const text = `${type} · ${resourceName ?? resourceId.slice(0, SHORT_ID_LENGTH)}`;
  if (resourceName === null && resourceId.length <= SHORT_ID_LENGTH) return text;
  return (
    <Tooltip title={resourceId} trigger={['hover', 'focus']}>
      <span tabIndex={0}>{text}</span>
    </Tooltip>
  );
}

// The widths fit the content area at 1366 px, so that the Summary is not cut off (BUG-734).
const COLUMNS: DataTableColumn<AuditEntry>[] = [
  {
    key: 'createdAt',
    title: 'Date and time',
    width: 160,
    sortable: true,
    render: (_, entry) => cells.dateTime(entry.createdAt),
  },
  { key: 'actor', title: 'Actor', width: 250, render: (_, entry) => cells.text(entry.actor) },
  {
    key: 'action',
    title: 'Action',
    width: 180,
    ellipsis: false,
    className: styles.wrap,
    render: (_, entry) => ACTION_LABELS[entry.action],
  },
  {
    key: 'target',
    title: 'Target',
    width: 180,
    ellipsis: false,
    className: styles.wrap,
    render: (_, entry) => target(entry),
  },
  {
    key: 'summary',
    title: 'Summary',
    width: 280,
    ellipsis: false,
    className: styles.wrap,
    render: (_, entry) => entry.summary,
  },
];
const TABLE_WIDTH = 160 + 250 + 180 + 180 + 280;

export function AuditLogPage() {
  const list = useListSearchParams({ field: 'createdAt', order: 'desc' });
  const range = dateRange(list.getFilter('from'), list.getFilter('to'));
  const action = list.getFilter('action');
  const audit = useAuditLog(
    {
      actor: list.getFilter('actor')?.trim() || undefined,
      action: isAuditAction(action) ? action : undefined,
      from: range.from,
      to: range.to,
      ...list.apiPaging,
      sort: [`createdAt,${list.sort.order}`],
    },
    range.valid,
  );

  return (
    <Flex vertical className={styles.frame}>
      <AuditLogToolbar />
      {range.valid &&
        (audit.isPending ? (
          <LoadingState />
        ) : (
          <DataTable<AuditEntry>
            label="Audit log"
            columns={COLUMNS}
            rows={audit.data?.content}
            rowKey={(entry) => entry.id}
            loading={audit.isFetching}
            error={audit.isError ? audit.error : null}
            onRetry={() => void audit.refetch()}
            pagination={{
              page: list.page,
              total: audit.data?.page.totalElements ?? 0,
              onChange: list.setPage,
            }}
            sort={{ field: 'createdAt', order: list.sort.order }}
            onSortChange={(next) => list.setSort(next ?? { field: 'createdAt', order: 'asc' })}
            scrollX={TABLE_WIDTH}
          />
        ))}
    </Flex>
  );
}

export default AuditLogPage;

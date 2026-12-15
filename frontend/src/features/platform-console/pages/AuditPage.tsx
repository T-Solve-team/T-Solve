/** Operator Audit of the Platform Console (STORY-010). */
import { Flex, Typography } from 'antd';
import type { OperatorAuditEntry } from '@/shared/api';
import { PAGE_SIZE } from '@/shared/lib';
import { useListSearchParams } from '@/shared/routing';
import { cells, DataTable, LoadingState, type DataTableColumn } from '@/shared/ui';
import { OperatorAuditToolbar } from '../components/OperatorAuditToolbar';
import { actionLabel, auditRange } from '../hooks/audit-filters';
import { useOperatorAudit } from '../hooks/useOperatorAudit';

/** Company · site, and for a Sign-up its masked email (only Sign-ups carry one). */
function target(entry: OperatorAuditEntry): string {
  return [entry.companyName, entry.siteName, entry.signupEmailMasked].filter(Boolean).join(' · ');
}

/** Reason code · note; "(not shared)" when the Operator withheld the reason from the company. */
function reason(entry: OperatorAuditEntry): string {
  const text = [entry.reasonCode, entry.note].filter(Boolean).join(' · ');
  return entry.shareReason === false ? `${text} (not shared)` : text;
}

const COLUMNS: DataTableColumn<OperatorAuditEntry>[] = [
  { key: 'at', title: 'Date and time', width: 170, render: (_, e) => cells.dateTime(e.at) },
  { key: 'actor', title: 'Operator', width: 240, render: (_, e) => cells.text(e.actor) },
  {
    key: 'action',
    title: 'Action',
    width: 200,
    render: (_, e) => cells.text(actionLabel(e.action)),
  },
  { key: 'target', title: 'Target', width: 280, render: (_, e) => cells.text(target(e)) },
  { key: 'reason', title: 'Reason or note', width: 240, render: (_, e) => cells.text(reason(e)) },
  {
    key: 'result',
    title: 'Result',
    width: 220,
    render: (_, e) => cells.text([e.result, e.detail].filter(Boolean).join(' · ')),
  },
];

export function AuditPage() {
  const list = useListSearchParams({ field: 'at', order: 'desc' });
  const range = auditRange(list.getFilter('from'), list.getFilter('to'));
  const workspaceId = list.getFilter('workspaceId') || undefined;
  const audit = useOperatorAudit(
    {
      action: list.getFilter('action')?.trim() || undefined,
      actor: list.getFilter('actor')?.trim() || undefined,
      workspaceId,
      signupId: workspaceId ? undefined : list.getFilter('signupId') || undefined,
      from: range.from,
      to: range.to,
      page: list.page - 1,
      size: PAGE_SIZE,
    },
    range.valid,
  );

  return (
    <Flex vertical gap="large">
      <Typography.Title level={1}>Operator Audit</Typography.Title>
      <OperatorAuditToolbar />
      {range.valid &&
        (audit.isPending ? (
          <LoadingState />
        ) : (
          <DataTable<OperatorAuditEntry>
            label="Operator Audit"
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
            scrollX={1350}
          />
        ))}
    </Flex>
  );
}

export default AuditPage;

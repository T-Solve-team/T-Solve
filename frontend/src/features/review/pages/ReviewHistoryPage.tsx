/** 7.4 Review History — read-only decisions of managed Projects. */
import { Button, DatePicker, Flex, Select, Typography } from 'antd';
import dayjs from 'dayjs';
import { useSearchParams } from 'react-router';
import type { ReviewHistoryItem } from '@/shared/api';
import { useSession } from '@/shared/auth';
import { msg } from '@/shared/messages';
import { paths, useListSearchParams } from '@/shared/routing';
import { cells, DataTable, LoadingState, type DataTableColumn } from '@/shared/ui';
import { DECISION_LABELS, historyDateRange, isReviewDecision } from '../hooks/history-filters';
import { useReviewHistory } from '../hooks/useReviewHistory';
import toolbarStyles from '../components/ReviewQueueToolbar.module.css';
import pageStyles from './ReviewPage.module.css';

const COLUMNS: DataTableColumn<ReviewHistoryItem>[] = [
  {
    key: 'timestamp',
    title: 'Date',
    width: 150,
    sortable: true,
    render: (_, entry) => cells.dateTime(entry.timestamp),
  },
  {
    key: 'title',
    title: 'Title',
    width: 190,
    ellipsis: false,
    className: pageStyles.title,
    render: (_, entry) => cells.link(paths.ticketDetail(entry.ticketId), entry.title),
  },
  {
    key: 'project',
    title: 'Project',
    width: 110,
    render: (_, entry) => cells.text(entry.project.name),
  },
  {
    key: 'decision',
    title: 'Decision',
    width: 150,
    render: (_, entry) => DECISION_LABELS[entry.decision],
  },
  {
    key: 'actorName',
    title: 'Project Manager',
    width: 130,
    render: (_, entry) => cells.text(entry.actorName),
  },
  {
    key: 'authorName',
    title: 'Author',
    width: 130,
    render: (_, entry) => cells.text(entry.authorName),
  },
  {
    key: 'content',
    title: 'Reason / comment',
    width: 140,
    render: (_, entry) => cells.text(entry.reason ?? entry.comment),
  },
];
export function ReviewHistoryPage() {
  const [params, setParams] = useSearchParams();
  const list = useListSearchParams({ field: 'timestamp', order: 'desc' });
  const { session } = useSession();
  const departmentId = params.get('departmentId');
  const rawDecision = params.get('decision');
  const decision = isReviewDecision(rawDecision) ? rawDecision : undefined;
  const dateFrom = params.get('dateFrom');
  const dateTo = params.get('dateTo');
  const range = historyDateRange(dateFrom, dateTo);
  const filtersValid =
    (rawDecision === null || decision !== undefined) &&
    (departmentId === null ||
      /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(departmentId));
  const history = useReviewHistory(
    {
      departmentId: departmentId ?? undefined,
      decision,
      dateFrom: dateFrom ?? undefined,
      dateTo: dateTo ?? undefined,
      ...list.apiPaging,
    },
    range.valid && filtersValid,
  );
  function setDates(from: string | null, to: string | null) {
    setParams((current) => {
      const next = new URLSearchParams(current);
      next.delete('page');
      for (const [name, value] of Object.entries({ dateFrom: from, dateTo: to })) {
        if (value) next.set(name, value);
        else next.delete(name);
      }
      return next;
    });
  }
  return (
    <Flex vertical>
      <Flex className={toolbarStyles.toolbar} align="center" gap="middle" wrap>
        <Flex align="center" gap="small">
          <label htmlFor="history-department">Department</label>
          <Select
            id="history-department"
            className={toolbarStyles.department}
            virtual={false}
            value={departmentId ?? ''}
            options={[
              { value: '', label: 'All Departments' },
              ...(session?.departments ?? []).map((d) => ({
                value: d.departmentId,
                label: d.name,
              })),
            ]}
            onChange={(value) => list.setFilter('departmentId', value || null)}
          />
        </Flex>
        <Flex align="center" gap="small">
          <label htmlFor="history-decision">Decision</label>
          <Select
            id="history-decision"
            className={toolbarStyles.decision}
            virtual={false}
            value={rawDecision ?? ''}
            options={[
              { value: '', label: 'All decisions' },
              ...Object.entries(DECISION_LABELS).map(([value, label]) => ({ value, label })),
            ]}
            onChange={(value) => list.setFilter('decision', value || null)}
          />
        </Flex>
        <Flex align="center" gap="small" wrap>
          <label htmlFor="history-from">Date range</label>
          <DatePicker.RangePicker
            id={{ start: 'history-from', end: 'history-to' }}
            format="DD/MM/YYYY"
            placeholder={['From date', 'To date']}
            value={range.valid && dateFrom && dateTo ? [dayjs(dateFrom), dayjs(dateTo)] : null}
            status={range.valid ? undefined : 'error'}
            aria-describedby={!range.valid ? 'history-date-error' : undefined}
            onChange={(dates) =>
              setDates(
                dates?.[0]?.format('YYYY-MM-DD') ?? null,
                dates?.[1]?.format('YYYY-MM-DD') ?? null,
              )
            }
          />
        </Flex>
        {!range.valid && <Button onClick={() => setDates(null, null)}>Clear date range</Button>}
      </Flex>
      {!range.valid ? (
        <Typography.Text
          id="history-date-error"
          className={pageStyles.filterError}
          role="alert"
          type="danger"
        >
          {msg('MSG39')}
        </Typography.Text>
      ) : !filtersValid ? (
        <Typography.Text className={pageStyles.filterError} role="alert" type="danger">
          {msg('MSG06')}
        </Typography.Text>
      ) : history.isPending ? (
        <LoadingState />
      ) : (
        <DataTable<ReviewHistoryItem>
          label="Review History"
          columns={COLUMNS}
          rows={history.data?.content}
          rowKey={(entry) => entry.decisionId}
          loading={history.isFetching}
          error={history.isError ? history.error : null}
          onRetry={() => void history.refetch()}
          pagination={{
            page: list.page,
            total: history.data?.page.totalElements ?? 0,
            onChange: list.setPage,
          }}
          sort={list.sort}
          onSortChange={(sort) => list.setSort(sort ?? { field: 'timestamp', order: 'asc' })}
          scrollX={1000}
        />
      )}
    </Flex>
  );
}
export default ReviewHistoryPage;

import { Table, type TableColumnType, type TableProps } from 'antd';
import {
  cloneElement,
  isValidElement,
  type HTMLAttributes,
  type Key,
  type ReactElement,
  type ReactNode,
} from 'react';
import type { ApiError } from '@/shared/api';
import { PAGE_SIZE, type TableSort } from '@/shared/lib';
import type { MsgCode, MsgParams } from '@/shared/messages';
import { EmptyState, ErrorState, LoadingState } from '../States';
import styles from './DataTable.module.css';
import { formatTotal } from './formatTotal';

/** An antd column with a required `key`; `sortable` columns sort on the server by that key. */
export type DataTableColumn<T> = Omit<TableColumnType<T>, 'key' | 'sorter' | 'sortOrder'> & {
  key: string;
  sortable?: boolean;
};

type DataTableProps<T> = {
  /** Accessible name of the table (screen readers, tests). */
  label: string;
  columns: DataTableColumn<T>[];
  rows: readonly T[] | undefined;
  rowKey: (row: T) => Key;
  /** First load only — background refetches keep showing the rows (guideline 06 §5). */
  loading?: boolean;
  /** The failed query's error: the table is replaced by ErrorState. */
  error?: ApiError | null;
  onRetry?: () => void;
  /** Empty message of this screen (SRS); default MSG04. */
  emptyCode?: MsgCode;
  emptyParams?: MsgParams;
  /** What is empty, in words, and the next step (see EmptyState). */
  emptyText?: string;
  emptyAction?: ReactNode;
  /** Server-side paging, 20 rows per page; `page` counts from 1 like the UI. */
  pagination?: { page: number; total: number; onChange: (page: number) => void };
  sort?: TableSort | null;
  onSortChange?: (sort: TableSort | null) => void;
  rowSelection?: TableProps<T>['rowSelection'];
  /** Total width of the columns: wider than the screen → the table scrolls sideways (min 1366 px). */
  scrollX?: number;
  /** Phones: each row stacks with its column names instead of scrolling sideways. Not for `rowSelection`. */
  stacked?: boolean;
};

const ARROW_NAMES: Record<string, string> = { prev: 'Previous page', next: 'Next page' };

/** antd's two pager arrows are icons only: screen readers need their names. */
function namePagerArrows(_page: number, type: string, element: ReactNode): ReactNode {
  const name = ARROW_NAMES[type];
  if (!name || !isValidElement(element)) return element;
  return cloneElement(element as ReactElement<{ 'aria-label'?: string }>, { 'aria-label': name });
}

/**
 * Figma "Web/Table" (Header Cell, Cell) + "Web/Pagination" (guideline 07 §3). Loading, error and empty
 * states are built in; paging and sorting are controlled by the page (values live in the URL).
 */
export function DataTable<T extends object>({
  label,
  columns,
  rows,
  rowKey,
  loading = false,
  error,
  onRetry,
  emptyCode = 'MSG04',
  emptyParams,
  emptyText,
  emptyAction,
  pagination,
  sort,
  onSortChange,
  rowSelection,
  scrollX,
  stacked = false,
}: DataTableProps<T>) {
  if (error) {
    return (
      <div className={styles.failed}>
        <ErrorState sectionName={label} error={error} onRetry={onRetry} />
      </div>
    );
  }

  const antColumns: TableProps<T>['columns'] = columns.map(({ sortable, ...column }, index) => ({
    ellipsis: true, // Figma cells are one line, cut with "…"
    ...column,
    sorter: sortable ? true : undefined,
    sortOrder:
      sortable && sort?.field === column.key ? (sort.order === 'asc' ? 'ascend' : 'descend') : null,
    // What the stacked CSS reads: the label of each value (the first column heads its row), the sort headers.
    ...(stacked && {
      onCell: () =>
        ({
          'data-label': index > 0 && typeof column.title === 'string' ? column.title : undefined,
        }) as HTMLAttributes<HTMLElement>,
      onHeaderCell: () =>
        ({ 'data-sortable': sortable || undefined }) as HTMLAttributes<HTMLElement>,
    }),
  }));

  const handleChange: TableProps<T>['onChange'] = (_pagination, _filters, sorter, extra) => {
    if (extra.action !== 'sort' || !onSortChange) return;
    const single = Array.isArray(sorter) ? sorter[0] : sorter;
    const columnKey = single?.columnKey;
    const order = single?.order;
    onSortChange(
      order && typeof columnKey === 'string'
        ? { field: columnKey, order: order === 'ascend' ? 'asc' : 'desc' }
        : null,
    );
  };

  // With no rows yet the table says it is loading, never that nothing was found (BUG-801).
  const isLoadingNoRows = loading && rows === undefined;

  return (
    <Table<T>
      aria-label={label}
      className={stacked ? `${styles.table} ${styles.stacked}` : styles.table}
      classNames={{
        content: styles.rows,
        header: { row: styles.row, cell: styles.headerCell },
        body: { row: styles.row, cell: styles.cell },
      }}
      columns={antColumns}
      dataSource={rows ? [...rows] : []}
      rowKey={rowKey}
      loading={loading && !isLoadingNoRows}
      rowSelection={rowSelection}
      onChange={handleChange}
      tableLayout="fixed"
      scroll={scrollX ? { x: scrollX } : undefined}
      locale={{
        emptyText: isLoadingNoRows ? (
          <LoadingState />
        ) : (
          <EmptyState code={emptyCode} params={emptyParams} text={emptyText} action={emptyAction} />
        ),
      }}
      showSorterTooltip={false}
      pagination={
        pagination
          ? {
              current: pagination.page,
              pageSize: PAGE_SIZE,
              total: pagination.total,
              onChange: pagination.onChange,
              showSizeChanger: false,
              showTotal: formatTotal,
              itemRender: namePagerArrows,
            }
          : false
      }
    />
  );
}

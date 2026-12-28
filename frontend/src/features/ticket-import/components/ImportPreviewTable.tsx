import { Button, Flex, Typography } from 'antd';
import { useState } from 'react';
import type { ImportPreviewRowSummary } from '@/shared/api';
import { formatDate, PAGE_SIZE } from '@/shared/lib';
import { cells, DataTable, type DataTableColumn } from '@/shared/ui';
import { useImportPreviewRows } from '../hooks/useImportPreview';
import { errorText, SECTIONS } from '../lib/import-row';
import { AiFillTags } from './AiFillTags';
import styles from './ImportPreviewTable.module.css';

function columns(
  isJira: boolean,
  onPreview: (row: ImportPreviewRowSummary) => void,
): DataTableColumn<ImportPreviewRowSummary>[] {
  return [
    {
      key: 'ticketId',
      title: 'Ticket ID',
      width: 110,
      render: (_, row) => cells.text(row.ticketId),
    },
    {
      key: 'title',
      title: 'Title',
      width: 190,
      ellipsis: false,
      // The title opens the preview: the one way into a row (AC-009.4).
      render: (_, row) => (
        <Button
          type="link"
          className={styles.title}
          aria-label={`Preview ${row.title ?? `row ${row.rowNo}`}`}
          onClick={() => onPreview(row)}
        >
          {row.title || 'Preview'}
        </Button>
      ),
    },
    { key: 'author', title: 'Author', width: 110, render: (_, row) => cells.text(row.author) },
    {
      key: 'resolvedDate',
      title: 'Resolved',
      width: 110,
      // Show a CSV value as written in the file.
      render: (_, row) => cells.text(isJira ? formatDate(row.resolvedDate) : row.resolvedDate),
    },
    {
      key: 'solution',
      title: 'Solution',
      width: 240,
      ellipsis: false,
      render: (_, row) => (
        <Flex vertical>
          {SECTIONS.map(([label, field]) => {
            const text = row[field];
            return text ? (
              <Typography.Text key={field} ellipsis={{ tooltip: text }}>
                <Typography.Text type="secondary">{label}: </Typography.Text>
                {text}
              </Typography.Text>
            ) : null;
          })}
        </Flex>
      ),
    },
    {
      key: 'status',
      title: 'Result',
      width: 190,
      ellipsis: false,
      render: (_, row) => (
        <Flex vertical align="start" gap="small">
          {cells.tag(row.status)}
          <AiFillTags row={row} />
          {row.errors.map((error, i) => (
            <Typography.Text key={i} type="danger">
              {errorText(error)}
            </Typography.Text>
          ))}
        </Flex>
      ),
    },
  ];
}

type ImportPreviewTableProps = {
  previewId: number;
  /** A Jira import has no file, so its dates are shown as dd/MM/yyyy. */
  isJira: boolean;
  /** The rows are read again while AI fill drafts them (AC-019.2). */
  isAiFillRunning: boolean;
  /** Row numbers of the selected rows, on every page. */
  selectedRowNos: number[];
  onSelectionChange: (rows: ImportPreviewRowSummary[]) => void;
  /** Opens the Import Ticket Preview popup of the row (AC-009.4, AC-015.2). */
  onPreview: (row: ImportPreviewRowSummary) => void;
};

/** The rows of 5.2 Import Preview (AC-009.2), 20 per page; Removed rows cannot be selected. */
export function ImportPreviewTable({
  previewId,
  isJira,
  isAiFillRunning,
  selectedRowNos,
  onSelectionChange,
  onPreview,
}: ImportPreviewTableProps) {
  // Local: the page is reached only from Upload and its address carries only the preview id (D11).
  const [page, setPage] = useState(1);
  const rows = useImportPreviewRows(previewId, page, isAiFillRunning);
  // Apply & publish takes a row out of the preview: a last page left empty steps back (BUG-352).
  const total = rows.data?.page.totalElements;
  const lastPage = Math.max(1, Math.ceil((total ?? 0) / PAGE_SIZE));
  if (total !== undefined && page > lastPage) setPage(lastPage);

  return (
    <div className={styles.rows}>
      <DataTable<ImportPreviewRowSummary>
        label="Import rows"
        columns={columns(isJira, onPreview)}
        rows={rows.data?.content}
        rowKey={(row) => row.rowNo}
        loading={rows.isPending}
        error={rows.error}
        onRetry={() => void rows.refetch()}
        pagination={{ page, total: rows.data?.page.totalElements ?? 0, onChange: setPage }}
        rowSelection={{
          selectedRowKeys: selectedRowNos,
          preserveSelectedRowKeys: true,
          columnWidth: 48,
          onChange: (_, selectedRows) => onSelectionChange(selectedRows),
          getCheckboxProps: (row) => ({
            'aria-label': `Select row ${row.rowNo}`,
            disabled: row.status === 'REMOVED',
          }),
        }}
        scrollX={998}
      />
    </div>
  );
}

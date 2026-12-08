/** Needs update tab — STORY-018 (AC-018.8–AC-018.10). */
import { Button, Flex, Select, Typography } from 'antd';
import { useRef, useState } from 'react';
import { useSearchParams } from 'react-router';
import { useSession } from '@/shared/auth';
import { useListSearchParams } from '@/shared/routing';
import { ConfirmDialog } from '@/shared/ui';
import { AssignUpdateModal } from '../components/AssignUpdateModal';
import { NeedsUpdateTable } from '../components/NeedsUpdateTable';
import toolbarStyles from '../components/ReviewQueueToolbar.module.css';
import { StillRightModal } from '../components/StillRightModal';
import { useWithdrawNeedsUpdateAction } from '../hooks/useNeedsUpdateActions';
import { useNeedsUpdateTickets } from '../hooks/useNeedsUpdateTickets';
import { MAX_REVIEW_SELECTION } from '../review-limits';
import styles from './ReviewQueuePage.module.css';

type OpenDialog = 'assign' | 'stillRight' | 'withdraw' | null;

const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

function toDepartmentId(value: string | null): string | undefined {
  return value && UUID_PATTERN.test(value) ? value : undefined;
}

export function NeedsUpdateTab() {
  const [params] = useSearchParams();
  const departmentId = toDepartmentId(params.get('departmentId'));
  return <NeedsUpdateContent key={departmentId ?? 'all'} departmentId={departmentId} />;
}

function NeedsUpdateContent({ departmentId }: { departmentId: string | undefined }) {
  const { session } = useSession();
  const list = useListSearchParams({ field: 'enteredAt', order: 'asc' });
  const query = useNeedsUpdateTickets({ departmentId, ...list.apiPaging });
  const withdraw = useWithdrawNeedsUpdateAction();

  const [selectedIds, setSelectedIds] = useState<string[]>([]);
  const [openDialog, setOpenDialog] = useState<OpenDialog>(null);
  const submitting = useRef(false);

  const hasValidSelection = selectedIds.length > 0 && selectedIds.length <= MAX_REVIEW_SELECTION;
  const isBusy = withdraw.isPending || openDialog !== null || query.isError;
  const selectedTicketId = selectedIds.length === 1 ? (selectedIds[0] ?? null) : null;

  function finishAction() {
    setOpenDialog(null);
    setSelectedIds([]);
  }

  function handleDepartmentChange(value: string) {
    list.setFilter('departmentId', value === 'ALL' ? null : value);
    setSelectedIds([]);
  }

  function runWithdraw() {
    if (!hasValidSelection || submitting.current) return;
    submitting.current = true;
    withdraw.mutate(
      { data: { ticketIds: selectedIds } },
      {
        onSuccess: finishAction,
        onError: () => setOpenDialog(null),
        onSettled: () => {
          submitting.current = false;
        },
      },
    );
  }

  return (
    <Flex vertical gap="large">
      <Flex justify="space-between" align="center" gap="middle" wrap>
        <Flex align="center" gap="middle" wrap>
          <Flex align="center" gap="small">
            <Typography.Text>Department</Typography.Text>
            <Select
              className={toolbarStyles.department}
              aria-label="Department"
              virtual={false}
              value={departmentId ?? 'ALL'}
              options={[
                { value: 'ALL', label: 'All Departments' },
                ...(session?.departments ?? []).map((d) => ({
                  value: d.departmentId,
                  label: d.name,
                })),
              ]}
              onChange={handleDepartmentChange}
            />
          </Flex>
          <Typography.Text role="status" aria-live="polite" type="secondary">
            {selectedIds.length} selected
            {selectedIds.length > MAX_REVIEW_SELECTION ? ` / ${MAX_REVIEW_SELECTION} maximum` : ''}
          </Typography.Text>
        </Flex>
        <Flex gap="middle" wrap>
          <Button
            disabled={selectedTicketId === null || isBusy}
            onClick={() => setOpenDialog('assign')}
          >
            Assign update
          </Button>
          <Button
            disabled={!hasValidSelection || isBusy}
            onClick={() => setOpenDialog('stillRight')}
          >
            Still right
          </Button>
          <Button
            danger
            loading={withdraw.isPending}
            disabled={!hasValidSelection || isBusy}
            onClick={() => setOpenDialog('withdraw')}
          >
            Withdraw
          </Button>
        </Flex>
      </Flex>

      <div className={styles.card}>
        <NeedsUpdateTable
          rows={query.data?.content}
          total={query.data?.page.totalElements ?? 0}
          isLoading={query.isPending}
          error={query.isError ? query.error : null}
          onRetry={() => void query.refetch()}
          page={list.page}
          onPageChange={list.setPage}
          sort={list.sort}
          onSortChange={list.setSort}
          selectedIds={selectedIds}
          isDisabled={isBusy}
          onSelectionChange={setSelectedIds}
        />
      </div>

      <AssignUpdateModal
        ticketId={selectedTicketId}
        isDisabled={selectedTicketId === null}
        isOpen={openDialog === 'assign'}
        onClose={() => setOpenDialog(null)}
        onAssigned={finishAction}
      />
      <StillRightModal
        ticketIds={selectedIds}
        isDisabled={!hasValidSelection}
        isOpen={openDialog === 'stillRight'}
        onClose={() => setOpenDialog(null)}
        onConfirmed={finishAction}
      />
      <ConfirmDialog
        isOpen={openDialog === 'withdraw'}
        code="MSG21"
        isDanger
        okText="Withdraw"
        isConfirming={withdraw.isPending}
        onConfirm={runWithdraw}
        onCancel={() => {
          if (!submitting.current) setOpenDialog(null);
        }}
      />
    </Flex>
  );
}

export default NeedsUpdateTab;

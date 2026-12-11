/** Knowledge gaps — knowledge-gap STORY-010 (AC-010.2, AC-010.3, AC-010.8, AC-010.9). */
import { Flex } from 'antd';
import { useCallback } from 'react';
import { useSearchParams } from 'react-router';
import { ListKnowledgeGapsStatus } from '@/shared/api';
import { PAGE_SIZE } from '@/shared/lib';
import { ErrorState, LoadingState } from '@/shared/ui';
import { KnowledgeGapFilters } from '../components/KnowledgeGapFilters';
import { KnowledgeGapsTable } from '../components/KnowledgeGapsTable';
import { useKnowledgeGapDepartments, useKnowledgeGaps } from '../hooks/useKnowledgeGaps';
import styles from './KnowledgeGapsPage.module.css';

const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const NO_DEPARTMENT = 'none';

function parseStatus(value: string | null): ListKnowledgeGapsStatus {
  if (value === ListKnowledgeGapsStatus.CLOSED || value === ListKnowledgeGapsStatus.ALL) {
    return value;
  }
  return ListKnowledgeGapsStatus.OPEN;
}

function parseDepartmentId(value: string | null): string | undefined {
  if (value === NO_DEPARTMENT) return NO_DEPARTMENT;
  return value && UUID_PATTERN.test(value) ? value : undefined;
}

function parsePage(value: string | null): number {
  const parsed = Math.floor(Number(value));
  return Number.isFinite(parsed) && parsed >= 1 ? parsed : 1;
}

export function KnowledgeGapsPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const status = parseStatus(searchParams.get('status'));
  const assignedToMe = searchParams.get('assignedToMe') === 'true';
  const departmentId = parseDepartmentId(searchParams.get('departmentId'));
  const page = parsePage(searchParams.get('page'));

  const updateParams = useCallback(
    (changes: Record<string, string | null>) => {
      setSearchParams((current) => {
        const next = new URLSearchParams(current);
        for (const [name, value] of Object.entries(changes)) {
          if (value === null || value === '') next.delete(name);
          else next.set(name, value);
        }
        return next;
      });
    },
    [setSearchParams],
  );

  const departments = useKnowledgeGapDepartments();
  const gaps = useKnowledgeGaps({
    status,
    assignedToMe: assignedToMe ? true : undefined,
    departmentId,
    page: page - 1,
    size: PAGE_SIZE,
  });

  function handleStatusChange(nextStatus: ListKnowledgeGapsStatus) {
    updateParams({
      status: nextStatus === ListKnowledgeGapsStatus.OPEN ? null : nextStatus,
      page: null,
    });
  }

  function handleAssignedToMeChange(checked: boolean) {
    updateParams({ assignedToMe: checked ? 'true' : null, page: null });
  }

  function handleDepartmentChange(nextDepartmentId: string | null) {
    updateParams({ departmentId: nextDepartmentId, page: null });
  }

  function handlePageChange(nextPage: number) {
    updateParams({ page: nextPage > 1 ? String(nextPage) : null });
  }

  return (
    <Flex vertical gap="large">
      <KnowledgeGapFilters
        status={status}
        assignedToMe={assignedToMe}
        departmentId={departmentId}
        departments={departments.data}
        isDepartmentsPending={departments.isPending}
        isDepartmentsError={departments.isError}
        onStatusChange={handleStatusChange}
        onAssignedToMeChange={handleAssignedToMeChange}
        onDepartmentChange={handleDepartmentChange}
      />
      {departments.isError && (
        <ErrorState error={departments.error} onRetry={() => void departments.refetch()} />
      )}
      <div className={styles.card}>
        {gaps.isPending && !gaps.data ? (
          <LoadingState />
        ) : (
          <KnowledgeGapsTable
            rows={gaps.data?.content}
            total={gaps.data?.page.totalElements ?? 0}
            isLoading={gaps.isFetching}
            error={gaps.isError ? gaps.error : null}
            onRetry={() => void gaps.refetch()}
            page={page}
            onPageChange={handlePageChange}
          />
        )}
      </div>
    </Flex>
  );
}

export default KnowledgeGapsPage;

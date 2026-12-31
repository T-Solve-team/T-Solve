/** Knowledge gaps — knowledge-gap STORY-010 (AC-010.2, AC-010.3, AC-010.8, AC-010.9). */
import { useCallback, useEffect } from 'react';
import { useSearchParams } from 'react-router';
import { ListKnowledgeGapsStatus, type KnowledgeGapDepartment } from '@/shared/api';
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

function hasDepartmentOption(
  departments: readonly KnowledgeGapDepartment[],
  departmentId: string,
): boolean {
  return departments.some((department) => (department.id ?? NO_DEPARTMENT) === departmentId);
}

export function KnowledgeGapsPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const status = parseStatus(searchParams.get('status'));
  const assignedToMe = searchParams.get('assignedToMe') === 'true';
  const departmentId = parseDepartmentId(searchParams.get('departmentId'));
  const page = parsePage(searchParams.get('page'));

  const updateParams = useCallback(
    (changes: Record<string, string | null>, options?: { replace?: boolean }) => {
      const applyChanges = (current: URLSearchParams) => {
        const next = new URLSearchParams(current);
        for (const [name, value] of Object.entries(changes)) {
          if (value === null || value === '') next.delete(name);
          else next.set(name, value);
        }
        return next;
      };
      setSearchParams(applyChanges, options);
    },
    [setSearchParams],
  );

  const departments = useKnowledgeGapDepartments();
  const isUnknownDepartment =
    departmentId !== undefined &&
    !departments.isPending &&
    (departments.data ? !hasDepartmentOption(departments.data, departmentId) : departments.isError);

  useEffect(() => {
    if (!isUnknownDepartment) return;
    // Drop an unknown or failed Department filter so the URL, filter and list agree (BUG-447).
    updateParams({ departmentId: null, page: null }, { replace: true });
  }, [isUnknownDepartment, updateParams]);

  const effectiveDepartmentId = isUnknownDepartment ? undefined : departmentId;
  const effectivePage = isUnknownDepartment ? 1 : page;
  const gaps = useKnowledgeGaps({
    status,
    assignedToMe: assignedToMe ? true : undefined,
    departmentId: effectiveDepartmentId,
    page: effectivePage - 1,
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
    <div className={styles.frame}>
      <KnowledgeGapFilters
        status={status}
        assignedToMe={assignedToMe}
        departmentId={effectiveDepartmentId}
        departments={departments.data}
        isDepartmentsPending={departments.isPending}
        isDepartmentsError={departments.isError}
        onStatusChange={handleStatusChange}
        onAssignedToMeChange={handleAssignedToMeChange}
        onDepartmentChange={handleDepartmentChange}
      />
      {/* One error box: when the list failed too, its Try again reloads both (BUG-803). */}
      {departments.isError && !gaps.isError && (
        <ErrorState
          sectionName="Department"
          error={departments.error}
          onRetry={() => void departments.refetch()}
        />
      )}
      {gaps.isPending && !gaps.data ? (
        <LoadingState />
      ) : (
        <KnowledgeGapsTable
          rows={gaps.data?.content}
          total={gaps.data?.page.totalElements ?? 0}
          isLoading={gaps.isFetching}
          error={gaps.isError ? gaps.error : null}
          onRetry={() => {
            void gaps.refetch();
            if (departments.isError) void departments.refetch();
          }}
          page={effectivePage}
          onPageChange={handlePageChange}
        />
      )}
    </div>
  );
}

export default KnowledgeGapsPage;

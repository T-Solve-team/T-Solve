/**
 * 2.2 Workspace Settings — company information (UC-11), Ticket trackers with the Tracker Detail popup (KAN-494),
 * New Department (UC-12) and the 2.3 Department Detail popup (UC-13, UC-14), Show deleted and Restore (UC-15).
 */
import { keepPreviousData } from '@tanstack/react-query';
import { Button, Flex, Switch, Typography } from 'antd';
import { useId, useState } from 'react';
import { useSearchParams } from 'react-router';
import { useGetWorkspace, useListDepartments, type DepartmentSummary } from '@/shared/api';
import { paths } from '@/shared/routing';
import { cells, DataTable, ErrorState, LoadingState, type DataTableColumn } from '@/shared/ui';
import { DepartmentDetailModal } from '../components/DepartmentDetailModal';
import { NewDepartmentModal } from '../components/NewDepartmentModal';
import { RestoreDepartmentDialog } from '../components/RestoreDepartmentDialog';
import { TicketTrackersSection } from '../components/TicketTrackersSection';
import { TrackerDetailModal } from '../components/TrackerDetailModal';
import { WorkspaceInfoForm } from '../components/WorkspaceInfoForm';
import { TRACKER_PARAM, trackersOf } from '../lib/trackers';
import styles from './WorkspaceSettingsPage.module.css';

/** The open Department Detail popup lives in the address (workspace AC-004.15). */
const DEPARTMENT_PARAM = 'department';

const isDeleted = (d: DepartmentSummary) => d.status === 'DELETED';

export function WorkspaceSettingsPage() {
  // AC-024.7: back from Jira's tab, the Jira App may just have been installed or removed.
  const workspace = useGetWorkspace({ query: { refetchOnWindowFocus: 'always' } });
  const switchId = useId();
  const [showDeleted, setShowDeleted] = useState(false);
  // The table stays while the other list loads after the switch is turned.
  const departments = useListDepartments(showDeleted ? { includeDeleted: true } : undefined, {
    query: { placeholderData: keepPreviousData },
  });
  const [toRestore, setToRestore] = useState<DepartmentSummary | null>(null);
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [searchParams, setSearchParams] = useSearchParams();
  const departmentId = searchParams.get(DEPARTMENT_PARAM) || null;
  // AC-015.5, AC-015.6: only a known tracker of a loaded Workspace opens Tracker Detail.
  const trackerId = searchParams.get(TRACKER_PARAM);
  const loaded = workspace.isError ? undefined : workspace.data;
  const openTracker = loaded && trackersOf(loaded).find((tracker) => tracker.id === trackerId);

  const columns: DataTableColumn<DepartmentSummary>[] = [
    {
      key: 'name',
      title: 'Name',
      // 2.3 serves Active Departments only (K122-D12).
      render: (_, d) =>
        isDeleted(d)
          ? cells.text(d.name)
          : cells.link(paths.departmentDetail(d.departmentId), d.name),
    },
  ];
  if (showDeleted) {
    columns.push(
      {
        key: 'status',
        title: 'Status',
        width: 200,
        render: (_, d) => (isDeleted(d) ? cells.tag('DELETED') : null),
      },
      {
        key: 'actions',
        title: 'Actions',
        width: 200,
        render: (_, d) =>
          isDeleted(d) ? <Button onClick={() => setToRestore(d)}>Restore</Button> : null,
      },
    );
  }

  function closeParam(name: string) {
    setSearchParams(
      (params) => {
        params.delete(name);
        return params;
      },
      { replace: true },
    );
  }

  // With both reads failed the box above covers the table too: only New Department stays (AC-002.3, BUG-803).
  const allFailed = workspace.isError && departments.isError;
  const newDepartment = (
    <Button type="primary" onClick={() => setIsModalOpen(true)}>
      New Department
    </Button>
  );

  // One loading state for the page until the company information arrives (KAN-120 AC-002.2 expects a single one).
  // The popup stays outside it: refreshing a failed company information query shows the loading state again, and
  // that must not close an open Department Detail or lose its form (AC-004.9, KAN-493).
  return (
    <>
      {workspace.isPending ? (
        <LoadingState />
      ) : (
        <Flex vertical gap="large">
          {workspace.isError ? (
            <ErrorState
              sectionName="Company information"
              error={workspace.error}
              onRetry={() => {
                void workspace.refetch();
                if (departments.isError) void departments.refetch();
              }}
            />
          ) : (
            <>
              <WorkspaceInfoForm workspace={workspace.data} />
              <TicketTrackersSection workspace={workspace.data} />
            </>
          )}
          {allFailed ? (
            <Flex justify="end">{newDepartment}</Flex>
          ) : (
            <div className={styles.frame}>
              <Flex
                justify="space-between"
                align="center"
                gap="small"
                wrap
                className={styles.toolbar}
              >
                <Flex gap="small" align="center">
                  <Switch id={switchId} checked={showDeleted} onChange={setShowDeleted} />
                  <Typography.Text>
                    <label htmlFor={switchId}>Show deleted</label>
                  </Typography.Text>
                </Flex>
                {newDepartment}
              </Flex>
              {departments.isPending ? (
                <LoadingState />
              ) : (
                <DataTable<DepartmentSummary>
                  label="Departments"
                  columns={columns}
                  rows={departments.data}
                  rowKey={(d) => d.departmentId}
                  error={departments.isError ? departments.error : null}
                  onRetry={() => void departments.refetch()}
                  stacked
                />
              )}
            </div>
          )}
          <NewDepartmentModal isOpen={isModalOpen} onClose={() => setIsModalOpen(false)} />
        </Flex>
      )}
      {toRestore && (
        <RestoreDepartmentDialog department={toRestore} onClose={() => setToRestore(null)} />
      )}
      {departmentId !== null && (
        <DepartmentDetailModal
          key={departmentId}
          departmentId={departmentId}
          onClose={() => closeParam(DEPARTMENT_PARAM)}
        />
      )}
      {openTracker && (
        <TrackerDetailModal tracker={openTracker} onClose={() => closeParam(TRACKER_PARAM)} />
      )}
    </>
  );
}

export default WorkspaceSettingsPage;

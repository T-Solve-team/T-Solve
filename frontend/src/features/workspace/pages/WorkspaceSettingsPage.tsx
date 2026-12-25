/**
 * 2.2 Workspace Settings — company information (UC-11), Ticket trackers with the Tracker Detail popup (KAN-494),
 * New Department (UC-12) and the 2.3 Department Detail popup (UC-13, UC-14).
 */
import { Button, Flex } from 'antd';
import { useState } from 'react';
import { useSearchParams } from 'react-router';
import { useGetWorkspace, useListDepartments, type DepartmentSummary } from '@/shared/api';
import { paths } from '@/shared/routing';
import { cells, DataTable, ErrorState, LoadingState, type DataTableColumn } from '@/shared/ui';
import { DepartmentDetailModal } from '../components/DepartmentDetailModal';
import { NewDepartmentModal } from '../components/NewDepartmentModal';
import { TicketTrackersSection } from '../components/TicketTrackersSection';
import { TrackerDetailModal } from '../components/TrackerDetailModal';
import { WorkspaceInfoForm } from '../components/WorkspaceInfoForm';
import { TRACKER_PARAM, trackersOf } from '../lib/trackers';

/** The open Department Detail popup lives in the address (workspace AC-004.15). */
const DEPARTMENT_PARAM = 'department';

const COLUMNS: DataTableColumn<DepartmentSummary>[] = [
  {
    key: 'name',
    title: 'Name',
    render: (_, d) => cells.link(paths.departmentDetail(d.departmentId), d.name),
  },
];

export function WorkspaceSettingsPage() {
  const workspace = useGetWorkspace();
  const departments = useListDepartments();
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [searchParams, setSearchParams] = useSearchParams();
  const departmentId = searchParams.get(DEPARTMENT_PARAM) || null;
  // AC-015.5, AC-015.6: only a known tracker of a loaded Workspace opens Tracker Detail.
  const trackerId = searchParams.get(TRACKER_PARAM);
  const loaded = workspace.isError ? undefined : workspace.data;
  const openTracker = loaded && trackersOf(loaded).find((tracker) => tracker.id === trackerId);

  function closeParam(name: string) {
    setSearchParams(
      (params) => {
        params.delete(name);
        return params;
      },
      { replace: true },
    );
  }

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
            <ErrorState error={workspace.error} onRetry={() => void workspace.refetch()} />
          ) : (
            <>
              <WorkspaceInfoForm workspace={workspace.data} />
              <TicketTrackersSection workspace={workspace.data} />
            </>
          )}
          <Flex justify="flex-end">
            <Button type="primary" onClick={() => setIsModalOpen(true)}>
              New Department
            </Button>
          </Flex>
          {departments.isPending ? (
            <LoadingState />
          ) : (
            <DataTable<DepartmentSummary>
              label="Departments"
              columns={COLUMNS}
              rows={departments.data}
              rowKey={(d) => d.departmentId}
              error={departments.isError ? departments.error : null}
              onRetry={() => void departments.refetch()}
            />
          )}
          <NewDepartmentModal isOpen={isModalOpen} onClose={() => setIsModalOpen(false)} />
        </Flex>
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

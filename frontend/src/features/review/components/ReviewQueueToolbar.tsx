import { Button, Flex, Select } from 'antd';
import styles from './ReviewQueueToolbar.module.css';
import { MAX_REVIEW_SELECTION } from '../review-limits';
import { SelectionStatus } from './SelectionStatus';

type ReviewQueueToolbarProps = {
  departments: { departmentId: string; name: string }[];
  departmentId: string | undefined;
  onDepartmentChange: (departmentId: string | undefined) => void;
  selectedCount: number;
  total: number;
  isDisabled?: boolean;
  /** The selection cannot change: a decision or "Select all" is running, or a dialog is open. */
  isSelectionLocked?: boolean;
  onSelectAll: () => void;
  onClearSelection: () => void;
  onRequestChanges: () => void;
  onReject: () => void;
  onApprove: () => void;
};

const ALL = 'ALL' as const;
type DepartmentFilterValue = typeof ALL | (string & {});

/**
 * Figma 7.1 toolbar: Department filter (callout 1) and the selection count on the left; Request Changes (6),
 * Reject (5) and Approve (4) on the right, shown once a ticket is selected (AC-001.8).
 */
export function ReviewQueueToolbar({
  departments,
  departmentId,
  onDepartmentChange,
  selectedCount,
  total,
  isDisabled = false,
  isSelectionLocked = false,
  onSelectAll,
  onClearSelection,
  onRequestChanges,
  onReject,
  onApprove,
}: ReviewQueueToolbarProps) {
  const hasSelection = selectedCount > 0 && selectedCount <= MAX_REVIEW_SELECTION && !isDisabled;
  return (
    <Flex justify="space-between" align="end" gap="middle" wrap>
      <Flex align="end" gap="middle">
        <Flex vertical gap="small">
          <label htmlFor="review-queue-department">Department</label>
          <Select<DepartmentFilterValue>
            id="review-queue-department"
            className={styles.department}
            value={departmentId ?? ALL}
            onChange={(value) => onDepartmentChange(value === ALL ? undefined : value)}
            options={[
              { value: ALL, label: 'All Departments' },
              ...departments.map((d) => ({ value: d.departmentId, label: d.name })),
            ]}
          />
        </Flex>
        <div className={styles.count}>
          <SelectionStatus
            selectedCount={selectedCount}
            total={total}
            isDisabled={isSelectionLocked}
            onSelectAll={onSelectAll}
            onClear={onClearSelection}
          />
        </div>
      </Flex>
      {selectedCount > 0 && (
        <Flex gap="middle">
          <Button disabled={!hasSelection} onClick={onRequestChanges}>
            Request Changes
          </Button>
          <Button disabled={!hasSelection} onClick={onReject}>
            Reject
          </Button>
          <Button type="primary" disabled={!hasSelection} onClick={onApprove}>
            Approve
          </Button>
        </Flex>
      )}
    </Flex>
  );
}

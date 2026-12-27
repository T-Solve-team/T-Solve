import { Checkbox, Flex, Segmented, Select } from 'antd';
import { ListKnowledgeGapsStatus, type KnowledgeGapDepartment } from '@/shared/api';
import styles from './KnowledgeGapFilters.module.css';

const ALL_DEPARTMENTS = 'ALL';
const NO_DEPARTMENT_VALUE = 'none';

const STATUS_OPTIONS: { label: string; value: ListKnowledgeGapsStatus }[] = [
  { label: 'Open', value: ListKnowledgeGapsStatus.OPEN },
  { label: 'Closed', value: ListKnowledgeGapsStatus.CLOSED },
  { label: 'All', value: ListKnowledgeGapsStatus.ALL },
];

type KnowledgeGapFiltersProps = {
  status: ListKnowledgeGapsStatus;
  assignedToMe: boolean;
  departmentId: string | undefined;
  departments: readonly KnowledgeGapDepartment[] | undefined;
  isDepartmentsPending: boolean;
  isDepartmentsError: boolean;
  onStatusChange: (status: ListKnowledgeGapsStatus) => void;
  onAssignedToMeChange: (checked: boolean) => void;
  onDepartmentChange: (departmentId: string | null) => void;
};

/** Filters for the Knowledge gaps list: Open / Closed / All, Department and Assigned to me (AC-010.3). */
export function KnowledgeGapFilters({
  status,
  assignedToMe,
  departmentId,
  departments,
  isDepartmentsPending,
  isDepartmentsError,
  onStatusChange,
  onAssignedToMeChange,
  onDepartmentChange,
}: KnowledgeGapFiltersProps) {
  const options = [
    { value: ALL_DEPARTMENTS, label: 'All Departments' },
    ...(departments ?? []).map((department) => ({
      value: department.id ?? NO_DEPARTMENT_VALUE,
      label: department.name,
    })),
  ];
  const selectedDepartment =
    departmentId && options.some((option) => option.value === departmentId)
      ? departmentId
      : ALL_DEPARTMENTS;

  return (
    <Flex align="end" gap="middle" wrap className={styles.toolbar}>
      <Flex vertical gap="small">
        <span id="knowledge-gap-status-label">Status</span>
        <div role="group" aria-labelledby="knowledge-gap-status-label">
          <Segmented<ListKnowledgeGapsStatus>
            value={status}
            onChange={onStatusChange}
            options={STATUS_OPTIONS}
          />
        </div>
      </Flex>
      <Flex vertical gap="small">
        <label htmlFor="knowledge-gap-department">Department</label>
        <Select<string>
          id="knowledge-gap-department"
          virtual={false}
          className={styles.department}
          value={selectedDepartment}
          loading={isDepartmentsPending}
          disabled={isDepartmentsPending || isDepartmentsError}
          onChange={(value) => onDepartmentChange(value === ALL_DEPARTMENTS ? null : value)}
          options={options}
        />
      </Flex>
      <div className={styles.assignedToMe}>
        <Checkbox
          checked={assignedToMe}
          onChange={(event) => onAssignedToMeChange(event.target.checked)}
        >
          Assigned to me
        </Checkbox>
      </div>
    </Flex>
  );
}

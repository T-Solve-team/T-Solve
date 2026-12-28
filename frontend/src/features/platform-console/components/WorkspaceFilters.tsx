import { DownOutlined } from '@ant-design/icons';
import { Button, Checkbox, Flex, Input, Popover } from 'antd';
import { HEALTH_OPTIONS, STATUS_OPTIONS } from '../hooks/workspace-load';
import styles from './WorkspaceFilters.module.css';

export type WorkspaceFilterValues = {
  status: readonly string[];
  health: readonly string[];
  q: string;
};

type WorkspaceFiltersProps = {
  values: WorkspaceFilterValues;
  /** One group changed: its new values (an empty list or "" removes it). */
  onChange: (name: keyof WorkspaceFilterValues, value: readonly string[] | string) => void;
  onClear: () => void;
};

type Option = { value: string; label: string };

/**
 * One filter group as a dropdown with a label above it: the button names what is chosen ("All" when nothing),
 * and opens a list of checkboxes, several of which can be ticked at once.
 */
function FilterDropdown({
  id,
  label,
  options,
  value,
  onChange,
}: {
  id: string;
  label: string;
  options: readonly Option[];
  value: readonly string[];
  onChange: (value: string[]) => void;
}) {
  const chosen = options.filter((option) => value.includes(option.value));
  return (
    <Flex vertical gap="small" className={styles.group}>
      <label htmlFor={id}>{label}</label>
      <Popover
        trigger="click"
        placement="bottomLeft"
        arrow={false}
        content={
          <Checkbox.Group
            aria-label={label}
            className={styles.options}
            options={[...options]}
            value={[...value]}
            onChange={onChange}
          />
        }
      >
        <Button id={id} className={styles.trigger}>
          <span className={styles.summary}>
            {chosen.length ? chosen.map((option) => option.label).join(', ') : 'All'}
          </span>
          <DownOutlined className={styles.caret} />
        </Button>
      </Popover>
    </Flex>
  );
}

/**
 * Combined filters of the Workspaces table (AC-007.6): Status and Health take several values, the search matches
 * company or site name; every group applies at once. "Clear filters" shows only while one is set.
 */
export function WorkspaceFilters({ values, onChange, onClear }: WorkspaceFiltersProps) {
  const active = values.status.length > 0 || values.health.length > 0 || values.q !== '';

  return (
    <Flex align="end" gap="middle" wrap className={styles.filters}>
      <Flex vertical gap="small" className={styles.search}>
        <label htmlFor="workspace-search">Search</label>
        <Input.Search
          key={values.q}
          id="workspace-search"
          placeholder="Company or site name"
          defaultValue={values.q}
          allowClear
          onSearch={(value) => onChange('q', value.trim())}
        />
      </Flex>
      <FilterDropdown
        id="workspace-status"
        label="Status"
        options={STATUS_OPTIONS}
        value={values.status}
        onChange={(value) => onChange('status', value)}
      />
      <FilterDropdown
        id="workspace-health"
        label="Health"
        options={HEALTH_OPTIONS}
        value={values.health}
        onChange={(value) => onChange('health', value)}
      />
      {active && (
        <Button type="link" onClick={onClear}>
          Clear filters
        </Button>
      )}
    </Flex>
  );
}

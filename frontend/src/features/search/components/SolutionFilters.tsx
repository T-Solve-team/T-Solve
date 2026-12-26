import { DownOutlined, UpOutlined } from '@ant-design/icons';
import { Button, Flex, Input, Select, Switch } from 'antd';
import { useState } from 'react';
import {
  SolutionScope,
  TicketSource,
  TicketStatus,
  type TicketDepartment,
  type TicketProject,
} from '@/shared/api';
import { TICKET_SOURCE_LABELS } from '@/shared/lib';
import { STATUS_TAGS } from '@/shared/ui';
import { SOLUTION_SCOPE_LABELS, SOLUTIONS_QUERY_MAX, type SolutionFilter } from '../model';
import styles from './SearchResults.module.css';

type SolutionFiltersProps = {
  projects: readonly TicketProject[];
  departments: readonly TicketDepartment[];
  q: string;
  hasQuery: boolean;
  projectId: string | undefined;
  departmentId: string | undefined;
  status: TicketStatus | undefined;
  scope: SolutionScope | undefined;
  source: TicketSource | undefined;
  mine: boolean;
  /** null = the filter's default ("All …"), or no query. */
  onChange: (filter: SolutionFilter, value: string | null) => void;
};

const ALL = 'ALL';

const STATUS_OPTIONS = [
  { value: ALL, label: 'All statuses' },
  ...Object.values(TicketStatus).map((s) => ({ value: s, label: STATUS_TAGS[s].label })),
];

const SEARCH_STATUS_OPTIONS = [
  { value: ALL, label: 'All statuses' },
  { value: TicketStatus.PUBLISHED, label: STATUS_TAGS.PUBLISHED.label },
  { value: TicketStatus.NEEDS_UPDATE, label: STATUS_TAGS.NEEDS_UPDATE.label },
];

const SCOPE_OPTIONS = [
  { value: ALL, label: 'All scopes' },
  ...Object.values(SolutionScope).map((s) => ({ value: s, label: SOLUTION_SCOPE_LABELS[s] })),
];

const SOURCE_OPTIONS = [
  { value: ALL, label: 'All' },
  ...Object.values(TicketSource).map((s) => ({ value: s, label: TICKET_SOURCE_LABELS[s] })),
];

function fromOption(value: string): string | null {
  return value === ALL ? null : value;
}

/** Search box and filters of the Solutions screen (AC-001.1, AC-001.6, AC-001.7, AC-001.15–001.17). */
export function SolutionFilters({
  projects,
  departments,
  q,
  hasQuery,
  projectId,
  departmentId,
  status,
  scope,
  source,
  mine,
  onChange,
}: SolutionFiltersProps) {
  // Keep typed query in sync with URL without remounting the input (preserves focus, BUG-059).
  const [text, setText] = useState(q);
  const [shownQ, setShownQ] = useState(q);
  if (q !== shownQ) {
    setShownQ(q);
    setText(q);
  }

  // The filters used less often stay behind "More filters", open at once when the link already sets one (AC-001.21).
  const moreCount = [departmentId, scope, source].filter((value) => value !== undefined).length;
  const [showMore, setShowMore] = useState(moreCount > 0);

  return (
    <Flex vertical gap="middle">
      <Input.Search
        aria-label="Search"
        className={styles.query}
        size="large"
        placeholder="For example: VPN drops every few minutes"
        enterButton="Search"
        value={text}
        onChange={(event) => setText(event.target.value)}
        maxLength={SOLUTIONS_QUERY_MAX}
        allowClear
        onSearch={(value, _event, info) => {
          const trimmed = value.trim();
          if (trimmed || info?.source === 'clear') onChange('q', trimmed || null);
        }}
      />
      <div className={styles.filters}>
        <div className={styles.filter}>
          <label htmlFor="solutions-project">Project</label>
          <Select<string>
            id="solutions-project"
            className={styles.project}
            size="small"
            variant="borderless"
            value={projectId ?? ALL}
            onChange={(value) => onChange('projectId', fromOption(value))}
            options={[
              { value: ALL, label: 'All Projects' },
              ...projects.map((p) => ({ value: p.projectId, label: p.name })),
            ]}
          />
        </div>
        <div className={styles.filter}>
          <label htmlFor="solutions-status">Status</label>
          <Select<string>
            id="solutions-status"
            className={styles.status}
            size="small"
            variant="borderless"
            value={status ?? ALL}
            onChange={(value) => onChange('status', fromOption(value))}
            options={hasQuery ? SEARCH_STATUS_OPTIONS : STATUS_OPTIONS}
            virtual={false}
          />
        </div>
        <div className={`${styles.filter} ${styles.mine}`}>
          <label htmlFor="solutions-mine">Mine</label>
          <Switch
            id="solutions-mine"
            size="small"
            checked={mine}
            onChange={(checked) => onChange('mine', checked ? 'true' : null)}
          />
        </div>
        <Button
          type="text"
          className={styles.more}
          aria-expanded={showMore}
          icon={showMore ? <UpOutlined aria-hidden /> : <DownOutlined aria-hidden />}
          iconPlacement="end"
          onClick={() => setShowMore((shown) => !shown)}
        >
          {moreCount > 0 ? `More filters (${moreCount})` : 'More filters'}
        </Button>
        {showMore && (
          <>
            <div className={styles.filter}>
              <label htmlFor="solutions-department">Department</label>
              <Select<string>
                id="solutions-department"
                className={styles.department}
                size="small"
                variant="borderless"
                value={departmentId ?? ALL}
                onChange={(value) => onChange('departmentId', fromOption(value))}
                options={[
                  { value: ALL, label: 'All Departments' },
                  ...departments.map((d) => ({ value: d.departmentId, label: d.name })),
                ]}
              />
            </div>
            <div className={styles.filter}>
              <label htmlFor="solutions-scope">Visible to</label>
              <Select<string>
                id="solutions-scope"
                className={styles.scope}
                size="small"
                variant="borderless"
                value={scope ?? ALL}
                onChange={(value) => onChange('scope', fromOption(value))}
                options={SCOPE_OPTIONS}
              />
            </div>
            <div className={styles.filter}>
              <label htmlFor="solutions-source">Source</label>
              <Select<string>
                id="solutions-source"
                className={styles.source}
                size="small"
                variant="borderless"
                value={source ?? ALL}
                onChange={(value) => onChange('source', fromOption(value))}
                options={SOURCE_OPTIONS}
              />
            </div>
          </>
        )}
      </div>
    </Flex>
  );
}

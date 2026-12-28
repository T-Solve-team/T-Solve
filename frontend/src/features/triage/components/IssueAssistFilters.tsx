import { Button, DatePicker, Select, Typography } from 'antd';
import dayjs from 'dayjs';
import type { ProjectMembership } from '@/shared/api';
import { msg } from '@/shared/messages';
import type {
  readIssueAssistFilters,
  updateIssueAssistFilters,
} from '../hooks/issue-assist-filters';
import { CLASSIFICATION_LABELS, OUTCOME_LABELS } from '../lib/issue-assist-labels';
import styles from './IssueAssist.module.css';

type Props = {
  filters: ReturnType<typeof readIssueAssistFilters>;
  projects: ProjectMembership[];
  onChange: (change: Parameters<typeof updateIssueAssistFilters>[1]) => void;
};

function options(labels: Record<string, string>, emptyLabel: string) {
  return [
    { value: '', label: emptyLabel },
    ...Object.entries(labels).map(([value, label]) => ({ value, label })),
  ];
}

const outcomeOptions = options(OUTCOME_LABELS, 'All outcomes');
const classificationOptions = options(CLASSIFICATION_LABELS, 'All classifications');

export function IssueAssistFilters({ filters, projects, onChange }: Props) {
  const { apiParams, range } = filters;
  return (
    <div className={styles.filters}>
      <div>
        <label htmlFor="issue-assist-outcome">Outcome</label>
        <Select
          id="issue-assist-outcome"
          className={styles.control}
          virtual={false}
          value={apiParams.outcome ?? ''}
          options={outcomeOptions}
          onChange={(outcome) => onChange({ outcome })}
        />
      </div>
      {projects.length > 0 && (
        <div>
          <label htmlFor="issue-assist-project">Project</label>
          <Select
            id="issue-assist-project"
            className={styles.control}
            virtual={false}
            value={apiParams.projectId ?? ''}
            options={[
              { value: '', label: 'All Projects' },
              ...projects.map(({ projectId, jiraProjectKey }) => ({
                value: projectId,
                label: jiraProjectKey,
              })),
            ]}
            onChange={(projectId) => onChange({ projectId })}
          />
        </div>
      )}
      <div>
        <label htmlFor="issue-assist-classification">Classification</label>
        <Select
          id="issue-assist-classification"
          className={styles.control}
          virtual={false}
          value={apiParams.classification ?? ''}
          options={classificationOptions}
          onChange={(classification) => onChange({ classification })}
        />
      </div>
      <div>
        <label htmlFor="issue-assist-from">Date</label>
        <label htmlFor="issue-assist-to" className={styles.visuallyHidden}>
          To date
        </label>
        <DatePicker.RangePicker
          className={styles.control}
          id={{ start: 'issue-assist-from', end: 'issue-assist-to' }}
          format="DD/MM/YYYY"
          placeholder={['From', 'To']}
          value={
            range.valid && range.from && range.to ? [dayjs(range.from), dayjs(range.to)] : null
          }
          status={range.valid ? undefined : 'error'}
          aria-describedby={range.valid ? undefined : 'issue-assist-date-error'}
          onChange={(dates) =>
            onChange({
              from: dates?.[0]?.format('YYYY-MM-DD') ?? null,
              to: dates?.[1]?.format('YYYY-MM-DD') ?? null,
            })
          }
        />
      </div>
      {!range.valid && (
        <div className={styles.dateError}>
          <Typography.Text id="issue-assist-date-error" type="danger" role="alert">
            {msg('MSG39')}
          </Typography.Text>
          <Button size="small" onClick={() => onChange({ from: null, to: null })}>
            Clear date range
          </Button>
        </div>
      )}
    </div>
  );
}

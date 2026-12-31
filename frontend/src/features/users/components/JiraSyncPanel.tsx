import { Button, Descriptions, Flex } from 'antd';
import { JiraSyncRunStatus, type ApiError, type JiraSyncRun } from '@/shared/api';
import { formatDateTime } from '@/shared/lib';
import { EmptyState, ErrorState, LoadingState } from '@/shared/ui';
import { reasonLabel, statusLabel, warningLabel } from './jira-sync-labels';
import { Section } from './Section';
import styles from './UserScreens.module.css';

type JiraSyncPanelProps = {
  run?: JiraSyncRun;
  loading: boolean;
  loadError: ApiError | null;
  startError: ApiError | null;
  starting: boolean;
  onRefresh: () => void;
  onStart: () => void;
};

function RunDetails({ run }: { run: JiraSyncRun }) {
  return (
    <Flex vertical gap="middle">
      <dl className={styles.facts}>
        {[
          ['Status', run.status && statusLabel(run.status)],
          ['Started', formatDateTime(run.startedAt)],
          ['Finished', formatDateTime(run.finishedAt)],
          ['Created', run.created],
          ['Updated', run.updated],
          ['Deactivated', run.deactivated],
          ['Reactivated', run.reactivated],
        ].map(([label, value]) => (
          <div key={label}>
            <dt>{label}</dt>
            <dd>{value}</dd>
          </div>
        ))}
      </dl>
      {run.skipped.length > 0 && (
        <Descriptions
          title="Skipped users"
          column={1}
          colon={false}
          className={styles.rows}
          classNames={{ label: styles.label }}
          items={run.skipped.map(({ jiraDisplayName, reason }, index) => ({
            key: `${index}-${jiraDisplayName}`,
            label: jiraDisplayName,
            children: reasonLabel(reason),
          }))}
        />
      )}
      {run.warnings.length > 0 && (
        <Descriptions
          title="Warnings"
          column={1}
          className={styles.rows}
          items={run.warnings.map((warning, index) => ({
            key: `${index}-${warning}`,
            children: warningLabel(warning),
          }))}
        />
      )}
    </Flex>
  );
}

export function JiraSyncPanel({
  run,
  loading,
  loadError,
  startError,
  starting,
  onRefresh,
  onStart,
}: JiraSyncPanelProps) {
  return (
    <Section
      title="Jira sync"
      label="Jira sync"
      className={styles.part}
      extra={
        <Flex gap="small">
          <Button onClick={onRefresh}>Refresh</Button>
          <Button
            type="primary"
            loading={starting}
            disabled={run?.status === JiraSyncRunStatus.RUNNING}
            onClick={onStart}
          >
            Sync now
          </Button>
        </Flex>
      }
    >
      <Flex vertical gap="middle">
        {startError && <ErrorState error={startError} />}
        {loadError && <ErrorState sectionName="Jira sync" error={loadError} onRetry={onRefresh} />}
        {loading && !run && <LoadingState />}
        {run && (run.status === null ? <EmptyState /> : <RunDetails run={run} />)}
      </Flex>
    </Section>
  );
}

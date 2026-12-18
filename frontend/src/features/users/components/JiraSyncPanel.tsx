import { Button, Descriptions, Flex } from 'antd';
import { JiraSyncRunStatus, type ApiError, type JiraSyncRun } from '@/shared/api';
import { formatDateTime } from '@/shared/lib';
import { EmptyState, ErrorState, LoadingState, SectionCard } from '@/shared/ui';
import { reasonLabel, statusLabel, warningLabel } from './jira-sync-labels';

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
      <Descriptions
        column={2}
        items={[
          { key: 'status', label: 'Status', children: run.status && statusLabel(run.status) },
          { key: 'started', label: 'Started', children: formatDateTime(run.startedAt) },
          { key: 'finished', label: 'Finished', children: formatDateTime(run.finishedAt) },
          { key: 'created', label: 'Created', children: run.created },
          { key: 'updated', label: 'Updated', children: run.updated },
          { key: 'deactivated', label: 'Deactivated', children: run.deactivated },
          { key: 'reactivated', label: 'Reactivated', children: run.reactivated },
        ]}
      />
      {run.skipped.length > 0 && (
        <Descriptions
          title="Skipped users"
          column={1}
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
    <SectionCard title="Jira sync">
      <section aria-label="Jira sync">
        <Flex vertical gap="middle">
          <Flex justify="end" gap="small">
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
          {startError && <ErrorState error={startError} />}
          {loadError && <ErrorState error={loadError} onRetry={onRefresh} />}
          {loading && !run && <LoadingState />}
          {run && (run.status === null ? <EmptyState /> : <RunDetails run={run} />)}
        </Flex>
      </section>
    </SectionCard>
  );
}

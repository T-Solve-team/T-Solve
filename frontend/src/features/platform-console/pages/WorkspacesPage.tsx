/** Workspaces: load and health of every Workspace (STORY-007) and the Operator actions (STORY-008, STORY-009). */
import { Alert, Button, Flex, Typography } from 'antd';
import { useState } from 'react';
import { useSearchParams } from 'react-router';
import type { WorkspaceLoadRow } from '@/shared/api';
import { formatDateTime, parseSort, sortToParam } from '@/shared/lib';
import { ErrorState, LoadingState } from '@/shared/ui';
import { OverviewCounts } from '../components/OverviewCounts';
import { WorkspaceActionDialog } from '../components/WorkspaceActionDialog';
import { WorkspaceFilters } from '../components/WorkspaceFilters';
import { WorkspaceTable } from '../components/WorkspaceTable';
import { HEALTH_OPTIONS, pickValues, STATUS_OPTIONS } from '../hooks/workspace-load';
import { useConsoleOverview, useWorkspaceLoad } from '../hooks/useWorkspaceLoad';
import styles from './WorkspacesPage.module.css';

const FILTER_PARAMS = ['status', 'health', 'q'];

export function WorkspacesPage() {
  const [params, setParams] = useSearchParams();
  const status = pickValues(params.getAll('status'), STATUS_OPTIONS);
  const health = pickValues(params.getAll('health'), HEALTH_OPTIONS);
  const q = params.get('q') ?? '';
  const sort = parseSort(params.get('sort'));
  const [acting, setActing] = useState<WorkspaceLoadRow | null>(null);
  const [emailFailed, setEmailFailed] = useState(false);
  const load = useWorkspaceLoad({
    status,
    health,
    q: q || undefined,
    sort: sort ? sortToParam(sort) : undefined,
  });

  const overview = useConsoleOverview(load.data?.refreshSeconds ?? 30);

  /** Sets one URL parameter: each value becomes one repeated parameter; no value (or "") removes it. */
  function update(name: string, values: readonly string[]) {
    setParams((current) => {
      const next = new URLSearchParams(current);
      next.delete(name);
      values.filter(Boolean).forEach((value) => next.append(name, value));
      return next;
    });
  }

  function clearFilters() {
    setParams((current) => {
      const next = new URLSearchParams(current);
      FILTER_PARAMS.forEach((name) => next.delete(name));
      return next;
    });
  }

  return (
    <Flex vertical gap="large">
      <OverviewCounts />
      <Flex justify="space-between" align="center" gap="middle" wrap>
        <WorkspaceFilters
          values={{ status, health, q }}
          onChange={(name, value) => update(name, typeof value === 'string' ? [value] : value)}
          onClear={clearFilters}
        />
        <Flex align="center" gap="small" className={styles.updated}>
          {load.data && (
            <Typography.Text type="secondary">
              Updated at {formatDateTime(load.data.updatedAt)}
            </Typography.Text>
          )}
          <Button
            onClick={() => {
              void load.refetch();
              void overview.refetch();
            }}
            loading={load.isFetching}
          >
            Refresh
          </Button>
        </Flex>
      </Flex>
      {emailFailed && (
        <Alert
          type="warning"
          showIcon
          closable={{ onClose: () => setEmailFailed(false) }}
          title="Done, but the company could not be emailed."
        />
      )}
      {load.data?.loadAvailable === false && (
        <Alert type="warning" showIcon title="Load figures are unavailable. Try again later." />
      )}
      {load.isPending ? (
        <LoadingState />
      ) : load.isError ? (
        <ErrorState error={load.error} onRetry={() => void load.refetch()} />
      ) : (
        <WorkspaceTable
          rows={load.data.rows}
          updatedAt={load.data.updatedAt}
          loading={load.isFetching}
          sort={sort}
          onSortChange={(next) => update('sort', next ? [sortToParam(next)] : [])}
          onAction={(row) => {
            setEmailFailed(false);
            setActing(row);
          }}
        />
      )}
      {acting && (
        <WorkspaceActionDialog
          row={acting}
          onClose={() => setActing(null)}
          onDone={(result) => {
            setActing(null);
            setEmailFailed(!result.emailQueued);
          }}
        />
      )}
    </Flex>
  );
}

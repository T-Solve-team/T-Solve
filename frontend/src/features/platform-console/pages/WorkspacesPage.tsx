/** Workspaces: load and health of every Workspace (STORY-007). */
import { Alert, Button, Flex, Input, Segmented, Typography } from 'antd';
import { useSearchParams } from 'react-router';
import { formatDateTime, parseSort, sortToParam } from '@/shared/lib';
import { ErrorState, LoadingState } from '@/shared/ui';
import { WorkspaceTable } from '../components/WorkspaceTable';
import { LOAD_FILTERS, loadFilter } from '../hooks/workspace-load';
import { useWorkspaceLoad } from '../hooks/useWorkspaceLoad';

export function WorkspacesPage() {
  const [params, setParams] = useSearchParams();
  const filter = loadFilter(params.get('filter'));
  const q = params.get('q') ?? '';
  const sort = parseSort(params.get('sort'));
  const load = useWorkspaceLoad({
    filter,
    q: q || undefined,
    sort: sort ? sortToParam(sort) : undefined,
  });

  function update(name: string, value: string | null) {
    setParams((current) => {
      const next = new URLSearchParams(current);
      if (value) next.set(name, value);
      else next.delete(name);
      return next;
    });
  }

  return (
    <Flex vertical gap="large">
      <Typography.Title level={1}>Workspaces</Typography.Title>
      <Flex align="center" gap="middle" wrap>
        <Segmented
          aria-label="Filter"
          value={filter}
          options={[...LOAD_FILTERS]}
          onChange={(value) => update('filter', value === 'ALL' ? null : value)}
        />
        <Input.Search
          key={q}
          aria-label="Search company or site name"
          placeholder="Search company or site name"
          defaultValue={q}
          allowClear
          onSearch={(value) => update('q', value.trim())}
        />
        {load.data && (
          <Typography.Text type="secondary">
            Updated at {formatDateTime(load.data.updatedAt)}
          </Typography.Text>
        )}
        <Button onClick={() => void load.refetch()} loading={load.isFetching}>
          Refresh
        </Button>
      </Flex>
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
          loading={load.isFetching}
          sort={sort}
          onSortChange={(next) => update('sort', next ? sortToParam(next) : null)}
        />
      )}
    </Flex>
  );
}

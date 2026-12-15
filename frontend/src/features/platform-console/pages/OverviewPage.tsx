/** Console home: counts by status and Sign-ups waiting (STORY-006). */
import { Flex, Typography } from 'antd';
import { Link } from 'react-router';
import { ErrorState, LoadingState, StatCard } from '@/shared/ui';
import { figure } from '../hooks/workspace-load';
import { useConsoleOverview } from '../hooks/useWorkspaceLoad';

export function OverviewPage() {
  const overview = useConsoleOverview();

  return (
    <Flex vertical gap="large">
      <Typography.Title level={1}>Overview</Typography.Title>
      {overview.isPending ? (
        <LoadingState />
      ) : overview.isError ? (
        <ErrorState error={overview.error} onRetry={() => void overview.refetch()} />
      ) : (
        <Flex gap="middle" wrap>
          <Link to="/workspaces?filter=ACTIVE">
            <StatCard label="Active Workspaces" value={overview.data.active} />
          </Link>
          <Link to="/workspaces?filter=SUSPENDED">
            <StatCard label="Suspended Workspaces" value={overview.data.suspended} />
          </Link>
          <Link to="/workspaces?filter=PROBLEM">
            <StatCard label="Failing Workspaces" value={figure(overview.data.failing)} />
          </Link>
          <Link to="/signups">
            <StatCard label="Sign-ups waiting" value={overview.data.pendingSignups} />
          </Link>
        </Flex>
      )}
    </Flex>
  );
}

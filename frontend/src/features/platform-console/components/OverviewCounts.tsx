/** Counts by status and Sign-ups waiting, on top of the Workspaces (STORY-006). */
import { Flex } from 'antd';
import { Link } from 'react-router';
import { ErrorState, LoadingState, StatCard } from '@/shared/ui';
import { figure } from '../hooks/workspace-load';
import { useConsoleOverview } from '../hooks/useWorkspaceLoad';

export function OverviewCounts() {
  const overview = useConsoleOverview();

  if (overview.isPending) return <LoadingState />;
  if (overview.isError) {
    return <ErrorState error={overview.error} onRetry={() => void overview.refetch()} />;
  }
  return (
    <Flex gap="middle" wrap>
      <Link to="/workspaces?status=ACTIVE">
        <StatCard label="Active Workspaces" value={overview.data.active} />
      </Link>
      <Link to="/workspaces?status=SUSPENDED">
        <StatCard label="Suspended Workspaces" value={overview.data.suspended} />
      </Link>
      <Link to="/workspaces?health=FAILING">
        <StatCard label="Failing Workspaces" value={figure(overview.data.failing)} />
      </Link>
      <Link to="/signups">
        <StatCard label="Sign-ups waiting" value={overview.data.pendingSignups} />
      </Link>
      <Link to="/signups">
        <StatCard label="Sign-ups need action" value={overview.data.signupsNeedAction} />
      </Link>
    </Flex>
  );
}

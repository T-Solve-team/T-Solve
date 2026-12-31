/** Counts by status and Sign-ups waiting, on top of the Workspaces (STORY-006). */
import { Link } from 'react-router';
import { ErrorState, LoadingState, StatCard } from '@/shared/ui';
import { figure } from '../hooks/workspace-load';
import { useConsoleOverview } from '../hooks/useWorkspaceLoad';
import styles from './OverviewCounts.module.css';

type OverviewCountsProps = {
  /** The page already shows an error box, whose Try again reloads the counts too (BUG-803). */
  hidesError?: boolean;
};

export function OverviewCounts({ hidesError = false }: OverviewCountsProps) {
  const overview = useConsoleOverview();

  if (overview.isPending) return <LoadingState />;
  // A failed refresh keeps the last numbers (AC-006.3), so only a first load without data is an error.
  if (overview.data === undefined) {
    return hidesError ? null : (
      <ErrorState
        sectionName="Platform overview"
        error={overview.error}
        onRetry={() => void overview.refetch()}
      />
    );
  }
  return (
    <div className={styles.counts}>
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
    </div>
  );
}

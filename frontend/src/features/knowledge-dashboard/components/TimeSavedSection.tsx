import { Flex, Typography } from 'antd';
import type { DashboardIssueAssist } from '@/shared/api';
import { msg } from '@/shared/messages';
import { EmptyState, SectionCard, StatCard } from '@/shared/ui';
import { dashboardFormulas, dashboardMessages } from '../catalog';
import styles from './DashboardFigures.module.css';

type TimeSavedSectionProps = {
  issueAssist?: DashboardIssueAssist | null;
  latestRun?: string | null;
};

export function TimeSavedSection({ issueAssist, latestRun }: TimeSavedSectionProps) {
  return (
    <SectionCard title="Resolution time">
      {!issueAssist || latestRun === undefined ? (
        <EmptyState />
      ) : latestRun === null ? (
        <Typography.Text>{dashboardMessages.MSG_NEW_DASHBOARD_4}</Typography.Text>
      ) : (
        <TimeSavedFigures figures={issueAssist} />
      )}
    </SectionCard>
  );
}

function TimeSavedFigures({ figures }: { figures: DashboardIssueAssist }) {
  const hasBaseline = figures.baselineStatus === 'AVAILABLE';
  const { mttrHours, resolvedIssues, baselineIssues, projectsWithoutBaseline } = figures;
  const baselineHours = hasBaseline ? figures.baselineMttrHours : null;
  const reduction = hasBaseline ? figures.mttrReduction : null;
  const hoursSaved = hasBaseline ? figures.hoursSaved : null;
  const maxHours = Math.max(baselineHours ?? 0, mttrHours ?? 0);
  const wholeScopeHasBaseline = hasBaseline && projectsWithoutBaseline.length === 0;

  return (
    <Flex vertical gap="middle">
      {hasBaseline ? (
        <Flex vertical gap="small">
          {hoursSaved === null ? (
            <>
              <Typography.Text type="secondary">
                {dashboardFormulas.hoursSaved.label}
              </Typography.Text>
              <Typography.Text>{msg('MSG04')}</Typography.Text>
            </>
          ) : (
            <StatCard
              label={dashboardFormulas.hoursSaved.label}
              value={`${hoursSaved.toFixed(1)} h`}
            />
          )}
          {hoursSaved !== null && wholeScopeHasBaseline && (
            <Typography.Text type="secondary">
              {figures.solvedAutomatically.numerator} Issues solved automatically
            </Typography.Text>
          )}
        </Flex>
      ) : (
        <Typography.Text>{dashboardMessages.MSG_NEW_DASHBOARD_1}</Typography.Text>
      )}
      {hasBaseline && (
        <MttrBar
          label={dashboardFormulas.baselineMttr.label}
          hours={baselineHours}
          count={baselineIssues}
          maxHours={maxHours}
          series={styles.closed}
        />
      )}
      <MttrBar
        label={dashboardFormulas.mttr.label}
        hours={mttrHours}
        count={resolvedIssues}
        maxHours={maxHours}
        series={styles.handed}
      />
      {hasBaseline && (
        <Flex vertical>
          <Typography.Text type="secondary">
            {dashboardFormulas.mttrReduction.label}
          </Typography.Text>
          {reduction === null ? (
            <Typography.Text>{msg('MSG04')}</Typography.Text>
          ) : (
            <>
              <Typography.Text className={styles.mid}>
                {Math.round(Math.abs(reduction) * 100)}% {reduction < 0 ? 'increase' : 'faster'}
              </Typography.Text>
              <Typography.Text type="secondary">
                {dashboardFormulas.baselineMttr.label} · {baselineIssues} Issues
                {wholeScopeHasBaseline &&
                  ` / ${dashboardFormulas.mttr.label} · ${resolvedIssues} Issues`}
              </Typography.Text>
            </>
          )}
        </Flex>
      )}
      {projectsWithoutBaseline.length > 0 && (
        <Flex wrap gap="small" align="center">
          <Typography.Text type="secondary">No baseline</Typography.Text>
          {projectsWithoutBaseline.map(({ projectId, name }) => (
            <span key={projectId} className={styles.tag}>
              {name}
            </span>
          ))}
        </Flex>
      )}
    </Flex>
  );
}

type MttrBarProps = {
  label: string;
  hours: number | null;
  count: number;
  maxHours: number;
  series?: string;
};

function MttrBar({ label, hours, count, maxHours, series }: MttrBarProps) {
  return (
    <Flex vertical gap="small">
      <Flex justify="space-between" align="baseline" gap="small" wrap>
        <Typography.Text type="secondary">
          {hours === null ? label : `${label} · ${count} Issues`}
        </Typography.Text>
        <Typography.Text className={styles.mid}>
          {hours === null ? msg('MSG04') : `${hours.toFixed(1)} h`}
        </Typography.Text>
      </Flex>
      {hours !== null && (
        <div className={styles.track} aria-hidden>
          <span
            className={series}
            style={{ width: `${maxHours > 0 ? (hours / maxHours) * 100 : 0}%` }}
          />
        </div>
      )}
    </Flex>
  );
}

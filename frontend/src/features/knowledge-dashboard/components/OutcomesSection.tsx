import { Flex, Typography } from 'antd';
import dayjs from 'dayjs';
import type { DashboardOutcomes } from '@/shared/api';
import { EmptyState, SectionCard, StatCard } from '@/shared/ui';
import { BarList } from './BarList';
import { ColumnChart } from './ColumnChart';
import styles from './DashboardFigures.module.css';
import { Share } from './Share';

const SERIES = ['Approved', 'Rejected', 'Changes requested'];

type OutcomesProps = { outcomes?: DashboardOutcomes | null };

export function SolutionStatusSection({ outcomes }: OutcomesProps) {
  return (
    <section aria-label="Solutions">
      <SectionCard title="Solutions">
        {outcomes ? (
          <dl className={styles.solutionCounts}>
            <div>
              <dt>Pending review</dt>
              <dd>{outcomes.pendingReview}</dd>
            </div>
            <div>
              <dt>Expired</dt>
              <dd>{outcomes.expired}</dd>
            </div>
            <div>
              <dt>Needs update</dt>
              <dd>{outcomes.needsUpdate}</dd>
            </div>
          </dl>
        ) : (
          <EmptyState />
        )}
      </SectionCard>
    </section>
  );
}

export function OutcomesSection({ outcomes }: OutcomesProps) {
  const hasDecisions =
    outcomes && outcomes.approved + outcomes.rejected + outcomes.changesRequested > 0;
  return (
    <SectionCard title="Solution outcomes">
      {hasDecisions ? (
        <Flex vertical gap="large">
          <div className={styles.stats}>
            <StatCard label="Approved" value={outcomes.approved} />
            <StatCard label="Rejected" value={outcomes.rejected} />
            <StatCard label="Changes requested" value={outcomes.changesRequested} />
          </div>
          <Share label="Approval rate" value={outcomes.approvalRate} />
          <Typography.Title level={3}>Per day</Typography.Title>
          <ColumnChart
            label="Outcomes per day"
            unit="Day"
            series={SERIES}
            bars={outcomes.perDay.map((day) => ({
              key: day.date,
              // A calendar date, not an instant: format it as is, without a timezone shift.
              label: dayjs(day.date).format('DD/MM/YYYY'),
              values: [day.approved, day.rejected, day.changesRequested],
            }))}
          />
          <Typography.Title level={3}>Per Project</Typography.Title>
          <BarList
            label="Outcomes per Project"
            series={SERIES}
            bars={outcomes.perProject.map((project) => ({
              key: project.projectId,
              label: project.name,
              values: [project.approved, project.rejected, project.changesRequested],
            }))}
          />
        </Flex>
      ) : (
        <EmptyState />
      )}
    </SectionCard>
  );
}

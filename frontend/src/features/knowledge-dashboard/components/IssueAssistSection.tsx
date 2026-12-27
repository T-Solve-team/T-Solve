import { Flex, Typography } from 'antd';
import type { DashboardIssueAssist, DashboardThreshold } from '@/shared/api';
import { formatDateTime } from '@/shared/lib';
import { msg } from '@/shared/messages';
import { DataTable, EmptyState, SectionCard, type DataTableColumn } from '@/shared/ui';
import { dashboardFormulas } from '../catalog';
import styles from './DashboardFigures.module.css';
import { RateFigure } from './RateFigure';

const outcomes = ['solvedAutomatically', 'closedNoResponse', 'handedToPerson', 'waiting'] as const;
const otherRates = ['accuracy', 'coverage', 'resolverUse'] as const;
const series = {
  solvedAutomatically: styles.solved,
  closedNoResponse: styles.closed,
  handedToPerson: styles.handed,
  waiting: styles.waiting,
};

/** A phone scrolls the table inside its card: narrower columns break a date in two (BUG-699). */
const THRESHOLDS_WIDTH = 440;

const thresholdColumns: DataTableColumn<DashboardThreshold>[] = [
  { key: 'project', title: 'Project', dataIndex: 'name', ellipsis: false },
  { key: 'threshold', title: 'Confidence threshold', dataIndex: 'threshold', ellipsis: false },
  {
    key: 'changes',
    title: 'Threshold changes',
    ellipsis: false,
    render: (_, { changes }) =>
      changes.length === 0 ? (
        msg('MSG04')
      ) : (
        <Flex vertical gap="small">
          {changes.map(({ at, from, to }) => (
            <span key={`${at}-${from}-${to}`}>
              {formatDateTime(at)} · {from} → {to}
            </span>
          ))}
        </Flex>
      ),
  },
];

export function IssueAssistSection({ issueAssist }: { issueAssist?: DashboardIssueAssist | null }) {
  return (
    <SectionCard title="What Issue Assist did">
      {issueAssist ? <IssueAssistFigures figures={issueAssist} /> : <EmptyState />}
    </SectionCard>
  );
}

function IssueAssistFigures({ figures }: { figures: DashboardIssueAssist }) {
  const total = figures.withAutomaticComment;
  const availableOutcomes = outcomes.filter((key) => figures[key].value !== null);
  return (
    <Flex vertical gap="middle">
      <div>
        <span className={styles.denominator}>{total} Issues</span>
      </div>
      {availableOutcomes.length > 0 && (
        <div
          className={`${styles.track} ${styles.stack}`}
          role="img"
          aria-label={availableOutcomes
            .map((key) => `${dashboardFormulas[key].label} ${figures[key].numerator}`)
            .join(', ')}
        >
          {availableOutcomes
            .filter((key) => figures[key].numerator > 0)
            .map((key) => (
              <span
                key={key}
                className={`${styles.segment} ${series[key]}`}
                style={{ width: `${(figures[key].numerator / total) * 100}%` }}
                aria-hidden
              >
                {figures[key].numerator}
              </span>
            ))}
        </div>
      )}
      <div className={styles.legend}>
        {outcomes.map((key) => {
          const { label } = dashboardFormulas[key];
          const { numerator, denominator, value } = figures[key];
          return (
            <Flex key={key} vertical role="group" aria-label={label}>
              <Typography.Text>
                <span className={`${styles.swatch} ${series[key]}`} aria-hidden />
                {label}
              </Typography.Text>
              {value === null ? (
                <Typography.Text>{msg('MSG04')}</Typography.Text>
              ) : (
                <Flex gap="small" wrap align="baseline">
                  <Typography.Text className={styles.mid}>
                    {Math.round(value * 100)}%
                  </Typography.Text>
                  <Typography.Text type="secondary">
                    {numerator} ÷ {denominator}
                  </Typography.Text>
                </Flex>
              )}
            </Flex>
          );
        })}
      </div>
      <div className={styles.rates}>
        {otherRates.map((key) => (
          <RateFigure key={key} label={dashboardFormulas[key].label} rate={figures[key]} />
        ))}
      </div>
      <DataTable
        label="Confidence threshold"
        columns={thresholdColumns}
        rows={figures.thresholds}
        rowKey={(project) => project.projectId}
        scrollX={THRESHOLDS_WIDTH}
      />
    </Flex>
  );
}

import { Flex, Typography } from 'antd';
import type { DashboardFeedback, DashboardRatedTicket } from '@/shared/api';
import { paths } from '@/shared/routing';
import {
  cells,
  DataTable,
  EmptyState,
  SectionCard,
  StatCard,
  type DataTableColumn,
} from '@/shared/ui';
import styles from './DashboardFigures.module.css';
import { Share } from './Share';

type FeedbackSectionProps = {
  feedback: DashboardFeedback;
  /** Only a Project Manager may open the Ticket Detail from the dashboard. */
  canOpenTickets: boolean;
};

/** The three figures (380 px) and 300 px for the title: a phone scrolls the table, not the page (BUG-690). */
const TABLE_WIDTH = 680;

function ticketColumns(canOpenTickets: boolean): DataTableColumn<DashboardRatedTicket>[] {
  return [
    {
      key: 'title',
      title: 'Ticket',
      render: (_, row) =>
        canOpenTickets
          ? cells.link(paths.ticketDetail(row.ticketId), row.title)
          : cells.text(row.title),
    },
    { key: 'helpful', title: 'Helpful', width: 120, render: (_, row) => row.helpful },
    { key: 'notHelpful', title: 'Not helpful', width: 120, render: (_, row) => row.notHelpful },
    {
      key: 'helpfulRate',
      title: 'Helpful rate',
      width: 140,
      render: (_, row) => `${Math.round(row.helpfulRate * 100)}%`,
    },
  ];
}

export function FeedbackSection({ feedback, canOpenTickets }: FeedbackSectionProps) {
  const columns = ticketColumns(canOpenTickets);
  return (
    <SectionCard title="Reuse & feedback">
      {feedback.helpful + feedback.notHelpful === 0 ? (
        <EmptyState />
      ) : (
        <Flex vertical gap="large">
          <div className={styles.stats}>
            <StatCard label="Helpful" value={feedback.helpful} />
            <StatCard label="Not helpful" value={feedback.notHelpful} />
          </div>
          <Share label="Helpful rate" value={feedback.helpfulRate} />
          <Typography.Title level={3}>Top 5 tickets</Typography.Title>
          <DataTable
            label="Top 5 tickets"
            columns={columns}
            rows={feedback.topRated}
            rowKey={(row) => row.ticketId}
            scrollX={TABLE_WIDTH}
          />
          <Typography.Title level={3}>Bottom 5 tickets</Typography.Title>
          <DataTable
            label="Bottom 5 tickets"
            columns={columns}
            rows={feedback.lowestRated}
            rowKey={(row) => row.ticketId}
            scrollX={TABLE_WIDTH}
          />
        </Flex>
      )}
    </SectionCard>
  );
}

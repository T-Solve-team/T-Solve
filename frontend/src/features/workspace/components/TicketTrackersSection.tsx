import { Button, Flex, Typography } from 'antd';
import type { WorkspaceInfo } from '@/shared/api';
import { cells, DataTable, SectionCard, type DataTableColumn } from '@/shared/ui';
import { trackerDetailPath, trackersOf, type TrackerRow } from '../lib/trackers';
import styles from './TicketTrackersSection.module.css';

const COLUMNS: DataTableColumn<TrackerRow>[] = [
  {
    key: 'tracker',
    title: 'Tracker',
    render: (_, tracker) => (
      <Flex vertical>
        {cells.link(trackerDetailPath(tracker.id), tracker.name)}
        <Typography.Text type="secondary" className={styles.site}>
          {tracker.siteUrl}
        </Typography.Text>
      </Flex>
    ),
  },
  {
    key: 'status',
    title: 'Status',
    width: 200,
    render: (_, tracker) => (
      <Flex gap="small" wrap>
        {cells.tag(tracker.isConnected ? 'CONNECTED' : 'NOT_CONNECTED')}
        {tracker.isUpdateAvailable && cells.tag('UPDATE_AVAILABLE')}
      </Flex>
    ),
  },
  {
    key: 'lastUpdate',
    title: 'Last update',
    width: 200,
    render: (_, tracker) => cells.dateTime(tracker.lastUpdate),
  },
  {
    // Only an admin of the Jira site can install, update or remove the app, and only in Jira (STORY-024).
    key: 'action',
    title: 'Action',
    width: 180,
    ellipsis: false,
    render: (_, { action }) =>
      action ? (
        <Button href={action.url} target="_blank" rel="noopener noreferrer">
          {action.label}
        </Button>
      ) : (
        '—'
      ),
  },
];

type TicketTrackersSectionProps = { workspace: WorkspaceInfo };

/** 2.2 "Ticket trackers" section (workspace STORY-015, STORY-024): one row per connected tracker. */
export function TicketTrackersSection({ workspace }: TicketTrackersSectionProps) {
  return (
    <SectionCard title="Ticket trackers">
      <div className={styles.trackers}>
        <DataTable<TrackerRow>
          label="Ticket trackers"
          columns={COLUMNS}
          rows={trackersOf(workspace)}
          rowKey={(tracker) => tracker.id}
          stacked
        />
      </div>
    </SectionCard>
  );
}

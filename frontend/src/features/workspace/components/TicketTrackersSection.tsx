import { Flex, Typography } from 'antd';
import type { WorkspaceInfo } from '@/shared/api';
import { cells, DataTable, SectionCard, type DataTableColumn } from '@/shared/ui';
import { trackerDetailPath, trackersOf, type TrackerRow } from '../lib/trackers';

const COLUMNS: DataTableColumn<TrackerRow>[] = [
  {
    key: 'tracker',
    title: 'Tracker',
    render: (_, tracker) => (
      <Flex vertical>
        {cells.link(trackerDetailPath(tracker.id), tracker.name)}
        <Typography.Text type="secondary">{tracker.siteUrl}</Typography.Text>
      </Flex>
    ),
  },
  {
    key: 'status',
    title: 'Status',
    render: (_, tracker) => (tracker.isConnected ? 'Connected' : 'Not connected'),
  },
  {
    key: 'lastUpdate',
    title: 'Last update',
    render: (_, tracker) => cells.dateTime(tracker.lastUpdate) || '—',
  },
];

type TicketTrackersSectionProps = { workspace: WorkspaceInfo };

/** 2.2 "Ticket trackers" section (workspace STORY-015, KAN-494): one row per connected tracker. */
export function TicketTrackersSection({ workspace }: TicketTrackersSectionProps) {
  return (
    <SectionCard title="Ticket trackers">
      <DataTable<TrackerRow>
        label="Ticket trackers"
        columns={COLUMNS}
        rows={trackersOf(workspace)}
        rowKey={(tracker) => tracker.id}
      />
    </SectionCard>
  );
}

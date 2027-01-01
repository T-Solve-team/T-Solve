import { Descriptions, Flex, Typography } from 'antd';
import { formatDateTime } from '@/shared/lib/date';
import { DetailModal, StatusTag } from '@/shared/ui';
import { isHttpsUrl, type TrackerRow } from '../lib/trackers';

type TrackerDetailModalProps = { tracker: TrackerRow; onClose: () => void };

/** 2.2 Tracker Detail (popup, read-only) — workspace STORY-015 (KAN-494). */
export function TrackerDetailModal({ tracker, onClose }: TrackerDetailModalProps) {
  return (
    <DetailModal isOpen title="Tracker Detail" onClose={onClose}>
      <Descriptions
        column={1}
        items={[
          { key: 'tracker', label: 'Tracker', children: tracker.name },
          {
            key: 'site',
            label: 'Site address',
            children: isHttpsUrl(tracker.siteUrl) ? (
              <Typography.Link href={tracker.siteUrl} target="_blank" rel="noopener noreferrer">
                {tracker.siteUrl}
              </Typography.Link>
            ) : (
              tracker.siteUrl
            ),
          },
          {
            key: 'jiraApp',
            label: 'Jira App',
            children: tracker.isConnected ? (
              <StatusTag status="CONNECTED" />
            ) : (
              <Flex vertical align="start">
                <StatusTag status="NOT_CONNECTED" />
                <Typography.Text type="secondary">
                  Install the T-Solve Jira App on this Jira site.
                </Typography.Text>
              </Flex>
            ),
          },
          {
            key: 'version',
            label: 'Version',
            children: tracker.isUpdateAvailable ? (
              <Flex vertical align="start">
                <Flex gap="small" align="center">
                  {tracker.version ?? '—'}
                  <StatusTag status="UPDATE_AVAILABLE" />
                </Flex>
                <Typography.Text type="secondary">
                  A Jira admin can update it in Jira.
                </Typography.Text>
              </Flex>
            ) : (
              (tracker.version ?? '—')
            ),
          },
          {
            key: 'lastUpdate',
            label: 'Last update',
            children: formatDateTime(tracker.lastUpdate) || '—',
          },
        ]}
      />
    </DetailModal>
  );
}

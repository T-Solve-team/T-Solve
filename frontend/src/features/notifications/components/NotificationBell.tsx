import { BellOutlined } from '@ant-design/icons';
import { Button, Divider, Flex, Popover, Typography } from 'antd';
import { useState } from 'react';
import { Link } from 'react-router';
import { useGetUnreadNotificationCount, useListNotifications } from '@/shared/api';
import { paths } from '@/shared/routing';
import { EmptyState, ErrorState, LoadingState } from '@/shared/ui';
import { useNotificationStream } from '../hooks/useNotificationStream';
import { useOpenNotification } from '../hooks/useNotificationActions';
import styles from './NotificationBell.module.css';
import { NotificationItem } from './NotificationItem';

/** The bell shows the five newest notifications (N6, AC-002.4). */
const BELL_PAGE_SIZE = 5;
/** Counts above this show as "99+" (AC-002.2). */
const BADGE_CAP = 99;

/** Header bell: unread badge and a dropdown with the newest five notifications (AC-002.2, AC-002.4). */
export function NotificationBell() {
  const [open, setOpen] = useState(false);
  useNotificationStream();
  // A failed count keeps the last one shown and shows no error (AC-002.5): only `data` is read.
  const unread = useGetUnreadNotificationCount().data?.count ?? 0;
  const label = unread > BADGE_CAP ? `${BADGE_CAP}+` : String(unread);

  return (
    <Popover
      trigger="click"
      placement="bottomRight"
      open={open}
      onOpenChange={setOpen}
      content={<BellPanel open={open} onClose={() => setOpen(false)} />}
    >
      <Button
        type="text"
        className={styles.bell}
        aria-label={unread > 0 ? `Notifications, ${label} unread` : 'Notifications'}
        aria-haspopup="dialog"
        aria-expanded={open}
        icon={<BellOutlined />}
      >
        {unread > 0 && <span className={styles.badge}>{label}</span>}
      </Button>
    </Popover>
  );
}

function BellPanel({ open, onClose }: { open: boolean; onClose: () => void }) {
  const openNotification = useOpenNotification();
  const newest = useListNotifications(
    { page: 0, size: BELL_PAGE_SIZE },
    { query: { enabled: open, staleTime: 0 } },
  );
  const rows = newest.data?.content ?? [];

  return (
    <div role="dialog" aria-label="Notifications" className={styles.panel}>
      <Typography.Text strong>Notifications</Typography.Text>
      <div className={styles.list}>
        {newest.isError && newest.data === undefined ? (
          <ErrorState error={newest.error} onRetry={() => void newest.refetch()} />
        ) : newest.data === undefined ? (
          <LoadingState />
        ) : rows.length === 0 ? (
          <EmptyState />
        ) : (
          <Flex vertical gap="small">
            {rows.map((row) => (
              <NotificationItem
                key={row.id}
                notification={row}
                onOpen={(notification) => {
                  onClose();
                  openNotification(notification);
                }}
              />
            ))}
          </Flex>
        )}
      </div>
      <Divider />
      <Link to={paths.notifications} onClick={onClose}>
        See all
      </Link>
    </div>
  );
}

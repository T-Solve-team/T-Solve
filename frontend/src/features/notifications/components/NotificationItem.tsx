import { Button, Flex, Typography } from 'antd';
import type { Notification } from '@/shared/api';
import styles from './NotificationItem.module.css';
import { formatAge, hasInAppScreen, notificationHeadline } from './notification-text';

type NotificationItemProps = {
  notification: Notification;
  /** Opens the target (mark as read, then navigate). Without it, or without a screen, the headline is plain text. */
  onOpen?: (notification: Notification) => void;
  /** The clock of the age text; tests fix it. */
  now?: number;
};

/** One notification: sentence with target title, the sender's text and the age, all plain text (AC-003.4). */
export function NotificationItem({ notification, onOpen, now }: NotificationItemProps) {
  const headline = notificationHeadline(notification);
  const isUnread = notification.readAt === null;
  return (
    <Flex gap="small" align="start" className={isUnread ? styles.unread : styles.item}>
      {/* A read row keeps the dot's space, so the texts of all rows line up. */}
      <span
        role={isUnread ? 'img' : undefined}
        aria-label={isUnread ? 'Unread' : undefined}
        className={styles.dot}
      />
      <Flex vertical className={styles.headline}>
        {onOpen && hasInAppScreen(notification) ? (
          <Button type="link" className={styles.open} onClick={() => onOpen(notification)}>
            {headline}
          </Button>
        ) : (
          <Typography.Text strong={isUnread}>{headline}</Typography.Text>
        )}
        {notification.text && (
          <Typography.Text className={styles.sub}>{notification.text}</Typography.Text>
        )}
        <Typography.Text className={styles.age}>
          {formatAge(notification.createdAt, now)}
        </Typography.Text>
      </Flex>
    </Flex>
  );
}

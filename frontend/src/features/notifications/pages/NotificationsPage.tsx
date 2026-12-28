/** Notifications — the list of the signed-in user's notifications (spec notification STORY-003). */
import { CheckOutlined } from '@ant-design/icons';
import { Button, Flex, Pagination, Segmented, Tooltip } from 'antd';
import { useListNotifications, type Notification } from '@/shared/api';
import { PAGE_SIZE } from '@/shared/lib';
import { useListSearchParams } from '@/shared/routing';
import { EmptyState, ErrorState, LoadingState } from '@/shared/ui';
import { NotificationItem } from '../components/NotificationItem';
import { useMarkAllRead, useMarkRead, useOpenNotification } from '../hooks/useNotificationActions';
import styles from './NotificationsPage.module.css';

const FILTERS = [
  { label: 'Unread', value: 'unread' },
  { label: 'All', value: 'all' },
] as const;

export default function NotificationsPage() {
  const list = useListSearchParams({ field: 'createdAt', order: 'desc' });
  const unreadOnly = list.getFilter('filter') === 'unread';
  const query = useListNotifications({
    unread: unreadOnly ? true : undefined,
    page: list.page - 1,
    size: PAGE_SIZE,
  });
  const markAll = useMarkAllRead();
  const markOne = useMarkRead();
  const open = useOpenNotification();

  const rows: Notification[] = query.data?.content ?? [];

  return (
    <div className={styles.frame}>
      <Flex align="center" justify="space-between" gap="middle" wrap className={styles.toolbar}>
        <Segmented
          options={FILTERS.map((filter) => ({ ...filter }))}
          value={unreadOnly ? 'unread' : 'all'}
          onChange={(value) => list.setFilter('filter', value === 'unread' ? 'unread' : null)}
        />
        <Button loading={markAll.isPending} onClick={() => markAll.mutate()}>
          Mark all as read
        </Button>
      </Flex>
      {query.isError ? (
        <ErrorState error={query.error} onRetry={() => void query.refetch()} />
      ) : query.data === undefined ? (
        <LoadingState />
      ) : rows.length === 0 ? (
        <EmptyState />
      ) : (
        <>
          <div>
            {rows.map((row) => (
              <Flex
                key={row.id}
                align="start"
                justify="space-between"
                gap="middle"
                className={styles.row}
              >
                <NotificationItem notification={row} onOpen={open} />
                {row.readAt === null && (
                  <Tooltip title="Mark as read">
                    <Button
                      type="text"
                      icon={<CheckOutlined />}
                      aria-label={`Mark as read: ${row.targetTitle}`}
                      loading={markOne.isPending && markOne.variables.notificationId === row.id}
                      onClick={() => markOne.mutate({ notificationId: row.id })}
                    />
                  </Tooltip>
                )}
              </Flex>
            ))}
          </div>
          {query.data.page.totalPages > 1 && (
            <Pagination
              className={styles.pager}
              current={list.page}
              pageSize={PAGE_SIZE}
              total={query.data.page.totalElements}
              showSizeChanger={false}
              onChange={list.setPage}
            />
          )}
        </>
      )}
    </div>
  );
}

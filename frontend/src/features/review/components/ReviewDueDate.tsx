import { Flex } from 'antd';
import dayjs from 'dayjs';
import { APP_TIME_ZONE, formatDate, todayIn } from '@/shared/lib';
import { StatusTag } from '@/shared/ui';

/** The review due date without a time, tagged while the printed date is today in the Workspace's zone (AC-001.9, AC-001.10). */
export function ReviewDueDate({
  value,
  timeZone = APP_TIME_ZONE,
}: {
  value: string;
  timeZone?: string;
}) {
  const date = dayjs(value);
  const isDueToday =
    date.isValid() && date.tz(APP_TIME_ZONE).format('YYYY-MM-DD') === todayIn(timeZone);
  return (
    <Flex gap="small" align="center" wrap>
      <span>{formatDate(value)}</span>
      {isDueToday && <StatusTag status="DUE_TODAY" />}
    </Flex>
  );
}

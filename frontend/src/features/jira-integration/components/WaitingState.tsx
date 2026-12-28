import { Flex, Typography } from 'antd';
import { StatusTag } from '@/shared/ui';

/** Waiting to complete: the tag, its reason below (AC-015.6). */
export function WaitingState({ reason }: { reason: string | null }) {
  return (
    <Flex vertical gap={4} align="start">
      <StatusTag status="WAITING_TO_COMPLETE" />
      {reason && <Typography.Text type="secondary">{reason}</Typography.Text>}
    </Flex>
  );
}

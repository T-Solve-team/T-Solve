import { Flex, Typography } from 'antd';
import type { WikiIndexStatus } from '@/shared/api';
import { StatusTag } from '@/shared/ui';
import { indexStatusTags } from '../indexStatus';

const RETRY_NOTE = 'T-Solve retries automatically for about a day.';

/** The index tag, plus why it failed: the worker retries a failed run on its own. `compact` fits a list row. */
export function WikiIndexState({
  status,
  error,
  compact = false,
}: {
  status: WikiIndexStatus;
  error?: string | null;
  compact?: boolean;
}) {
  const tag = <StatusTag status={indexStatusTags[status]} />;
  if (status !== 'FAILED') return tag;
  const reason = error ?? 'Indexing failed.';
  if (compact) {
    return (
      <Flex gap={4} align="center" wrap title={RETRY_NOTE}>
        {tag}
        <Typography.Text type="danger">{reason}</Typography.Text>
      </Flex>
    );
  }
  return (
    <Flex vertical gap={4} align="start">
      {tag}
      <Typography.Text type="danger">{reason}</Typography.Text>
      <Typography.Text type="secondary">{RETRY_NOTE}</Typography.Text>
    </Flex>
  );
}

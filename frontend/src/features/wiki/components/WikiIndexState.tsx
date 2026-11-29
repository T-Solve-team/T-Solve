import { Flex, Typography } from 'antd';
import type { WikiIndexStatus } from '@/shared/api';
import { StatusTag } from '@/shared/ui';
import { indexStatusTags } from '../indexStatus';

/** The index tag, plus why it failed: the worker retries a failed run on its own. */
export function WikiIndexState({
  status,
  error,
}: {
  status: WikiIndexStatus;
  error?: string | null;
}) {
  const tag = <StatusTag status={indexStatusTags[status]} />;
  if (status !== 'FAILED') return tag;
  return (
    <Flex vertical gap={4} align="start">
      {tag}
      <Typography.Text type="danger">{error ?? 'Indexing failed.'}</Typography.Text>
      <Typography.Text type="secondary">
        T-Solve retries automatically for about a day.
      </Typography.Text>
    </Flex>
  );
}

import { Button, Flex, Typography } from 'antd';
import { useState } from 'react';
import { Link } from 'react-router';
import { useGetReviewTicketDetail, type TicketVersionSummary } from '@/shared/api';
import { formatDateTime } from '@/shared/lib';
import { paths } from '@/shared/routing';
import { StatusTag } from '@/shared/ui';
import { VersionCompare } from './VersionCompare';
import styles from './VersionList.module.css';

const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

function defaultComparePair(
  versions: TicketVersionSummary[],
  currentTicketId: string,
  replacesTicketId: string | null | undefined,
): [string, string] {
  const first = versions[0]?.ticketId ?? currentTicketId;
  const last = versions[versions.length - 1]?.ticketId ?? currentTicketId;
  const rightId = currentTicketId === first ? last : currentTicketId;
  const rightIndex = versions.findIndex((item) => item.ticketId === rightId);
  const replacesVisible =
    replacesTicketId && versions.some((item) => item.ticketId === replacesTicketId)
      ? replacesTicketId
      : undefined;
  const leftId =
    replacesVisible ?? (rightIndex > 0 ? versions[rightIndex - 1]?.ticketId : undefined) ?? first;
  return [leftId, rightId];
}

/** Lists visible versions of a Ticket chain oldest first with side-by-side comparison (AC-013.15). */
export function VersionList({ ticketId }: { ticketId: string }) {
  const detail = useGetReviewTicketDetail(ticketId, {
    query: { enabled: UUID_PATTERN.test(ticketId) },
  });
  const [isComparing, setIsComparing] = useState(false);
  const ticket = detail.data;
  const versions = ticket?.versions ?? [];

  if (!ticket || detail.isError || versions.length <= 1) {
    return null;
  }

  const [initialLeftId, initialRightId] = defaultComparePair(
    versions,
    ticket.ticketId,
    ticket.replacesTicketId,
  );

  return (
    <section>
      <h2 className={styles.title}>Versions</h2>
      <Flex vertical gap="large">
        <ul className={styles.list}>
          {versions.map((item) => {
            const isCurrent = item.ticketId === ticket.ticketId;
            return (
              <li key={item.ticketId} className={styles.item}>
                {isCurrent ? (
                  <Typography.Text strong>{`Version ${item.version} (Current)`}</Typography.Text>
                ) : (
                  <Link to={paths.ticketDetail(item.ticketId)}>{`Version ${item.version}`}</Link>
                )}
                <StatusTag status={item.status} />
                <Typography.Text>{item.writer ?? '—'}</Typography.Text>
                <Typography.Text type="secondary">{formatDateTime(item.createdAt)}</Typography.Text>
              </li>
            );
          })}
        </ul>
        {isComparing ? (
          <VersionCompare
            key={`${initialLeftId}-${initialRightId}`}
            versions={versions}
            initialLeftId={initialLeftId}
            initialRightId={initialRightId}
          />
        ) : (
          <div>
            <Button onClick={() => setIsComparing(true)}>Compare versions</Button>
          </div>
        )}
      </Flex>
    </section>
  );
}

import { LikeOutlined } from '@ant-design/icons';
import { Flex, Typography } from 'antd';
import { Link } from 'react-router';
import type { TicketSearchResult } from '@/shared/api';
import { formatDateTime } from '@/shared/lib';
import { paths } from '@/shared/routing';
import { StatusTag } from '@/shared/ui';
import { SOLUTION_SCOPE_LABELS } from '../model';
import styles from './SearchResults.module.css';

/**
 * One result of the Solutions search (AC-002.7, AC-002.8, AC-002.14, AC-002.15, AC-002.17):
 * every API text is rendered as React text, never HTML.
 */
export function SearchResultCard({ result }: { result: TicketSearchResult }) {
  const resolved = result.resolvedAt === null ? '—' : formatDateTime(result.resolvedAt);
  const isNeedsUpdate = result.status === 'NEEDS_UPDATE';

  return (
    <article className={styles.card}>
      <Flex align="center" gap="small" wrap>
        <Link to={paths.ticketDetail(result.ticketId)} className={styles.title}>
          {result.title}
        </Link>
        {isNeedsUpdate && <StatusTag status="NEEDS_UPDATE" />}
      </Flex>
      <Flex align="baseline" gap="small" wrap>
        <Typography.Text type="secondary">
          {`${result.project.name} · ${result.department.name} · ${SOLUTION_SCOPE_LABELS[result.solutionScope]} · Resolved ${resolved}`}
        </Typography.Text>
        {result.helpfulRate !== null && ( // null = no Feedback yet: no rate (decision Q4, AC-002.8)
          <Typography.Text type="secondary" className={styles.helpful}>
            <LikeOutlined aria-hidden /> {`${result.helpfulRate}% helpful (${result.ratingCount})`}
          </Typography.Text>
        )}
      </Flex>
      {isNeedsUpdate && (
        <Typography.Text type="warning">This Solution may be outdated or wrong</Typography.Text>
      )}
      <p className={styles.excerpt}>{result.excerpt}</p>
    </article>
  );
}

import { Flex, Select, Typography } from 'antd';
import { useState } from 'react';
import {
  useGetReviewTicketDetail,
  type ReviewSolution,
  type TicketVersionSummary,
} from '@/shared/api';
import { wordDiff, type DiffSegment } from '@/shared/lib';
import { ErrorState, LoadingState } from '@/shared/ui';
import styles from './VersionCompare.module.css';

const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

const SECTIONS: { key: keyof ReviewSolution; label: string }[] = [
  { key: 'symptoms', label: 'Symptoms' },
  { key: 'rootCause', label: 'Root cause' },
  { key: 'resolutionSteps', label: 'Resolution steps' },
  { key: 'workaround', label: 'Workaround' },
  { key: 'scope', label: 'Scope' },
];

function renderSide(segments: DiffSegment[], side: 'left' | 'right') {
  return segments.map((segment, index) => {
    if (segment.kind === 'same') {
      return <span key={index}>{segment.text}</span>;
    }
    if (side === 'left' && segment.kind === 'removed') {
      return (
        <del key={index} className={styles.removed}>
          {segment.text}
        </del>
      );
    }
    if (side === 'right' && segment.kind === 'added') {
      return (
        <ins key={index} className={styles.added}>
          {segment.text}
        </ins>
      );
    }
    return null;
  });
}

type VersionCompareProps = {
  versions: TicketVersionSummary[];
  initialLeftId: string;
  initialRightId: string;
};

/** Side-by-side Solution comparison of two chosen versions with word-level diff (T7, AC-013.15). */
export function VersionCompare({ versions, initialLeftId, initialRightId }: VersionCompareProps) {
  const [leftId, setLeftId] = useState(initialLeftId);
  const [rightId, setRightId] = useState(initialRightId);

  const left = useGetReviewTicketDetail(leftId, {
    query: { enabled: UUID_PATTERN.test(leftId) },
  });
  const right = useGetReviewTicketDetail(rightId, {
    query: { enabled: UUID_PATTERN.test(rightId) },
  });

  const options = versions.map((item) => ({
    value: item.ticketId,
    label: `Version ${item.version}`,
  }));

  return (
    <Flex vertical gap="middle" data-testid="version-compare">
      <Flex gap="middle" wrap align="center">
        <Flex gap="small" align="center">
          <Typography.Text strong>Compare</Typography.Text>
          <Select
            aria-label="Base version"
            className={styles.select}
            value={leftId}
            options={options}
            onChange={setLeftId}
          />
        </Flex>
        <Flex gap="small" align="center">
          <Typography.Text strong>with</Typography.Text>
          <Select
            aria-label="Compared version"
            className={styles.select}
            value={rightId}
            options={options}
            onChange={setRightId}
          />
        </Flex>
      </Flex>

      {left.isError ? (
        <ErrorState
          sectionName="Base version"
          error={left.error}
          onRetry={() => void left.refetch()}
        />
      ) : right.isError ? (
        <ErrorState
          sectionName="Compared version"
          error={right.error}
          onRetry={() => void right.refetch()}
        />
      ) : left.isPending || right.isPending ? (
        <LoadingState />
      ) : (
        <Flex vertical gap="middle">
          {SECTIONS.map(({ key, label }) => {
            const leftText = left.data.solution[key] ?? '';
            const rightText = right.data.solution[key] ?? '';
            const segments = wordDiff(leftText, rightText);
            return (
              <Flex key={key} vertical gap="small">
                <Typography.Text strong>{label}</Typography.Text>
                <div className={styles.grid}>
                  <div className={styles.cell}>{leftText ? renderSide(segments, 'left') : '—'}</div>
                  <div className={styles.cell}>
                    {rightText ? renderSide(segments, 'right') : '—'}
                  </div>
                </div>
              </Flex>
            );
          })}
        </Flex>
      )}
    </Flex>
  );
}

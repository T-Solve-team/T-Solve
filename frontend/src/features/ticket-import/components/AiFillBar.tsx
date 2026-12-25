import { Button, Flex, Progress, Typography } from 'antd';
import type { ImportPreviewResponse } from '@/shared/api';
import { useAiFill } from '../hooks/useAiFill';
import styles from './AiFillBar.module.css';

type AiFillBarProps = {
  previewId: number;
  preview: Pick<ImportPreviewResponse, 'aiFill' | 'aiFillEligibleCount'>;
};

/** AI fill of a preview without Solutions (STORY-019): the start button and, while it runs, the progress and Stop. */
export function AiFillBar({ previewId, preview: { aiFill, aiFillEligibleCount } }: AiFillBarProps) {
  const { start, stop } = useAiFill(previewId);
  const isRunning = aiFill?.status === 'RUNNING';
  return (
    <Flex gap="small" align="center">
      <Button
        disabled={isRunning || !aiFillEligibleCount}
        loading={start.isPending}
        onClick={() => start.mutate({ previewId })}
      >
        AI fill
      </Button>
      {isRunning && (
        <>
          <Typography.Text className={styles.progressText}>
            AI drafting {aiFill.done} / {aiFill.total}
          </Typography.Text>
          <Progress
            aria-label="AI fill progress"
            percent={Math.round((aiFill.done / aiFill.total) * 100)}
            showInfo={false}
            size={[160, 8]}
          />
          <Button loading={stop.isPending} onClick={() => stop.mutate({ previewId })}>
            Stop
          </Button>
        </>
      )}
    </Flex>
  );
}

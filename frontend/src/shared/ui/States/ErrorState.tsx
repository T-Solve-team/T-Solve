import { ExclamationCircleOutlined } from '@ant-design/icons';
import { Button, Flex, Typography } from 'antd';
import type { ApiError } from '@/shared/api';
import { msg } from '@/shared/messages';
import styles from './States.module.css';

type ErrorStateProps = {
  /** Table label or title of a section that loads separately from the rest of the screen. */
  sectionName?: string;
  /** The failed query's error; its MSG code is shown (MSG08 for 403, MSG06 otherwise). */
  error?: ApiError | null;
  /**
   * Usually `() => void query.refetch()`. Pass it from the page — never call the query hook inside the
   * error view (a new observer of a failed query refetches it on mount: an endless loop, guideline 06 §5).
   */
  onRetry?: () => void;
  /** Only where a spec names the button otherwise (chatbot AC-002.8: "Retry"). */
  retryText?: string;
  isRetryDisabled?: boolean;
};

/** A data view that failed to load (guideline 05 C9). */
export function ErrorState({
  sectionName,
  error,
  onRetry,
  retryText = 'Try again',
  isRetryDisabled = false,
}: ErrorStateProps) {
  return (
    <Flex vertical align="center" justify="center" gap={12} className={styles.state} role="alert">
      <ExclamationCircleOutlined className={styles.errorIcon} aria-hidden />
      {sectionName && (
        <Typography.Text type="secondary" className={styles.message}>
          {msg('MSG_NEW_LOAD_1', { section_name: sectionName })}
        </Typography.Text>
      )}
      <Typography.Text type="secondary" className={styles.message}>
        {msg(error?.code ?? 'MSG06', error?.params)}
      </Typography.Text>
      {onRetry && (
        <Button disabled={isRetryDisabled} onClick={onRetry}>
          {retryText}
        </Button>
      )}
    </Flex>
  );
}

import { Drawer, Flex, Typography } from 'antd';
import dayjs from 'dayjs';
import { useGetSignupProgress, type SignupAttempt, type SignupReview } from '@/shared/api';
import { APP_TIME_ZONE, formatDateTime } from '@/shared/lib';
import { EmptyState, ErrorState, LoadingState } from '@/shared/ui';
import { failureOf, REVIEW_TEXTS, STEP_NAMES } from '../hooks/signup-review';
import styles from './SignupProgressDrawer.module.css';

const RESULTS = { SUCCEEDED: 'Succeeded', FAILED: 'Failed' };
const STEP_RESULTS = { RUNNING: 'Not finished', DONE: 'Done', FAILED: 'Failed' };

/** "0.4 s", "12 s", "1 min 5 s", or "—" for a step that has not ended. */
function duration(startedAt: string, endedAt: string | null): string {
  if (endedAt === null) return '—';
  const ms = dayjs(endedAt).diff(startedAt);
  if (ms < 1000) return `${(ms / 1000).toFixed(1)} s`;
  const seconds = Math.round(ms / 1000);
  return seconds < 60 ? `${seconds} s` : `${Math.floor(seconds / 60)} min ${seconds % 60} s`;
}

/** The Grafana log lines of an attempt or a step (AC-013.11). */
function LogLink({ url }: { url: string | null }) {
  return (
    url && (
      <Typography.Link href={url} target="_blank" rel="noreferrer">
        Open logs
      </Typography.Link>
    )
  );
}

/** One attempt: result, every step reached and, when it failed, what to do next (AC-013.5, AC-013.7). */
function Attempt({
  attempt,
  siteUrl,
  logRetentionDays,
  creating,
}: {
  attempt: SignupAttempt;
  siteUrl: string | null;
  logRetentionDays: number;
  /** Its Sign-up is being created and is not stuck. */
  creating: boolean;
}) {
  // An attempt with no end is running only while the creation still is (AC-013.9).
  const result =
    attempt.result === 'RUNNING'
      ? creating
        ? 'Running'
        : 'Not finished'
      : RESULTS[attempt.result];
  const failure = attempt.result === 'FAILED' ? failureOf(attempt) : null;
  const invitationFailed =
    attempt.result === 'SUCCEEDED' &&
    attempt.steps.some((step) => step.step === 7 && step.result === 'FAILED');
  return (
    <Flex vertical gap="small">
      <Typography.Title level={5}>
        {formatDateTime(attempt.startedAt)} · {result}
      </Typography.Title>
      <Typography.Text type="secondary">Reference: {attempt.referenceId}</Typography.Text>
      {attempt.logsExpired && (
        <Typography.Text type="secondary">
          Log lines are kept {logRetentionDays} days.
        </Typography.Text>
      )}
      <LogLink url={attempt.logUrl} />
      <ol className={styles.steps}>
        {attempt.steps.map((step) => (
          <li key={step.step}>
            <Flex wrap gap="small">
              <Typography.Text strong>{STEP_NAMES[step.step]}</Typography.Text>
              <Typography.Text type={step.result === 'FAILED' ? 'danger' : undefined}>
                {STEP_RESULTS[step.result]}
              </Typography.Text>
              <Typography.Text type="secondary">
                {dayjs(step.startedAt).tz(APP_TIME_ZONE).format('HH:mm:ss')} ·{' '}
                {duration(step.startedAt, step.endedAt)}
              </Typography.Text>
              <LogLink url={step.logUrl} />
            </Flex>
          </li>
        ))}
      </ol>
      {failure && (
        <>
          {attempt.failedStep !== null && (
            <Typography.Text type="danger">
              Failed step: {STEP_NAMES[attempt.failedStep]}
            </Typography.Text>
          )}
          <Typography.Text type="danger">{failure.sentence}</Typography.Text>
        </>
      )}
      {attempt.cleanupNeeded && (
        <Typography.Text type="danger">{REVIEW_TEXTS.partsLeft}</Typography.Text>
      )}
      {failure && <Typography.Text>{failure.next}</Typography.Text>}
      {invitationFailed && (
        <Typography.Text>Use Resend invitation on the Workspace.</Typography.Text>
      )}
      {attempt.result === 'SUCCEEDED' && siteUrl && (
        <Typography.Link href={siteUrl} target="_blank" rel="noreferrer">
          {siteUrl}
        </Typography.Link>
      )}
    </Flex>
  );
}

type SignupProgressDrawerProps = {
  signup: SignupReview;
  /** How often a running attempt is read again (AC-013.13). */
  pollMs: number;
  onClose: () => void;
};

/** Every creation attempt of a Sign-up, newest first (AC-013.5, AC-013.6). */
export function SignupProgressDrawer({ signup, pollMs, onClose }: SignupProgressDrawerProps) {
  const progress = useGetSignupProgress(signup.signupId, {
    query: {
      refetchOnMount: 'always',
      refetchInterval: (query) =>
        query.state.data?.attempts[0]?.result === 'RUNNING' ? pollMs : false,
    },
  });
  const title = `Progress of ${signup.companyName}`;
  const creating = signup.status === 'PROVISIONING' && signup.needsAction !== 'CREATION_STUCK';
  return (
    <Drawer
      open
      size={560}
      title={title}
      aria-label={title}
      classNames={{ wrapper: styles.wrapper }}
      onClose={onClose}
    >
      {progress.data ? (
        <Flex vertical gap="large">
          {progress.data.attempts.length === 0 && <EmptyState text="No recorded attempts." />}
          {progress.data.attempts.map((attempt) => (
            <Attempt
              key={attempt.referenceId}
              attempt={attempt}
              siteUrl={progress.data.siteUrl}
              logRetentionDays={progress.data.logRetentionDays}
              creating={creating}
            />
          ))}
        </Flex>
      ) : progress.isError ? (
        <ErrorState error={progress.error} onRetry={() => void progress.refetch()} />
      ) : (
        <LoadingState />
      )}
    </Drawer>
  );
}

/** Sign-ups: review the companies that signed up, approve or reject them (STORY-004, STORY-005). */
import { Alert, Button, Flex, Tabs, Typography } from 'antd';
import { keepPreviousData, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { useSearchParams } from 'react-router';
import {
  getGetConsoleOverviewQueryKey,
  getGetSignupProgressQueryKey,
  getListSignupsQueryKey,
  isUnauthorizedError,
  useApproveSignup,
  useListSignups,
  type SignupReview,
} from '@/shared/api';
import { formatDateTime, PAGE_SIZE } from '@/shared/lib';
import { showMessage } from '@/shared/messages';
import { cells, DataTable, type DataTableColumn } from '@/shared/ui';
import phone from '../components/PhoneStack.module.css';
import { RejectSignupDialog } from '../components/RejectSignupDialog';
import { SignupProgressDrawer } from '../components/SignupProgressDrawer';
import {
  conflictText,
  failedStepName,
  prefilledReason,
  refusalText,
  REVIEW_TEXTS,
  STEP_NAMES,
} from '../hooks/signup-review';
import { useConsoleOverview } from '../hooks/useWorkspaceLoad';

type View = 'OPEN' | 'HISTORY';

/** A message above the list after an approve, with Reject when a field was refused (AC-004.6). */
type Notice = { text: string; reject?: Offer };

const SIGNUP: DataTableColumn<SignupReview> = {
  key: 'signup',
  title: 'Sign-up',
  width: 240,
  render: (_, row) => (
    <Typography.Text ellipsis={{ tooltip: true }}>
      <Typography.Text strong>{row.companyName}</Typography.Text>{' '}
      <Typography.Text type="secondary">
        {row.siteName} · {row.googleDomain}
      </Typography.Text>
    </Typography.Text>
  ),
};
const EMAIL: DataTableColumn<SignupReview> = {
  key: 'email',
  title: 'Email',
  width: 180,
  className: phone.full,
  render: (_, row) => cells.text(row.email),
};
const SIGNED_UP: DataTableColumn<SignupReview> = {
  key: 'createdAt',
  title: 'Signed up',
  width: 150,
  render: (_, row) => cells.dateTime(row.createdAt),
};

/** History: who decided and when, with the reason of a rejection. */
function decision(row: SignupReview): string {
  const verb = row.status === 'APPROVED' ? 'Approved' : 'Rejected';
  const who = `${verb} by ${String(row.actedBy)} at ${formatDateTime(row.actedAt)}`;
  return row.rejectReason ? `${who} · ${row.rejectReason}` : who;
}

type Offer = { signup: SignupReview; reason: string };

/** Reject offered next to a failed approve, with the reason prefilled (AC-004.6). */
function RejectButton({ offer, onOpen }: { offer: Offer; onOpen: (offer: Offer) => void }) {
  return (
    <Button size="small" danger onClick={() => onOpen(offer)}>
      Reject
    </Button>
  );
}

export function SignupsPage() {
  const [params, setParams] = useSearchParams();
  const view: View = params.get('view') === 'HISTORY' ? 'HISTORY' : 'OPEN';
  const page = Math.max(1, Number(params.get('page')) || 1);
  const queryClient = useQueryClient();
  const [notice, setNotice] = useState<Notice | null>(null);
  const [emailFailed, setEmailFailed] = useState(false);
  const [rejecting, setRejecting] = useState<Offer | null>(null);
  const [progressOf, setProgressOf] = useState<SignupReview | null>(null);
  const approve = useApproveSignup({ mutation: { meta: { handlesOwnErrors: true } } });
  const overview = useConsoleOverview();
  const pollMs = (overview.data?.progressPollSeconds ?? 3) * 1000;
  const list = useListSignups(
    { view, page: page - 1, size: PAGE_SIZE },
    {
      query: {
        placeholderData: keepPreviousData,
        // AC-013.2: TanStack Query skips the interval while the tab is hidden.
        refetchInterval: (query) =>
          approve.isPending ||
          query.state.data?.content.some((row) => row.status === 'PROVISIONING')
            ? pollMs
            : false,
      },
    },
  );

  function reload() {
    void queryClient.invalidateQueries({ queryKey: getGetConsoleOverviewQueryKey() });
    return queryClient.invalidateQueries({ queryKey: getListSignupsQueryKey() });
  }

  async function showFailureAfterReload(failure: Notice) {
    await reload();
    setNotice(failure);
  }

  function openReject({ signup, reason }: Offer) {
    const current = list.data?.content.find((row) => row.signupId === signup.signupId);
    setRejecting({ signup: current ?? signup, reason });
  }

  function approveSignup(signup: SignupReview) {
    setNotice(null);
    approve.mutate(
      { signupId: signup.signupId, data: { version: signup.version } },
      {
        // The attempt has changed, so a cached answer is old.
        onSettled: () =>
          void queryClient.invalidateQueries({
            queryKey: getGetSignupProgressQueryKey(signup.signupId),
          }),
        onSuccess: ({ siteName }) => {
          setProgressOf(signup);
          showMessage('MSG128', { site_name: siteName });
          void reload();
        },
        onError: (error) => {
          if (isUnauthorizedError(error)) return;
          if (error.status === 409) {
            setNotice({ text: conflictText(error) });
            void reload();
          } else if (error.status === 502 && error.params.step === undefined) {
            // A gateway's own 502: the create may still be running, so claim no outcome.
            showMessage('MSG06');
            void reload();
          } else if (error.status === 502) {
            const { step, field, code, rule, taken, cleanupNeeded } = error.params;
            const failed = cleanupNeeded === 'true' ? REVIEW_TEXTS.cleanUp : REVIEW_TEXTS.failed;
            setProgressOf(signup);
            // A refused field would be refused again, so offer Reject, not "Try again" (AC-004.6).
            void showFailureAfterReload(
              field === undefined
                ? { text: failed(failedStepName(String(step))) }
                : {
                    text: refusalText(code, rule),
                    reject: {
                      signup,
                      reason: prefilledReason(signup, taken === undefined ? taken : String(taken)),
                    },
                  },
            );
          } else {
            showMessage(error.code, error.params);
          }
        },
      },
    );
  }

  const statusColumn: DataTableColumn<SignupReview> = {
    key: 'status',
    title: 'Status',
    width: 280,
    ellipsis: false,
    className: phone.full,
    render: (_, row) => (
      <Flex vertical>
        <Typography.Text ellipsis={{ tooltip: true }}>
          {row.status === 'PROVISIONING'
            ? `Being approved by ${String(row.actedBy)}`
            : 'Pending approval'}
        </Typography.Text>
        {row.status === 'PROVISIONING' && row.currentStep !== null && (
          <Typography.Text type="secondary">Step: {STEP_NAMES[row.currentStep]}</Typography.Text>
        )}
        {row.needsAction === 'CREATION_STUCK' && (
          <Typography.Text type="danger">
            {REVIEW_TEXTS.creationStuck(formatDateTime(row.actedAt))}
          </Typography.Text>
        )}
        {row.needsAction === 'APPROVAL_FAILED' && (
          <Typography.Text type="danger">
            {REVIEW_TEXTS.approvalFailed(failedStepName(String(row.failureStep)))}
          </Typography.Text>
        )}
        {row.mxNotGoogle && <Typography.Text type="warning">MX is not Google</Typography.Text>}
      </Flex>
    ),
  };
  /** AC-013.6: the attempts of a Sign-up, in either tab. */
  const progressButton = (row: SignupReview) => (
    <Button size="small" onClick={() => setProgressOf(row)}>
      Progress
    </Button>
  );
  const progressColumn: DataTableColumn<SignupReview> = {
    key: 'progress',
    title: 'Progress',
    width: 110,
    className: phone.full,
    render: (_, row) => progressButton(row),
  };
  const actionsColumn: DataTableColumn<SignupReview> = {
    key: 'actions',
    title: 'Actions',
    // Narrow, so the Open columns fit beside the sider and the fixed column covers none (BUG-662).
    width: 180,
    fixed: 'right',
    ellipsis: false, // the Google Workspace warning is read in full: it wraps (BUG-806)
    className: phone.full,
    render: (_, row) => {
      const busy = row.status === 'PROVISIONING';
      return (
        <Flex vertical gap="small" align="start">
          <Flex gap="small">
            <Button
              size="small"
              type="primary"
              disabled={busy}
              loading={approve.isPending && approve.variables.signupId === row.signupId}
              onClick={() => approveSignup(row)}
            >
              Approve
            </Button>
            <Button
              size="small"
              danger
              disabled={busy}
              onClick={() => setRejecting({ signup: row, reason: prefilledReason(row) })}
            >
              Reject
            </Button>
          </Flex>
          {progressButton(row)}
          {row.mxNotGoogle && (
            <Typography.Text type="warning">{REVIEW_TEXTS.notGoogle}</Typography.Text>
          )}
        </Flex>
      );
    },
  };
  const decisionColumn: DataTableColumn<SignupReview> = {
    key: 'decision',
    title: 'Decision',
    width: 500,
    className: phone.full,
    ellipsis: false,
    render: (_, row) => decision(row),
  };
  const columns =
    view === 'OPEN'
      ? [SIGNUP, EMAIL, SIGNED_UP, statusColumn, actionsColumn]
      : [SIGNUP, EMAIL, SIGNED_UP, decisionColumn, progressColumn];

  return (
    <Flex vertical gap="large">
      <Tabs
        type="card"
        activeKey={view}
        onChange={(key) => setParams(key === 'HISTORY' ? { view: key } : {})}
        items={[
          { key: 'OPEN', label: 'Open' },
          { key: 'HISTORY', label: 'History' },
        ]}
      />
      {emailFailed && (
        <Alert
          type="warning"
          showIcon
          closable={{ onClose: () => setEmailFailed(false) }}
          title="The email could not be queued."
        />
      )}
      {notice && (
        <Alert
          type="error"
          showIcon
          title={notice.text}
          action={notice.reject && <RejectButton offer={notice.reject} onOpen={openReject} />}
        />
      )}
      <div className={phone.phone}>
        <DataTable<SignupReview>
          label="Sign-ups"
          columns={columns}
          rows={list.data?.content}
          rowKey={(row) => row.signupId}
          // Not isFetching: a poll every few seconds must not flash the spinner.
          loading={list.isPending || list.isPlaceholderData}
          // One failed poll keeps the rows already read.
          error={list.data ? null : list.error}
          onRetry={() => void list.refetch()}
          pagination={{
            page,
            total: list.data?.page.totalElements ?? 0,
            onChange: (next) =>
              setParams(view === 'HISTORY' ? { view, page: String(next) } : { page: String(next) }),
          }}
          scrollX={columns.reduce((total, column) => total + Number(column.width), 0)}
          stacked
        />
      </div>
      {progressOf && (
        <SignupProgressDrawer
          key={progressOf.signupId}
          // The row as it is now, if the list still has it: its status names a running attempt.
          signup={
            list.data?.content.find((row) => row.signupId === progressOf.signupId) ?? progressOf
          }
          pollMs={pollMs}
          onClose={() => setProgressOf(null)}
        />
      )}
      {rejecting && (
        <RejectSignupDialog
          signup={rejecting.signup}
          reason={rejecting.reason}
          onClose={() => setRejecting(null)}
          onChanged={(result) => {
            if (result) setEmailFailed(!result.emailQueued);
            setNotice(null);
            void reload();
          }}
        />
      )}
    </Flex>
  );
}

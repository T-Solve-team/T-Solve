/** Sign-ups: review the companies that signed up, approve or reject them (STORY-004, STORY-005). */
import { Alert, Button, Flex, Tabs, Typography } from 'antd';
import { keepPreviousData, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { useSearchParams } from 'react-router';
import {
  getGetConsoleOverviewQueryKey,
  getListSignupsQueryKey,
  isUnauthorizedError,
  useApproveSignup,
  useListSignups,
  type SignupReview,
} from '@/shared/api';
import { formatDateTime, PAGE_SIZE } from '@/shared/lib';
import { isMsgCode, msg, showMessage } from '@/shared/messages';
import { cells, DataTable, type DataTableColumn } from '@/shared/ui';
import phone from '../components/PhoneStack.module.css';
import { RejectSignupDialog } from '../components/RejectSignupDialog';
import { conflictText, prefilledReason, REVIEW_TEXTS } from '../hooks/signup-review';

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
  const list = useListSignups(
    { view, page: page - 1, size: PAGE_SIZE },
    { query: { placeholderData: keepPreviousData } },
  );
  const approve = useApproveSignup({ mutation: { meta: { handlesOwnErrors: true } } });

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
        onSuccess: ({ siteName }) => {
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
            const { step, field, code, rule, taken } = error.params;
            // A refused field would be refused again, so offer Reject, not "Try again" (AC-004.6).
            void showFailureAfterReload(
              field === undefined
                ? { text: REVIEW_TEXTS.failed(String(step)) }
                : {
                    text:
                      typeof code === 'string' && isMsgCode(code)
                        ? msg(code)
                        : String(rule ?? msg('MSG06')),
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
        {row.needsAction === 'CREATION_STUCK' && (
          <Typography.Text type="danger">
            {REVIEW_TEXTS.creationStuck(formatDateTime(row.actedAt))}
          </Typography.Text>
        )}
        {row.needsAction === 'APPROVAL_FAILED' && (
          <Typography.Text type="danger">
            {REVIEW_TEXTS.approvalFailed(
              row.failureStep === '0' ? 'checks before creation' : String(row.failureStep),
            )}
          </Typography.Text>
        )}
        {row.mxNotGoogle && <Typography.Text type="warning">MX is not Google</Typography.Text>}
      </Flex>
    ),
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
      : [SIGNUP, EMAIL, SIGNED_UP, decisionColumn];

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
          loading={list.isFetching}
          error={list.isError ? list.error : null}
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

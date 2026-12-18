import { Button, Flex, Typography } from 'antd';
import { useEffect, useRef, useState, type ReactNode } from 'react';
import { Link } from 'react-router';
import { useGetReviewTicketDetail, type SolutionScope } from '@/shared/api';
import { useSession } from '@/shared/auth';
import { showMessage } from '@/shared/messages';
import { paths } from '@/shared/routing';
import { EmptyState, ErrorState, LoadingState } from '@/shared/ui';
import { useApproveSelectedTickets } from '../hooks/useReviewDecisions';
import { AiReviewPanel } from './AiReviewPanel';
import { ApproveDialog } from './ApproveDialog';
import { RejectTicketModal } from './RejectTicketModal';
import { RequestChangesModal } from './RequestChangesModal';
import { ReviewTicketContent } from './ReviewTicketContent';

const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export function ReviewTicketDetail({
  ticketId,
  renderSolutionScope,
}: {
  ticketId: string;
  renderSolutionScope?: (scope: SolutionScope) => ReactNode;
}) {
  const validId = UUID_PATTERN.test(ticketId);
  const detail = useGetReviewTicketDetail(ticketId, { query: { enabled: validId } });
  const { hasRole, isProjectManagerOf } = useSession();
  const approve = useApproveSelectedTickets();
  const submitting = useRef(false);
  const [dialog, setDialog] = useState<'approve' | 'reject' | 'changes' | null>(null);
  const ticket = detail.data;
  const canDecide =
    !!ticket &&
    !detail.isError &&
    (ticket.canDecide ??
      (hasRole('PROJECT_MANAGER') &&
        isProjectManagerOf(ticket.project.projectId) &&
        ticket.status === 'PENDING_REVIEW'));
  const canSubmit = canDecide && !detail.isFetching;

  useEffect(() => {
    if (detail.error && detail.error.status !== 403 && detail.error.status !== 404) {
      showMessage('MSG06');
    }
  }, [detail.error]);

  function handleApprove(useForWholeCompany: boolean) {
    if (!canSubmit || submitting.current) return;
    submitting.current = true;
    approve.mutate(
      { data: { ticketIds: [ticketId], useForWholeCompany } },
      {
        onSuccess: () => setDialog(null),
        onError: () => setDialog(null),
        onSettled: () => {
          submitting.current = false;
        },
      },
    );
  }

  return (
    <Flex vertical gap="large">
      {hasRole('PROJECT_MANAGER') && (
        <Link to={paths.reviewTab('queue')}>Back to Review Queue</Link>
      )}
      {detail.error?.status === 403 ? (
        <EmptyState code="MSG08" />
      ) : !validId || detail.error?.status === 404 ? (
        <EmptyState />
      ) : detail.isError ? (
        <ErrorState error={detail.error} onRetry={() => void detail.refetch()} />
      ) : detail.isPending ? (
        <LoadingState />
      ) : (
        ticket && (
          <>
            {canDecide && (
              <Flex gap="small" wrap>
                <Button
                  aria-label="Approve"
                  aria-busy={approve.isPending}
                  type="primary"
                  loading={approve.isPending}
                  disabled={!canSubmit || approve.isPending || dialog !== null}
                  onClick={() => setDialog('approve')}
                >
                  Approve
                </Button>
                <Button
                  danger
                  disabled={!canSubmit || approve.isPending || dialog !== null}
                  onClick={() => setDialog('reject')}
                >
                  Reject
                </Button>
                <Button
                  disabled={!canSubmit || approve.isPending || dialog !== null}
                  onClick={() => setDialog('changes')}
                >
                  Request Changes
                </Button>
              </Flex>
            )}
            {canDecide && <AiReviewPanel ticketId={ticketId} />}
            <Typography.Text type="secondary">
              Used {ticket.useCount} {ticket.useCount === 1 ? 'time' : 'times'}
            </Typography.Text>
            <ReviewTicketContent ticket={ticket} renderSolutionScope={renderSolutionScope} />
          </>
        )
      )}
      {dialog === 'approve' && (
        <ApproveDialog
          isOpen
          count={1}
          allProjectScoped={ticket?.solutionScope === 'PROJECT'}
          isSubmitting={approve.isPending}
          isDisabled={!canSubmit}
          onConfirm={handleApprove}
          onCancel={() => {
            if (!submitting.current) setDialog(null);
          }}
        />
      )}
      {dialog === 'reject' && (
        <RejectTicketModal
          ticketIds={[ticketId]}
          isOpen
          isDisabled={!canSubmit}
          onClose={() => setDialog(null)}
          onRejected={() => setDialog(null)}
        />
      )}
      {dialog === 'changes' && (
        <RequestChangesModal
          ticketIds={[ticketId]}
          isOpen
          isDisabled={!canSubmit}
          onClose={() => setDialog(null)}
          onSent={() => setDialog(null)}
        />
      )}
    </Flex>
  );
}

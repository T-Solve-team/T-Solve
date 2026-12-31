import { Button, Flex } from 'antd';
import { useCallback, useEffect, useRef, useState, type ReactNode } from 'react';
import { Link, useNavigate } from 'react-router';
import { useGetReviewTicketDetail, type SolutionScope } from '@/shared/api';
import { useSession } from '@/shared/auth';
import { showMessage } from '@/shared/messages';
import { paths } from '@/shared/routing';
import { EmptyState, ErrorState, LoadingState } from '@/shared/ui';
import { useQueueNeighbours } from '../hooks/useQueueNeighbours';
import { useApproveSelectedTickets } from '../hooks/useReviewDecisions';
import { AiReviewPanel } from './AiReviewPanel';
import { ApproveDialog } from './ApproveDialog';
import { BackLink } from './BackLink';
import { DetailSection } from './DetailSection';
import { RejectTicketModal } from './RejectTicketModal';
import { RequestChangesModal } from './RequestChangesModal';
import { ReviewTicketContent } from './ReviewTicketContent';
import styles from './ReviewTicketDetail.module.css';

const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export function ReviewTicketDetail({
  ticketId,
  renderSolutionScope,
  actions,
  notices,
}: {
  ticketId: string;
  /** Banners about the ticket, shown under the decision bar. */
  notices?: ReactNode;
  /** The other features' buttons for this ticket; they stand beside the decisions. */
  actions?: ReactNode;
  renderSolutionScope?: (scope: SolutionScope) => ReactNode;
}) {
  const validId = UUID_PATTERN.test(ticketId);
  const detail = useGetReviewTicketDetail(ticketId, { query: { enabled: validId } });
  const { session, hasRole, isProjectManagerOf } = useSession();
  const navigate = useNavigate();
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
  const neighbours = useQueueNeighbours(ticketId, canDecide);

  /** AC-006.7: on to the next waiting ticket, or to the queue when there is none or it is not known. It replaces this page, so Back still leads to the list. */
  function finishDecision() {
    setDialog(null);
    const following = neighbours?.nextId ?? neighbours?.previousId;
    void navigate(following ? paths.ticketDetail(following) : paths.reviewTab('queue'), {
      replace: true,
    });
  }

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
        onSuccess: finishDecision,
        onError: () => setDialog(null),
        onSettled: () => {
          submitting.current = false;
        },
      },
    );
  }

  /** A control that takes the focus must scroll to below the sticky bar, whose height changes with its wrapping. */
  const clearTheBar = useCallback((bar: HTMLDivElement) => {
    const page = document.documentElement;
    const observer = new ResizeObserver(() => {
      page.style.scrollPaddingTop = `${bar.offsetHeight}px`;
    });
    observer.observe(bar);
    return () => {
      observer.disconnect();
      page.style.scrollPaddingTop = '';
    };
  }, []);

  // No wrapper: the bar stays stuck as long as its parent is on screen, so the parent is the whole page.
  return (
    <>
      <Flex
        ref={clearTheBar}
        data-decision-bar
        className={styles.bar}
        justify="space-between"
        align="center"
        gap="middle"
        wrap
      >
        <Flex align="center" gap="middle" wrap>
          <BackLink fallback={canDecide ? paths.reviewTab('queue') : paths.solutions} />
          {neighbours && (
            <nav aria-label="Review Queue">
              <Flex align="center" gap="small">
                <span>
                  {neighbours.position} of {neighbours.total} waiting for review
                </span>
                {neighbours.previousId && (
                  <Link to={paths.ticketDetail(neighbours.previousId)} replace>
                    Previous
                  </Link>
                )}
                {neighbours.nextId && (
                  <Link to={paths.ticketDetail(neighbours.nextId)} replace>
                    Next
                  </Link>
                )}
              </Flex>
            </nav>
          )}
        </Flex>
        <Flex gap="small" wrap>
          {actions}
          {canDecide && (
            <div className={styles.decisions}>
              <Button
                className={styles.decisionButton}
                disabled={!canSubmit || approve.isPending || dialog !== null}
                onClick={() => setDialog('changes')}
              >
                Request changes
              </Button>
              <Button
                className={styles.decisionButton}
                danger
                disabled={!canSubmit || approve.isPending || dialog !== null}
                onClick={() => setDialog('reject')}
              >
                Reject
              </Button>
              <Button
                className={styles.decisionButton}
                aria-label="Approve"
                aria-busy={approve.isPending}
                type="primary"
                loading={approve.isPending}
                disabled={!canSubmit || approve.isPending || dialog !== null}
                onClick={() => setDialog('approve')}
              >
                Approve
              </Button>
            </div>
          )}
        </Flex>
      </Flex>
      {notices}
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
            <ReviewTicketContent
              ticket={ticket}
              timeZone={session?.timeZone}
              renderSolutionScope={renderSolutionScope}
              aside={
                canDecide && (
                  <DetailSection title="AI check">
                    <AiReviewPanel ticketId={ticketId} />
                  </DetailSection>
                )
              }
            />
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
          onCancel={() => setDialog(null)}
        />
      )}
      {dialog === 'reject' && (
        <RejectTicketModal
          ticketIds={[ticketId]}
          isOpen
          isDisabled={!canSubmit}
          onClose={() => setDialog(null)}
          onRejected={finishDecision}
        />
      )}
      {dialog === 'changes' && (
        <RequestChangesModal
          ticketIds={[ticketId]}
          isOpen
          isDisabled={!canSubmit}
          onClose={() => setDialog(null)}
          onSent={finishDecision}
        />
      )}
    </>
  );
}

import { useQueryClient } from '@tanstack/react-query';
import { Button } from 'antd';
import { useRef } from 'react';
import { useNavigate } from 'react-router';
import {
  getGetReviewTicketDetailQueryKey,
  getGetTicketsQueryKey,
  isUnauthorizedError,
  type TicketStatus,
  useGetReviewTicketDetail,
  useStartSolutionUpdate,
} from '@/shared/api';
import { useSession } from '@/shared/auth';
import { showMessage } from '@/shared/messages';
import { paths } from '@/shared/routing';

const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/** Statuses that count as an open newer version (spec D49). */
const OPEN_VERSION_STATUSES: ReadonlySet<TicketStatus> = new Set([
  'DRAFT',
  'PENDING_REVIEW',
  'CHANGES_REQUESTED',
  'EXPIRED',
]);

/**
 * Starts Update Solution on a Needs update Ticket for a caller allowed by D47 when no newer version is open
 * (AC-013.13), then opens `/tickets/:draftId/edit` (T8).
 */
export function UpdateSolutionButton({ ticketId }: { ticketId: string }) {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const detail = useGetReviewTicketDetail(ticketId, {
    query: { enabled: UUID_PATTERN.test(ticketId) },
  });
  const { session, hasRole, isProjectManagerOf } = useSession();
  const submitting = useRef(false);
  const start = useStartSolutionUpdate({
    mutation: { meta: { handlesOwnErrors: true } },
  });

  const ticket = detail.data;
  if (!ticket || detail.isError || ticket.status !== 'NEEDS_UPDATE') {
    return null;
  }

  const currentVersion = ticket.version ?? 1;
  const hasOpenNewVersion = (ticket.versions ?? []).some(
    (item) => item.version > currentVersion && OPEN_VERSION_STATUSES.has(item.status),
  );
  const isWriter = Boolean(session?.user.id && ticket.authorId === session.user.id);
  // D47: the Account a Project Manager assigned the update to may start it too.
  const isAssignee = Boolean(session?.user.id && ticket.updateAssigneeId === session.user.id);
  const isProjectManager =
    hasRole('PROJECT_MANAGER') && isProjectManagerOf(ticket.project.projectId);

  if (hasOpenNewVersion || (!isWriter && !isAssignee && !isProjectManager)) {
    return null;
  }

  function handleStart() {
    if (submitting.current) return;
    submitting.current = true;
    start.mutate(
      { ticketId },
      {
        onSuccess: ({ ticketId: draftId }) => {
          const ticketRoot = getGetTicketsQueryKey()[0];
          void queryClient.invalidateQueries({
            predicate: ({ queryKey }) =>
              typeof queryKey[0] === 'string' &&
              (queryKey[0] === ticketRoot || queryKey[0].startsWith(`${ticketRoot}/`)),
          });
          void navigate(`${paths.ticketDetail(draftId)}/edit`);
        },
        onError: (error) => {
          if (isUnauthorizedError(error)) return;
          showMessage(error.code, error.params);
        },
        onSettled: () => {
          submitting.current = false;
          void queryClient.invalidateQueries({
            queryKey: getGetReviewTicketDetailQueryKey(ticketId),
          });
        },
      },
    );
  }

  return (
    <Button
      type="primary"
      loading={start.isPending}
      disabled={detail.isFetching || start.isPending}
      onClick={handleStart}
    >
      Update Solution
    </Button>
  );
}

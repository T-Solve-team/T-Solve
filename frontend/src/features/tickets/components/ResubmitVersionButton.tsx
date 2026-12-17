import { Alert, Button, Flex } from 'antd';
import { useNavigate } from 'react-router';
import { useGetReviewTicketDetail } from '@/shared/api';
import { useSession } from '@/shared/auth';
import { paths } from '@/shared/routing';
import { changesRequestedText, isSentBackVersion } from '../sent-back-version';

const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/**
 * On Ticket Detail of a new version in Changes requested, for its writer only: MSG64 and "Edit and resubmit", which
 * opens the Draft editor (AC-013.18).
 */
export function ResubmitVersionButton({ ticketId }: { ticketId: string }) {
  const navigate = useNavigate();
  const { session } = useSession();
  const detail = useGetReviewTicketDetail(ticketId, {
    query: { enabled: UUID_PATTERN.test(ticketId) },
  });

  const ticket = detail.data;
  const isWriter = Boolean(session?.user.id && ticket?.authorId === session.user.id);
  if (!ticket || detail.isError || !isSentBackVersion(ticket) || !isWriter) {
    return null;
  }
  const banner = changesRequestedText(ticket);

  return (
    <Flex vertical gap="small" align="flex-start">
      {banner && <Alert type="warning" showIcon title={banner} />}
      <Button type="primary" onClick={() => void navigate(`${paths.ticketDetail(ticketId)}/edit`)}>
        Edit and resubmit
      </Button>
    </Flex>
  );
}

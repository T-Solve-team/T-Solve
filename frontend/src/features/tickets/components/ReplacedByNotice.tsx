import { Alert } from 'antd';
import { Link } from 'react-router';
import { useGetReviewTicketDetail } from '@/shared/api';
import { paths } from '@/shared/routing';

const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/** Banner shown on Ticket Detail when a newer version has replaced this Ticket (AC-013.16). */
export function ReplacedByNotice({ ticketId }: { ticketId: string }) {
  const detail = useGetReviewTicketDetail(ticketId, {
    query: { enabled: UUID_PATTERN.test(ticketId) },
  });
  const ticket = detail.data;
  if (!ticket || detail.isError || !ticket.replacedByTicketId) {
    return null;
  }
  const replacement = (ticket.versions ?? []).find(
    (item) => item.ticketId === ticket.replacedByTicketId,
  );
  const label = replacement
    ? `Replaced by version ${replacement.version}`
    : 'Replaced by a newer version';

  return (
    <Alert
      type="info"
      showIcon
      title={<Link to={paths.ticketDetail(ticket.replacedByTicketId)}>{label}</Link>}
    />
  );
}

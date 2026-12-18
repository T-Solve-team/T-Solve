import { Alert, Flex, Typography } from 'antd';
import { useGetReviewTicketDetail } from '@/shared/api';
import { formatDateTime } from '@/shared/lib';

const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/** Warning banner and reports shown on Ticket Detail while a Ticket is in Needs update (AC-012.6). */
export function NeedsUpdateWarning({ ticketId }: { ticketId: string }) {
  const detail = useGetReviewTicketDetail(ticketId, {
    query: { enabled: UUID_PATTERN.test(ticketId) },
  });
  const ticket = detail.data;
  if (!ticket || detail.isError || ticket.status !== 'NEEDS_UPDATE') {
    return null;
  }
  const reports = ticket.reports ?? [];

  return (
    <Alert
      type="warning"
      showIcon
      title="This Solution may be outdated or wrong"
      description={
        reports.length > 0 ? (
          <Flex vertical gap="small">
            {reports.map((report, index) => (
              <Flex key={`${report.reportedAt}-${index}`} vertical gap={2}>
                <Typography.Text strong>
                  {report.reporter} · {formatDateTime(report.reportedAt)}
                </Typography.Text>
                <Typography.Text>{report.reason}</Typography.Text>
              </Flex>
            ))}
          </Flex>
        ) : undefined
      }
    />
  );
}

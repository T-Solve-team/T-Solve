/** 5.5 Ticket Detail — SRS III.5.5 */
import { Flex } from 'antd';
import { useParams } from 'react-router';
import { GiveFeedbackButton } from '@/features/feedback';
import { ReviewTicketDetail } from '@/features/review';
import { NeedsUpdateWarning } from '../components/NeedsUpdateWarning';
import { ReportOutdatedButton } from '../components/ReportOutdatedButton';
import { SolutionScopeTag } from '../components/SolutionScopeTag';
import { TicketPublicationActions } from '../components/TicketPublicationActions';

export function TicketDetailPage() {
  const { ticketId = '' } = useParams();
  return (
    <Flex vertical gap="large">
      <NeedsUpdateWarning key={`needs-update-${ticketId}`} ticketId={ticketId} />
      <Flex gap="small" wrap>
        <TicketPublicationActions key={ticketId} ticketId={ticketId} />
        <ReportOutdatedButton key={`report-${ticketId}`} ticketId={ticketId} />
        <GiveFeedbackButton key={`feedback-${ticketId}`} ticketId={ticketId} />
      </Flex>
      <ReviewTicketDetail
        key={`detail-${ticketId}`}
        ticketId={ticketId}
        renderSolutionScope={(scope) => <SolutionScopeTag scope={scope} />}
      />
    </Flex>
  );
}

export default TicketDetailPage;

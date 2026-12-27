/** 5.5 Ticket Detail — SRS III.5.5 */
import { Flex } from 'antd';
import { useParams } from 'react-router';
import { GiveFeedbackButton } from '@/features/feedback';
import { ReviewTicketDetail } from '@/features/review';
import { NeedsUpdateWarning } from '../components/NeedsUpdateWarning';
import { ReplacedByNotice } from '../components/ReplacedByNotice';
import { ReportOutdatedButton } from '../components/ReportOutdatedButton';
import { ResubmitVersionButton } from '../components/ResubmitVersionButton';
import { SolutionScopeTag } from '../components/SolutionScopeTag';
import { TicketPublicationActions } from '../components/TicketPublicationActions';
import { UpdateSolutionButton } from '../components/UpdateSolutionButton';
import { VersionList } from '../components/VersionList';

export function TicketDetailPage() {
  const { ticketId = '' } = useParams();
  return (
    <Flex vertical gap="large">
      <ReviewTicketDetail
        key={`detail-${ticketId}`}
        ticketId={ticketId}
        notices={
          <>
            <ReplacedByNotice key={`replaced-by-${ticketId}`} ticketId={ticketId} />
            <NeedsUpdateWarning key={`needs-update-${ticketId}`} ticketId={ticketId} />
            <ResubmitVersionButton key={`resubmit-${ticketId}`} ticketId={ticketId} />
          </>
        }
        actions={
          <>
            <TicketPublicationActions ticketId={ticketId} />
            <ReportOutdatedButton ticketId={ticketId} />
            <UpdateSolutionButton ticketId={ticketId} />
            <GiveFeedbackButton ticketId={ticketId} />
          </>
        }
        renderSolutionScope={(scope) => <SolutionScopeTag scope={scope} />}
      />
      <VersionList key={`versions-${ticketId}`} ticketId={ticketId} />
    </Flex>
  );
}

export default TicketDetailPage;

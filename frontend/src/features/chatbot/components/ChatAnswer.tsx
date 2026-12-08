import { ExportOutlined } from '@ant-design/icons';
import { Button, Flex, Typography, type FormInstance } from 'antd';
import { useId } from 'react';
import type { ChatbotAnswer, ChatbotIssueDraft, ChatbotIssueRequest } from '@/shared/api';
import { msg, type MsgParams } from '@/shared/messages';
import type { InlineIssueErrorCode, IssueFormValues } from '../hooks/useChatbotIssue';
import type { ChatTurn } from '../model';
import { CitationList } from './CitationList';
import { CreateIssueCard } from './CreateIssueCard';
import { RatingButtons } from './RatingButtons';
import styles from './Conversation.module.css';

export type AnswerIssueControls = {
  jiraAccountMatched?: boolean;
  isDrafting: boolean;
  openDraft?: ChatbotIssueDraft;
  inlineError?: { code: InlineIssueErrorCode; params: MsgParams };
  isCreating: boolean;
  onStartDraft: () => void;
  onCreateIssue: (values: ChatbotIssueRequest, form: FormInstance<IssueFormValues>) => void;
  onCancelIssue: () => void;
};

type ChatAnswerProps = {
  answer: ChatbotAnswer;
  /** Cited Wiki documents the user can no longer view (MSG110). */
  unavailableIds: ReadonlySet<string>;
  rating: ChatTurn['rating'];
  /** A rating request is running (AC-003.2). */
  isRating: boolean;
  onRate: (rating: ChatTurn['rating']) => void;
  highlightedCitationId?: string;
  onHighlightCitation: (id: string) => void;
  issue?: AnswerIssueControls;
};

const ANSWER_MESSAGES = {
  NO_SOURCE: 'MSG109',
  GREETING: 'MSG_NEW_5',
  OFF_TOPIC: 'MSG_NEW_6',
  INJECTION: 'MSG_NEW_7',
} as const;

/**
 * 12.1 answer (callout 3): plain text and numbered notes (AC-001.7, AC-001.8), with markers that jump to
 * their citations (AC-001.17). Other outcomes use the MSG catalog (AC-001.12, AC-001.15).
 */
export function ChatAnswer({
  answer,
  unavailableIds,
  rating,
  isRating,
  onRate,
  highlightedCitationId,
  onHighlightCitation,
  issue,
}: ChatAnswerProps) {
  const citationPrefix = useId();
  const { outcome, jiraIssue } = answer;
  const isAnswered = outcome === 'ANSWERED';
  const canRate = isAnswered || outcome === 'NO_SOURCE';

  function renderMarker(digits: string, index: number) {
    const number = Number(digits);
    const hasCitation = answer.citations.some((citation) => citation.number === number);
    const targetId = `${citationPrefix}-${number}`;

    return (
      <Button
        key={index}
        size="small"
        shape="round"
        className={styles.marker}
        disabled={!hasCitation}
        aria-controls={hasCitation ? targetId : undefined}
        aria-pressed={highlightedCitationId === targetId}
        onClick={() => {
          onHighlightCitation(targetId);
          document.getElementById(targetId)?.scrollIntoView?.({ block: 'nearest' });
        }}
      >
        {`[${digits}]`}
      </Button>
    );
  }

  return (
    <div className={styles.answer}>
      <p className={styles.text}>
        {isAnswered
          ? answer.text
              // The chip sits on the word it cites, so "7 năm [1]." does not read "7 năm ." around it.
              .replace(/[ \t]+(?=\[\d+\])/g, '')
              .split(/\[(\d+)\]/)
              .map((part, index) => (index % 2 === 0 ? part : renderMarker(part, index)))
          : msg(ANSWER_MESSAGES[outcome])}
      </p>
      {isAnswered && answer.citations.length > 0 && (
        <CitationList
          citations={answer.citations}
          unavailableIds={unavailableIds}
          idPrefix={citationPrefix}
          highlightedId={highlightedCitationId}
        />
      )}
      {canRate && (
        <>
          <Flex align="center" gap="small" wrap>
            <RatingButtons rating={rating} disabled={isRating} onRate={onRate} />
            {jiraIssue ? (
              <a
                href={jiraIssue.issueUrl}
                target="_blank"
                rel="noopener noreferrer"
                className={styles.issueLink}
              >
                {jiraIssue.issueKey}
                <ExportOutlined aria-hidden />
              </a>
            ) : (
              issue?.jiraAccountMatched === true && (
                <Button
                  size="small"
                  type={outcome === 'NO_SOURCE' ? 'primary' : 'default'}
                  loading={issue.isDrafting}
                  disabled={Boolean(issue.openDraft) || issue.isCreating}
                  onClick={issue.onStartDraft}
                >
                  {outcome === 'NO_SOURCE' ? 'Create issue' : msg('MSG145')}
                </Button>
              )
            )}
          </Flex>
          {!jiraIssue && issue?.jiraAccountMatched === false && (
            <Typography.Text type="secondary" className={styles.issueHint}>
              {msg('MSG_NEW_CHATBOT_1')}
            </Typography.Text>
          )}
          {!jiraIssue && issue?.openDraft && (
            <CreateIssueCard
              key={answer.answerId}
              draft={issue.openDraft}
              inlineError={issue.inlineError}
              isSubmitting={issue.isCreating}
              onSubmit={issue.onCreateIssue}
              onCancel={issue.onCancelIssue}
            />
          )}
        </>
      )}
    </div>
  );
}

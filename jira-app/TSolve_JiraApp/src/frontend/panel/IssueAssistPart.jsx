// What T-Solve's AI told the Reporter, shown to a member below the Solution status (jira-app STORY-015). Every value
// from the server is shown as text (AC-015.19).
import React from 'react';
import { Button, Inline, Lozenge, SectionMessage, Stack, Text } from '@forge/react';
import { router } from '@forge/bridge';
import { message } from '../messages';
import { formatTime, ISSUE_ASSIST_TEXTS } from './panelTexts';
import { PossibleDuplicate } from './PossibleDuplicate';

function SourceLine({ reply }) {
  const { source, confidence } = reply;
  if (!source) {
    // The user may not open the source: its Confidence only (AC-015.4).
    return <Text>{`Restricted source · ${confidence}%`}</Text>;
  }
  return (
    <Inline space="space.050" alignBlock="center" shouldWrap>
      <Text>{ISSUE_ASSIST_TEXTS.source}</Text>
      {source.ticketUrl ? (
        <Button appearance="link" onClick={() => router.open(source.ticketUrl)}>
          {source.title}
        </Button>
      ) : (
        <Text>{source.title}</Text>
      )}
      <Text>{`· ${confidence}%`}</Text>
      {source.needsUpdate && <Lozenge appearance="moved">{ISSUE_ASSIST_TEXTS.mayBeOutdated}</Lozenge>}
    </Inline>
  );
}

export function IssueAssistPart({ issueKey, part, timeZone, onViewLog }) {
  if (part.unavailable) {
    return (
      <SectionMessage appearance="error">
        <Text>{message('MSG06')}</Text>
      </SectionMessage>
    );
  }
  const { reply } = part;
  return (
    <Stack space="space.100">
      {part.duplicate && (
        <PossibleDuplicate key={part.duplicate.issueKey} issueKey={issueKey} duplicate={part.duplicate} />
      )}
      {reply && (
        <Inline space="space.100" alignBlock="center" shouldWrap>
          <Text>{`AI replied · ${formatTime(reply.commentedAt, timeZone)}`}</Text>
          <Button
            appearance="link"
            onClick={() =>
              router.navigate(`/browse/${issueKey}?focusedCommentId=${encodeURIComponent(reply.commentId)}`)
            }
          >
            {ISSUE_ASSIST_TEXTS.viewComment}
          </Button>
        </Inline>
      )}
      {reply && <SourceLine reply={reply} />}
      {part.askedFirst && (
        <Inline space="space.100" alignBlock="center" shouldWrap>
          <Text>{ISSUE_ASSIST_TEXTS.askedFirst}</Text>
          {part.hasAskLog && onViewLog && (
            <Button appearance="link" onClick={onViewLog}>
              {ISSUE_ASSIST_TEXTS.viewLog}
            </Button>
          )}
        </Inline>
      )}
      {part.detailUrl && (
        <Inline>
          <Button appearance="link" onClick={() => router.open(part.detailUrl)}>
            {ISSUE_ASSIST_TEXTS.openInTsolve}
          </Button>
        </Inline>
      )}
    </Stack>
  );
}

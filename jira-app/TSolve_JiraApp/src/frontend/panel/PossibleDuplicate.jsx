// The open issue this one may repeat, with the Resolver's two decisions (jira-app AC-015.20 to AC-015.24).
import React, { useState } from 'react';
import { Button, Inline, SectionMessage, Stack, Text } from '@forge/react';
import { router } from '@forge/bridge';
import { decideDuplicate } from '../api/tsolveClient';
import { message } from '../messages';
import { ISSUE_ASSIST_TEXTS } from './panelTexts';

export function PossibleDuplicate({ issueKey, duplicate }) {
  const [state, setState] = useState({ pending: false, done: null, error: null });

  const decide = async (decision) => {
    setState({ pending: true, done: null, error: null });
    const error = await decideDuplicate(issueKey, decision);
    setState({ pending: false, done: error ? null : decision, error });
  };

  if (state.done) {
    return (
      <Text>
        {state.done === 'CONFIRM' ? `Linked as a duplicate of ${duplicate.issueKey}.` : ISSUE_ASSIST_TEXTS.dismissed}
      </Text>
    );
  }
  return (
    <SectionMessage appearance="warning">
      <Stack space="space.100">
        <Inline space="space.050" alignBlock="center" shouldWrap>
          <Text>{ISSUE_ASSIST_TEXTS.possibleDuplicate}</Text>
          <Button
            appearance="link"
            onClick={() => router.open(`/browse/${encodeURIComponent(duplicate.issueKey)}`)}
          >
            {duplicate.issueKey}
          </Button>
        </Inline>
        {duplicate.mayDecide && (
          <Inline space="space.100" shouldWrap>
            <Button isDisabled={state.pending} onClick={() => decide('CONFIRM')}>
              {ISSUE_ASSIST_TEXTS.linkDuplicate}
            </Button>
            <Button isDisabled={state.pending} onClick={() => decide('DISMISS')}>
              {ISSUE_ASSIST_TEXTS.notDuplicate}
            </Button>
          </Inline>
        )}
        {state.error && <Text>{message(state.error)}</Text>}
      </Stack>
    </SectionMessage>
  );
}

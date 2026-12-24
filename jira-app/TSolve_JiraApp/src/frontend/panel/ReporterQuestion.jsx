import React, { useState } from 'react';
import { Button, Inline, SectionMessage, Stack, Text } from '@forge/react';
import { answerSuggestion } from '../api/tsolveClient';
import { message } from '../messages';

export function ReporterQuestion({ issueKey, question }) {
  const [result, setResult] = useState(null);
  const pending = result === 'pending';

  const submit = async (answer) => {
    setResult('pending');
    setResult(await answerSuggestion(issueKey, answer));
  };

  if (result === 'MSG82' || result === 'MSG83') {
    return (
      <SectionMessage appearance={result === 'MSG82' ? 'success' : 'information'}>
        <Text>{message(result)}</Text>
      </SectionMessage>
    );
  }

  return (
    <SectionMessage appearance="information" title={message(question.code)}>
      <Stack space="space.100">
        <Text>T-Solve’s AI replied in a comment on this issue.</Text>
        {result && !pending ? (
          <SectionMessage appearance="warning">
            <Text>{message(result)}</Text>
          </SectionMessage>
        ) : (
          <Inline space="space.100" shouldWrap>
            <Button appearance="primary" isDisabled={pending} onClick={() => submit('SOLVED')}>
              Solved
            </Button>
            <Button isDisabled={pending} onClick={() => submit('NOT_SOLVED')}>
              Not solved
            </Button>
          </Inline>
        )}
      </Stack>
    </SectionMessage>
  );
}

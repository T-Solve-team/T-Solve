// The Ask T-Solve conversation the issue was created from (jira-app AC-015.16, AC-015.17), shown in a modal as the
// Ask T-Solve page showed it.
import React, { useEffect, useState } from 'react';
import {
  Modal,
  ModalBody,
  ModalHeader,
  ModalTitle,
  ModalTransition,
  SectionMessage,
  Spinner,
  Stack,
  Text,
} from '@forge/react';
import { getAskLog } from '../api/tsolveClient';
import { Turn } from '../askTsolve/Turn';
import { message } from '../messages';
import { formatTime } from './panelTexts';

export function AskLogModal({ issueKey, timeZone, onClose }) {
  const [log, setLog] = useState(null);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    getAskLog(issueKey).then(setLog, () => setFailed(true));
  }, [issueKey]);

  let body;
  if (failed) {
    body = (
      <SectionMessage appearance="error">
        <Text>{message('MSG06')}</Text>
      </SectionMessage>
    );
  } else if (!log) {
    body = <Spinner label="loading" />;
  } else {
    body = (
      <Stack space="space.300">
        {log.map((entry, index) => (
          <Stack key={index} space="space.100">
            <Text size="small" color="color.text.subtle">
              {formatTime(entry.askedAt, timeZone)}
            </Text>
            <Turn
              turn={{
                question: entry.question,
                answer: { outcome: entry.outcome, text: entry.answerText, citations: entry.citations },
              }}
            />
          </Stack>
        ))}
      </Stack>
    );
  }

  return (
    <ModalTransition>
      <Modal onClose={onClose}>
        <ModalHeader>
          <ModalTitle>Conversation log</ModalTitle>
        </ModalHeader>
        <ModalBody>{body}</ModalBody>
      </Modal>
    </ModalTransition>
  );
}

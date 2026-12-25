// "Ask T-Solve" — the Jira project page that asks the Knowledge Chatbot before an issue is created (STORY-010).
import React, { useEffect, useReducer, useRef, useState } from 'react';
import {
  Box,
  Button,
  ErrorMessage,
  Icon,
  Inline,
  SectionMessage,
  Spinner,
  Stack,
  Text,
  TextArea,
  useProductContext,
  xcss,
} from '@forge/react';
import { CreateIssueModal } from '@forge/jira-bridge';
import { askQuestion, getEligibility, linkConversationIssues, rateAnswer } from '../api/tsolveClient';
import { message } from '../messages';
import { canSend, conversationReducer, history, initialConversation, lastAnswer, questions } from './conversation';
import { createIssueContext } from './prefill';
import { Answer, Question, Turn } from './Turn';
import { validateQuestion } from './validation';

// The page's own labels (spec AC-010.1, AC-010.6 to AC-010.10; English only: user, 2026-11-11). The title "Ask T-Solve" is
// the manifest's: Jira prints it above the page, so the page shows no heading of its own (BUG-182).
const NOTE = 'Answers from T-Solve Solutions and Wiki';
// The card heading and the box placeholder come from the team's page design (user, 2026-11-11).
const CARD_TITLE = 'Ask T-Solve before creating a ticket';
const PLACEHOLDER = 'Describe your problem';
const SEND = 'Send';
const SOLVED = 'Solved';
const CREATE = 'Not solved, create ticket';
const SOLVED_TEXT = 'Your problem is solved. Thank you!';

const FIELD_CODES = ['MSG01', 'MSG02'];
// The outcomes the backend lets a user rate (chatbot AC-003.1); also the only outcomes that show the
// "Solved" / "Not solved, create ticket" buttons (AC-010.19).
const RATEABLE = ['ANSWERED', 'NO_SOURCE'];

// The eligibility status → what the page shows (AC-010.2, AC-010.14).
const ACCESS = { CONNECTED: 'connected', SITE_NOT_CONNECTED: 'site', PROJECT_NOT_CONNECTED: 'project' };

// Design tokens only, so the page follows Jira's light and dark themes.
const cardStyle = xcss({
  backgroundColor: 'elevation.surface.raised',
  borderColor: 'color.border',
  borderStyle: 'solid',
  borderWidth: 'border.width',
  borderRadius: 'radius.large',
  padding: 'space.200',
});
const growStyle = xcss({ flexGrow: 1 });
// A ticket source's Solution sits under its "[n] Solution from a ticket", indented as on the web (BUG-410).

export function AskTsolvePage() {
  const context = useProductContext();
  const projectId = context?.extension?.project?.id;
  const [access, setAccess] = useState('checking');
  const [conversation, dispatch] = useReducer(conversationReducer, initialConversation);
  // A ref, not state: Jira can still call the previous render's Send while the last edit crosses the bridge (BUG-644).
  const draft = useRef('');
  const [boxVersion, setBoxVersion] = useState(0);
  const [fieldError, setFieldError] = useState(null);
  const pendingQuestion = useRef(null);
  // AC-010.3: a new conversation each time the page opens; its answers are linked to the issues created from it.
  const [conversationId] = useState(() => globalThis.crypto.randomUUID());

  // The conversation exists only while this page is open (AC-010.12). Cancel its job polling on unmount.
  useEffect(() => () => pendingQuestion.current?.abort(), []);

  useEffect(() => {
    let active = true;
    // No T-Solve sign-in (KAN-294): only the site and the project must be connected. A failed check shows the box;
    // the question endpoint still refuses a project that is not connected (AC-010.11).
    getEligibility().then(
      ({ status }) => active && setAccess(ACCESS[status] ?? 'connected'),
      () => active && setAccess('connected'),
    );
    return () => {
      active = false;
    };
  }, []);

  const send = async () => {
    if (!canSend(conversation)) {
      return;
    }
    const question = draft.current;
    const invalid = validateQuestion(question);
    setFieldError(invalid);
    if (invalid) {
      return;
    }
    const earlier = history(conversation);
    pendingQuestion.current?.abort();
    const controller = new AbortController();
    pendingQuestion.current = controller;
    dispatch({ type: 'send', question });
    try {
      const answer = await askQuestion(question, earlier, undefined, { signal: controller.signal, conversationId });
      if (controller.signal.aborted) {
        return;
      }
      dispatch({ type: 'answer', answer });
      draft.current = '';
      setBoxVersion((version) => version + 1);
    } catch (failure) {
      if (controller.signal.aborted || failure?.name === 'AbortError') {
        return;
      }
      const code = failure?.code ?? 'MSG06';
      if (code === 'MSG124') {
        setAccess('site');
      } else if (code === 'MSG08') {
        setAccess('project');
      }
      if (FIELD_CODES.includes(code)) {
        setFieldError(code);
      }
      dispatch({ type: 'fail', code });
    } finally {
      if (pendingQuestion.current === controller) {
        pendingQuestion.current = null;
      }
    }
  };

  const edit = (value) => {
    if (typeof value !== 'string' || value === draft.current) return;
    draft.current = value;
    setFieldError(null);
  };

  // AC-010.15: the rating is a side effect; a failure changes nothing on the page and shows no message.
  // BUG-328: only a searched answer is rated; a greeting or a refused question is not.
  const rate = (rating) => {
    const answer = lastAnswer(conversation);
    const rateable = answer && RATEABLE.includes(answer.outcome);
    Promise.resolve(rateable && rateAnswer(answer.answerId, rating)).catch(() => {});
  };

  const solve = () => {
    rate('HELPFUL');
    dispatch({ type: 'solve' });
  };

  const openCreate = () => {
    const connected = access === 'connected';
    if (connected && conversation.status === 'answered') {
      rate('NOT_HELPFUL');
    }
    const modal = new CreateIssueModal({
      context: createIssueContext(
        projectId,
        connected ? questions(conversation) : [],
        connected ? lastAnswer(conversation) : null,
      ),
      // AC-010.20: Jira returns the issues created in the dialog ("Create another" gives several, Cancel none).
      // AC-010.22: a failed link shows nothing; the issue then has no conversation log.
      onClose: ({ payload } = {}) => {
        const issueIds = (payload ?? []).map((issue) => issue?.issueId).filter(Boolean);
        if (connected && issueIds.length > 0) {
          Promise.resolve(linkConversationIssues(conversationId, issueIds)).catch(() => {});
        }
      },
    });
    Promise.resolve(modal.open()).catch(() => {});
  };

  const createButton = (
    <Button iconBefore="issue-raise" onClick={openCreate} isDisabled={!projectId}>
      {CREATE}
    </Button>
  );
  const answered = conversation.status === 'answered';
  const lastIndex = conversation.turns.length - 1;

  return (
    <Box xcss={cardStyle}>
      <Stack space="space.200">
        <Inline spread="space-between" alignBlock="baseline" shouldWrap>
          <Inline space="space.100" alignBlock="center">
            <Icon glyph="ai-chat" label="" />
            <Text weight="semibold">{CARD_TITLE}</Text>
          </Inline>
          <Text size="small" color="color.text.subtlest">
            {NOTE}
          </Text>
        </Inline>
        {access === 'checking' && <Spinner label="loading" />}
        {(access === 'site' || access === 'project') && (
          <Stack space="space.200">
            <SectionMessage appearance="warning">
              <Text>{message(access === 'site' ? 'MSG124' : 'PROJECT_NOT_CONNECTED')}</Text>
            </SectionMessage>
            <Inline space="space.100">{createButton}</Inline>
          </Stack>
        )}
        {access === 'connected' && conversation.status === 'solved' && (
          <SectionMessage appearance="success">
            <Text>{SOLVED_TEXT}</Text>
          </SectionMessage>
        )}
        {access === 'connected' && conversation.status !== 'solved' && (
          <Stack space="space.200">
            {conversation.turns.map((turn, index) => (
              <Turn key={index} turn={turn}>
                {answered && index === lastIndex && RATEABLE.includes(turn.answer.outcome) && (
                  <Inline space="space.100" shouldWrap>
                    <Button iconBefore="check-mark" onClick={solve}>
                      {SOLVED}
                    </Button>
                    {createButton}
                  </Inline>
                )}
              </Turn>
            ))}
            {conversation.status === 'asking' && (
              <>
                <Question text={conversation.pending} />
                <Answer>
                  <Spinner label="loading" />
                </Answer>
              </>
            )}
            {conversation.status === 'failed' && !FIELD_CODES.includes(conversation.error) && (
              <SectionMessage appearance="error">
                <Text>{message('MSG06')}</Text>
              </SectionMessage>
            )}
            {conversation.status === 'failed' && <Inline space="space.100">{createButton}</Inline>}
            <Stack space="space.050">
              <Inline space="space.100" alignBlock="end">
                <Box xcss={growStyle}>
                  {/* Uncontrolled: a value sent back through the Forge bridge arrives late and undoes what a
                      Vietnamese input method rewrites (BUG-332). A new key empties it after an answer.
                      The box loses focus before Send gets its click, so onBlur hands over the text even if the
                      change event is late (BUG-644). */}
                  <TextArea
                    key={`question-${boxVersion}`}
                    id="tsolve-question"
                    defaultValue=""
                    placeholder={PLACEHOLDER}
                    minimumRows={1}
                    resize="smart"
                    onChange={(event) => edit(event.target.value)}
                    onBlur={(event) => edit(event.target.value)}
                    isDisabled={conversation.status === 'asking'}
                    isInvalid={fieldError != null}
                  />
                </Box>
                <Button appearance="primary" iconBefore="send" onClick={send} isDisabled={!canSend(conversation)}>
                  {SEND}
                </Button>
              </Inline>
              {fieldError && <ErrorMessage>{message(fieldError)}</ErrorMessage>}
            </Stack>
          </Stack>
        )}
      </Stack>
    </Box>
  );
}

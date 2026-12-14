// One question and its answer as the Ask T-Solve page shows it (STORY-010); the issue panel's conversation log
// reuses it so the log looks the same (jira-app AC-015.16).
import React from 'react';
import { Box, Code, Icon, Inline, Stack, Text, xcss } from '@forge/react';
import { message } from '../messages';
import { sourceLabel } from './prefill';

const SOURCES = 'Sources:';

// What the page shows for an answer other than ANSWERED (AC-010.7, AC-010.19), as the web chatbot.
// An outcome not listed here (one the backend may add later) shows MSG06.
const ANSWER_MESSAGES = { NO_SOURCE: 'MSG109', GREETING: 'MSG_NEW_5', OFF_TOPIC: 'MSG_NEW_6', INJECTION: 'MSG_NEW_7' };

// The Solution of a ticket source, with the web chatbot's section names (GBR-36: no ticket id, link or Project).
const SOLUTION_SECTIONS = [
  ['Symptoms', 'symptoms'],
  ['Root cause', 'rootCause'],
  ['Resolution steps', 'resolutionSteps'],
  ['Workaround', 'workaround'],
  ['Scope of applicability', 'scopeOfApplicability'],
];

const questionStyle = xcss({
  backgroundColor: 'color.background.selected',
  borderRadius: 'radius.large',
  paddingBlock: 'space.100',
  paddingInline: 'space.150',
  maxWidth: '75%',
});

const answerStyle = xcss({
  backgroundColor: 'elevation.surface.sunken',
  borderRadius: 'radius.large',
  padding: 'space.150',
  maxWidth: '85%',
});

const avatarStyle = xcss({
  backgroundColor: 'color.background.discovery',
  borderRadius: 'radius.full',
  padding: 'space.050',
});

const solutionStyle = xcss({ paddingInlineStart: 'space.300' });

/** The user's question, right-aligned like a chat bubble. */
export function Question({ text }) {
  return (
    <Inline alignInline="end">
      <Box xcss={questionStyle}>
        <Text>{text}</Text>
      </Box>
    </Inline>
  );
}

/** T-Solve's side of a turn, with its avatar. */
export function Answer({ children }) {
  return (
    <Inline space="space.100" alignBlock="start">
      <Box xcss={avatarStyle}>
        <Icon glyph="ai-agent" label="T-Solve" color="color.icon.discovery" />
      </Box>
      <Box xcss={answerStyle}>
        <Stack space="space.100">{children}</Stack>
      </Box>
    </Inline>
  );
}

/** One question and its answer, as the page shows it; the issue panel's conversation log reuses it (AC-015.16). */
export function Turn({ turn, children }) {
  const { question, answer } = turn;
  if (answer.outcome !== 'ANSWERED') {
    return (
      <Stack space="space.150">
        <Question text={question} />
        <Answer>
          <Text>{message(ANSWER_MESSAGES[answer.outcome] ?? 'MSG06')}</Text>
          {children}
        </Answer>
      </Stack>
    );
  }
  const sources = [...answer.citations].sort((a, b) => a.number - b.number);
  // As the web chatbot (BUG-410): "[n]" markers stand out in the text, each source has its own numbered line,
  // and a ticket source's Solution is listed under it. UI Kit cannot scroll to a source, so a marker is not a button.
  return (
    <Stack space="space.150">
      <Question text={question} />
      <Answer>
        <Text>
          {answer.text.split(/(\[\d+\])/).map((part, index) => (index % 2 === 0 ? part : <Code key={index}>{part}</Code>))}
        </Text>
        {sources.length > 0 && (
          <Stack space="space.100">
            <Text size="small" color="color.text.subtle">
              {SOURCES}
            </Text>
            {sources.map((citation) => (
              <Stack key={citation.number} space="space.050">
                <Text color={citation.type === 'WIKI_DOCUMENT' ? 'color.link' : undefined}>{sourceLabel(citation)}</Text>
                {citation.type === 'TICKET_SOLUTION' && (
                  <Box xcss={solutionStyle}>
                    <Stack space="space.100">
                      {SOLUTION_SECTIONS.filter(([, field]) => citation.solution[field]).map(([label, field]) => (
                        <Stack key={field} space="space.025">
                          <Text size="small" weight="semibold">
                            {label}
                          </Text>
                          <Text size="small">{citation.solution[field]}</Text>
                        </Stack>
                      ))}
                    </Stack>
                  </Box>
                )}
              </Stack>
            ))}
          </Stack>
        )}
        {children}
      </Answer>
    </Stack>
  );
}

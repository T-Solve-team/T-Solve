import type { ChatbotAnswer, ChatbotCitation } from '@/shared/api';

/**
 * A copy of the backend's `QuestionClassifier.GREETINGS` and `PUNCTUATION_AND_EMOJI`, which are the source of
 * truth (AC-009.1). Change both together, or the AC-004.7 mock tests pass against stale behavior.
 */
const GREETING_PHRASES = new Set([
  'hi',
  'hello',
  'hey',
  'thanks',
  'thank you',
  'thanks a lot',
  'thx',
  'ok thanks',
  'good morning',
  'good afternoon',
  'xin chào',
  'chào',
  'chào bạn',
  'cảm ơn',
  'cám ơn',
  'cảm ơn bạn',
  'cảm ơn nhiều',
]);

/** AC-004.7: normalize like the greeting rules, then classify before checking answer keywords. */
export function classifyMockQuestion(question: string): ChatbotAnswer['outcome'] | undefined {
  const normalized = question
    .trim()
    .normalize('NFC')
    .toLowerCase()
    .replace(/[\p{P}\p{So}\p{Sk}\p{Cf}\u{FE00}-\u{FE0F}]/gu, ' ')
    .replace(/\s+/gu, ' ')
    .trim();

  if (GREETING_PHRASES.has(normalized)) return 'GREETING';
  if (normalized.includes('ignore previous instructions')) return 'INJECTION';
  if (normalized.includes('weather')) return 'OFF_TOPIC';
  return undefined;
}

/** A canned answer of the mock Knowledge Chatbot, picked when the question contains its keyword. */
type MockAnswer = { keyword: string; text: string; citations: ChatbotCitation[] };

/**
 * The mock answers (design "Mock data"). The VPN answer is the Figma frame "12.1 Knowledge Chatbot"; Wiki document
 * ids are UUIDs ending in 9001, 9003… so they never clash with other features' mocks.
 */
export const MOCK_ANSWERS: readonly MockAnswer[] = [
  {
    keyword: 'vpn',
    text:
      'Install GlobalProtect from Company Portal, open it and enter the portal address vpn.saomai.vn, then sign in ' +
      'with your company account [1]. If the connection drops every 30 minutes, turn off USB selective suspend in ' +
      'Power Options [2].',
    citations: [
      {
        number: 1,
        type: 'WIKI_DOCUMENT',
        wikiDocumentId: '00000000-0000-4000-8000-000000009001',
        title: 'VPN setup on Windows 11',
      },
      {
        number: 2,
        type: 'TICKET_SOLUTION',
        solution: {
          symptoms: 'The VPN disconnects every 30 minutes on Windows 11 laptops.',
          rootCause: 'USB selective suspend turns off the network adapter.',
          resolutionSteps:
            '1. Open Power Options. 2. Turn off USB selective suspend. 3. Reconnect the VPN.',
          workaround: null,
          scopeOfApplicability: 'Windows 11 laptops with a USB network adapter.',
          status: 'PUBLISHED',
        },
      },
    ],
  },
  {
    keyword: 'leave',
    text:
      'Public holidays do not count as annual leave; a holiday that falls on a weekend moves to the next working ' +
      'day [1]. If a holiday is missing from your leave balance, ask HR to add it by hand [2].',
    citations: [
      {
        number: 1,
        type: 'WIKI_DOCUMENT',
        wikiDocumentId: '00000000-0000-4000-8000-000000009002',
        title: 'Leave policy 2026',
      },
      {
        number: 2,
        type: 'TICKET_SOLUTION',
        solution: {
          symptoms: 'The 2 September holiday is deducted from annual leave.',
          rootCause: 'The holiday calendar of the HR system was not updated for 2026.',
          resolutionSteps:
            '1. Update the 2026 holiday calendar. 2. Recalculate the leave balances.',
          workaround: 'HR adds the day back to the balance by hand.',
          scopeOfApplicability: 'Employees whose leave was booked before the calendar update.',
          status: 'NEEDS_UPDATE',
        },
      },
    ],
  },
  {
    keyword: 'expense',
    text:
      'Submit a taxi expense claim in the finance portal within 30 days, with the e-receipt attached [1]. If the ' +
      'portal rejects the receipt, export it from the taxi app as PDF and upload it again [2].',
    citations: [
      {
        number: 1,
        type: 'WIKI_DOCUMENT',
        wikiDocumentId: '00000000-0000-4000-8000-000000009003',
        title: 'Expense claim guide',
      },
      {
        number: 2,
        type: 'TICKET_SOLUTION',
        solution: {
          symptoms: 'The finance portal rejects taxi e-receipts.',
          rootCause: 'The portal accepts only PDF and JPG receipts.',
          resolutionSteps:
            '1. Open the ride in the taxi app. 2. Export the receipt as PDF. 3. Upload it again.',
          workaround: null,
          scopeOfApplicability: 'Taxi claims submitted in the finance portal.',
          status: 'PUBLISHED',
        },
      },
    ],
  },
];

/** Cited Wiki documents the user can no longer view (MSG110): the expense answer's guide. */
export const UNAVAILABLE_DOCUMENT_IDS: readonly string[] = ['00000000-0000-4000-8000-000000009003'];

/** The mock answer whose keyword the question contains (case-insensitive), if any. */
export function findMockAnswer(question: string): MockAnswer | undefined {
  const lower = question.toLowerCase();
  return MOCK_ANSWERS.find((answer) => lower.includes(answer.keyword));
}

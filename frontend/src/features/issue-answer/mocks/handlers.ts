import { delay, http, HttpResponse, type HttpHandler } from 'msw';
import type { IssueAnswerPreview, IssueAnswerView } from '@/shared/api';
import { MOCK_DELAY_MS, problem } from '@/shared/api/mocks';

/** Mock answer links (dev): open `/answer/<token>` with one of these tokens; any other token is unknown (404). */
export const MOCK_TOKENS = {
  solved: 'mock-solved-token',
  notSolved: 'mock-not-solved-token',
  solvedNotClosed: 'mock-solved-not-closed-token',
  answered: 'mock-answered-token',
  jiraDown: 'mock-jira-down-token',
} as const;

const ISSUE = { issueKey: 'ITSUP-42', summary: 'VPN disconnects every 10 minutes' };

const VIEWS: Record<string, IssueAnswerView> = {
  [MOCK_TOKENS.solved]: {
    ...ISSUE,
    answer: 'SOLVED',
    recorded: true,
    reasonAllowed: false,
    closed: true,
  },
  [MOCK_TOKENS.solvedNotClosed]: {
    ...ISSUE,
    answer: 'SOLVED',
    recorded: true,
    reasonAllowed: false,
    closed: false,
  },
  [MOCK_TOKENS.notSolved]: {
    ...ISSUE,
    answer: 'NOT_SOLVED',
    recorded: true,
    reasonAllowed: true,
    closed: false,
  },
  [MOCK_TOKENS.answered]: {
    ...ISSUE,
    answer: 'SOLVED',
    recorded: false,
    reasonAllowed: false,
    closed: false,
  },
};

const LINKS: Record<string, IssueAnswerPreview> = {
  [MOCK_TOKENS.solved]: { ...ISSUE, answer: 'SOLVED', confirmable: true, reasonAllowed: false },
  [MOCK_TOKENS.solvedNotClosed]: {
    ...ISSUE,
    answer: 'SOLVED',
    confirmable: true,
    reasonAllowed: false,
  },
  [MOCK_TOKENS.notSolved]: {
    ...ISSUE,
    answer: 'NOT_SOLVED',
    confirmable: true,
    reasonAllowed: false,
  },
  [MOCK_TOKENS.answered]: { ...ISSUE, answer: 'SOLVED', confirmable: false, reasonAllowed: false },
  [MOCK_TOKENS.jiraDown]: { ...ISSUE, answer: 'SOLVED', confirmable: true, reasonAllowed: false },
};

/** The mocks keep no state. */
export function resetMockData(): void {}

export const handlers: HttpHandler[] = [
  http.get('*/api/v1/issue-answers/:token', async ({ params }) => {
    await delay(MOCK_DELAY_MS);
    const link = LINKS[String(params.token)];
    return link ? HttpResponse.json(link) : problem(404, 'MSG06');
  }),
  http.post('*/api/v1/issue-answers/:token', async ({ params }) => {
    await delay(MOCK_DELAY_MS);
    const token = String(params.token);
    if (token === MOCK_TOKENS.jiraDown) return problem(503, 'MSG06');
    const view = VIEWS[token];
    return view ? HttpResponse.json(view) : problem(404, 'MSG06');
  }),
  http.post('*/api/v1/issue-answers/:token/reason', async () => {
    await delay(MOCK_DELAY_MS);
    return new HttpResponse(null, { status: 204 });
  }),
];

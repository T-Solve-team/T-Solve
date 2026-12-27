import type {
  IssueAssistDetail,
  IssueAssistSource,
  IssueAssistSummary,
  IssueAssistWrongMark,
  SuggestionResultDetail,
} from '@/shared/api';

export const MOCK_WORKSPACE = 'current';
export const PROJECTS = {
  ITSUP: { projectId: '00000000-0000-4000-8000-000000000101', key: 'ITSUP' },
  ITNET: { projectId: '00000000-0000-4000-8000-000000000102', key: 'ITNET' },
  HRHELP: { projectId: '00000000-0000-4000-8000-000000000201', key: 'HRHELP' },
} as const;

export type MockSuggestionResult = SuggestionResultDetail & { workspaceId: string };

const WIKI_SOURCES = [
  {
    documentId: '00000000-0000-4000-8000-000000000a01',
    title: 'VPN troubleshooting',
    isAvailable: true,
  },
  {
    documentId: '00000000-0000-4000-8000-000000000a02',
    title: 'Archived network guide',
    isAvailable: false,
  },
];

const supportResults: MockSuggestionResult[] = Array.from({ length: 25 }, (_, index) => {
  const number = 1001 + index;
  const issueKey = `ITSUP-${number}`;
  const isNoSuggestion = number === 1003;
  const suggestion = isNoSuggestion
    ? null
    : number === 1002
      ? '<script>alert(1)</script> Follow the documented VPN reset steps.'
      : 'Check the VPN configuration, then retry the connection.';
  return {
    workspaceId: MOCK_WORKSPACE,
    issueKey,
    jiraIssueUrl:
      number === 1004 ? 'javascript:alert(1)' : `https://jira.example/browse/${issueKey}`,
    project: PROJECTS.ITSUP,
    createdAt:
      number === 1001
        ? '2026-11-01T10:00:00Z'
        : new Date(Date.parse('2026-10-15T00:00:00Z') + index * 60 * 60 * 1000).toISOString(),
    ticketSourceCount: 2,
    wikiSourceCount: number === 1001 ? 2 : 1,
    suggestedSolutionExcerpt: suggestion,
    suggestedSolution: suggestion,
    reporterAnswer: isNoSuggestion ? null : index % 3 === 0 ? 'YES' : index % 3 === 1 ? 'NO' : null,
    wikiSources:
      number === 1001 ? WIKI_SOURCES : [WIKI_SOURCES[0]].filter((item) => item !== undefined),
  };
});

export const MOCK_SUGGESTION_RESULTS: MockSuggestionResult[] = [
  ...supportResults,
  {
    workspaceId: MOCK_WORKSPACE,
    issueKey: 'ITNET-2001',
    jiraIssueUrl: 'https://jira.example/browse/ITNET-2001',
    project: PROJECTS.ITNET,
    createdAt: '2026-11-01T16:59:59.999Z',
    ticketSourceCount: 1,
    wikiSourceCount: 0,
    suggestedSolutionExcerpt: 'Check the network gateway.',
    suggestedSolution: 'Check the network gateway.',
    reporterAnswer: 'YES',
    wikiSources: [],
  },
  {
    workspaceId: MOCK_WORKSPACE,
    issueKey: 'ITNET-2002',
    jiraIssueUrl: null,
    project: PROJECTS.ITNET,
    createdAt: '2026-11-01T17:00:00Z',
    ticketSourceCount: 0,
    wikiSourceCount: 0,
    suggestedSolutionExcerpt: null,
    suggestedSolution: null,
    reporterAnswer: null,
    wikiSources: [],
  },
  {
    workspaceId: MOCK_WORKSPACE,
    issueKey: 'HRHELP-3001',
    jiraIssueUrl: 'https://jira.example/browse/HRHELP-3001',
    project: PROJECTS.HRHELP,
    createdAt: '2026-11-01T08:00:00Z',
    ticketSourceCount: 0,
    wikiSourceCount: 1,
    suggestedSolutionExcerpt: 'Read the leave policy.',
    suggestedSolution: 'Read the leave policy.',
    reporterAnswer: 'NO',
    wikiSources: [WIKI_SOURCES[0]].filter((item) => item !== undefined),
  },
  {
    workspaceId: 'foreign',
    issueKey: 'ITSUP-9999',
    jiraIssueUrl: 'https://jira.foreign.example/browse/ITSUP-9999',
    project: PROJECTS.ITSUP,
    createdAt: '2026-11-02T10:00:00Z',
    ticketSourceCount: 1,
    wikiSourceCount: 0,
    suggestedSolutionExcerpt: 'Foreign private data',
    suggestedSolution: 'Foreign private data',
    reporterAnswer: 'YES',
    wikiSources: [],
  },
];

type MockIssueAssist = {
  summary: IssueAssistSummary;
  detail: Pick<
    IssueAssistDetail,
    'suggestedSolution' | 'sources' | 'restrictedSourceCount' | 'possibleDuplicate' | 'timeline'
  >;
  wrongMarks: [accountId: string, mark: IssueAssistWrongMark][];
  reporterEmail: string;
  workspaceId: string;
};

const ISSUE_ASSIST_SOURCES: IssueAssistSource[] = [
  {
    type: 'TICKET',
    id: '5ea70000-0000-4000-8000-000000000001',
    title: 'VPN disconnects every 10 minutes on home Wi-Fi',
    similarity: 0.83,
  },
  {
    type: 'WIKI',
    id: '00000000-0000-4000-8000-000000009001',
    title: 'VPN connection guide',
    similarity: 0.77,
  },
];

/** Titles by issue key; any other mock issue gets one of the common titles. */
const ISSUE_TITLES: Record<string, string> = {
  'ITSUP-1001': 'VPN disconnects every 10 minutes when I work from home',
  'ITNET-2001': 'Meeting room Wi-Fi asks for the password again and again',
  'HRHELP-3001': 'Leave balance is wrong after the year change',
};
const COMMON_TITLES = [
  'Outlook keeps asking for my password',
  'Shared printer on floor 3 is offline',
  'Laptop is very slow after the last update',
  'Cannot open the finance shared folder',
];

/** ITSUP-1002 was recorded before the tracker stored titles. */
function issueTitle(issueKey: string, index: number): string | null {
  if (issueKey === 'ITSUP-1002') return null;
  return ISSUE_TITLES[issueKey] ?? COMMON_TITLES[index % COMMON_TITLES.length] ?? null;
}

const POSSIBLE_DUPLICATE = {
  issueKey: 'ITSUP-990',
  jiraIssueUrl: 'https://jira.example/browse/ITSUP-990',
  similarity: 0.91,
};

export const MOCK_ISSUE_ASSIST: MockIssueAssist[] = MOCK_SUGGESTION_RESULTS.map((row, index) => {
  const isDuplicate = row.issueKey === 'ITSUP-1001';
  const legacy = row.issueKey === 'ITSUP-1002' || row.issueKey === 'ITNET-2002';
  const suggestedSolution = isDuplicate ? 'Reset the VPN credential cache.' : row.suggestedSolution;
  const sources = suggestedSolution && row.project.key === 'ITSUP' ? ISSUE_ASSIST_SOURCES : [];
  return {
    summary: {
      issueKey: row.issueKey,
      issueSummary: issueTitle(row.issueKey, index),
      jiraIssueUrl: row.jiraIssueUrl,
      project: row.project,
      createdAt: row.issueKey === 'ITSUP-1002' ? '2026-11-01T09:30:00Z' : row.createdAt,
      classification: legacy ? null : isDuplicate || !suggestedSolution ? 'COMPLEX' : 'SIMPLE',
      complexReason: isDuplicate ? 'POSSIBLE_DUPLICATE' : null,
      confidence: legacy || !suggestedSolution ? null : isDuplicate ? 0.64 : 0.88,
      possibleDuplicateKey: isDuplicate ? POSSIBLE_DUPLICATE.issueKey : null,
      outcome: legacy
        ? null
        : isDuplicate
          ? 'HANDED_TO_PERSON'
          : !suggestedSolution
            ? 'NO_SUGGESTION'
            : row.reporterAnswer === 'YES'
              ? 'SOLVED_AUTOMATICALLY'
              : row.reporterAnswer === 'NO'
                ? 'REOPENED'
                : 'WAITING_FOR_REPORTER',
      resolverName: isDuplicate ? 'Phạm Quốc Bảo' : null,
    },
    detail: {
      suggestedSolution,
      sources,
      restrictedSourceCount: isDuplicate ? 2 : 0,
      possibleDuplicate: isDuplicate ? POSSIBLE_DUPLICATE : null,
      timeline: isDuplicate
        ? [
            {
              type: 'COMMENTED',
              at: '2026-11-01T10:01:00Z',
              actorName: null,
              reason: null,
              previousResolverName: null,
              resolverName: null,
            },
            {
              type: 'HANDED_OVER',
              at: '2026-11-01T10:02:00Z',
              actorName: 'Phạm Quốc Bảo',
              reason: null,
              previousResolverName: null,
              resolverName: null,
            },
          ]
        : [],
    },
    wrongMarks: isDuplicate
      ? [
          [
            '00000000-0000-4000-8000-000000000005',
            {
              resolverName: 'Ngô Thị Mai',
              reason: 'OUTDATED',
              text: 'The GlobalProtect menu moved in v6.',
              markedAt: '2026-11-01T10:05:00Z',
            },
          ],
        ]
      : [],
    reporterEmail: isDuplicate ? 'lan.tran@company.example' : 'other.reporter@company.example',
    workspaceId: row.workspaceId,
  };
});

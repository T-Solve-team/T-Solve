import type {
  MemberCandidateResponse,
  MyProjectRow,
  ProjectMemberResponse,
  ProjectSettings,
  ProjectSummaryResponse,
  SiteProjectRow,
  SuggestionAccuracy,
} from '@/shared/api';

/** The Project ids of the session fixtures (src/mocks/session.ts): the Project Manager manages both. */
export const ITSUP_ID = '00000000-0000-4000-8000-000000000101';
export const ITNET_ID = '00000000-0000-4000-8000-000000000102';
export const LEGACY_ID = '00000000-0000-4000-8000-000000000103';
export const WAIT_ID = '00000000-0000-4000-8000-000000000104';

export const PROJECTS: ProjectSummaryResponse[] = [
  {
    id: ITSUP_ID,
    jiraProjectKey: 'ITSUP',
    jiraProjectName: 'IT Support',
    departmentName: 'IT',
    projectManagers: ['Đỗ Minh Quân'],
    status: 'ACTIVE',
    state: 'ACTIVE',
    waitingReason: null,
  },
  {
    id: ITNET_ID,
    jiraProjectKey: 'ITNET',
    jiraProjectName: 'IT Network',
    departmentName: 'IT',
    projectManagers: ['Đỗ Minh Quân'],
    status: 'REMOVED',
    state: 'REMOVED',
    waitingReason: null,
  },
  {
    id: LEGACY_ID,
    jiraProjectKey: 'LEGACY',
    jiraProjectName: null,
    departmentName: 'IT',
    projectManagers: ['Đỗ Minh Quân'],
    status: 'ACTIVE',
    state: 'ACTIVE',
    waitingReason: null,
  },
  {
    id: WAIT_ID,
    jiraProjectKey: 'WAIT',
    jiraProjectName: 'Waiting board',
    departmentName: null,
    projectManagers: [],
    status: 'ACTIVE',
    state: 'WAITING_TO_COMPLETE',
    waitingReason: { code: 'NO_PROJECT_MANAGER', people: [] },
  },
];

export function initialSiteProjects(): SiteProjectRow[] {
  return [
    {
      jiraProjectKey: 'HR',
      name: 'People requests',
      categoryName: 'People',
      state: 'NOT_IN_TSOLVE',
      notInJira: false,
      projectId: null,
      departmentName: null,
      projectManagers: [],
      waitingReason: null,
    },
    {
      jiraProjectKey: 'ITNET',
      name: 'IT Network',
      categoryName: 'IT',
      state: 'REMOVED',
      notInJira: false,
      projectId: ITNET_ID,
      departmentName: 'IT',
      projectManagers: ['Đỗ Minh Quân'],
      waitingReason: null,
    },
    {
      jiraProjectKey: 'ITSUP',
      name: 'IT Support',
      categoryName: 'IT',
      state: 'ACTIVE',
      notInJira: false,
      projectId: ITSUP_ID,
      departmentName: 'IT',
      projectManagers: ['Đỗ Minh Quân'],
      waitingReason: null,
    },
    {
      jiraProjectKey: 'LEGACY',
      name: null,
      categoryName: null,
      state: 'ACTIVE',
      notInJira: true,
      projectId: LEGACY_ID,
      departmentName: 'IT',
      projectManagers: ['Đỗ Minh Quân'],
      waitingReason: null,
    },
    {
      jiraProjectKey: 'WAIT',
      name: 'Waiting board',
      categoryName: null,
      state: 'WAITING_TO_COMPLETE',
      notInJira: false,
      projectId: WAIT_ID,
      departmentName: null,
      projectManagers: [],
      waitingReason: { code: 'NO_PROJECT_MANAGER', people: [] },
    },
  ];
}

export function initialMyProjects(): MyProjectRow[] {
  return [
    {
      projectId: ITNET_ID,
      jiraProjectKey: 'ITNET',
      departmentName: 'IT',
      projectManagers: ['Đỗ Minh Quân'],
      resolverCount: 0,
      status: 'REMOVED',
      state: 'REMOVED',
      waitingReason: null,
    },
    {
      projectId: ITSUP_ID,
      jiraProjectKey: 'ITSUP',
      departmentName: 'IT',
      projectManagers: ['Đỗ Minh Quân'],
      resolverCount: 1,
      status: 'ACTIVE',
      state: 'ACTIVE',
      waitingReason: null,
    },
  ];
}

export const DEFAULT_PROJECT_SETTINGS_DEFAULTS: ProjectSettings['defaults'] = {
  confidenceThreshold: 0.7,
  helpfulRate: 0.5,
  minRatings: 5,
  wrongMarks: 2,
  wrongDays: 30,
};

function defaultSettings(): ProjectSettings {
  return {
    assistEnabled: true,
    confidenceThreshold: null,
    autoClose: { enabled: false, reminderHours: 8, closeHours: 16 },
    defaultResolverId: null,
    needsUpdate: { helpfulRate: null, minRatings: null, wrongMarks: null, wrongDays: null },
    reviewRange: 3,
    defaults: { ...DEFAULT_PROJECT_SETTINGS_DEFAULTS },
  };
}

export function initialProjectSettings(): Record<string, ProjectSettings> {
  return {
    [ITSUP_ID]: defaultSettings(),
    [ITNET_ID]: defaultSettings(),
    [LEGACY_ID]: defaultSettings(),
    [WAIT_ID]: defaultSettings(),
  };
}

export const MOCK_SUGGESTION_ACCURACY: Record<string, SuggestionAccuracy> = {
  [ITSUP_ID]: {
    enoughData: true,
    points: [
      { threshold: 0.7, answered: 40, solvedShare: 0.85 },
      { threshold: 0.8, answered: 25, solvedShare: 0.92 },
    ],
  },
  [ITNET_ID]: { enoughData: false, points: [] },
};

const QUAN = {
  userId: '00000000-0000-4000-8000-000000000003',
  fullName: 'Đỗ Minh Quân',
  email: 'quan.do@company.example',
};
const LAN = {
  userId: '00000000-0000-4000-8000-000000000002',
  fullName: 'Trần Thị Lan',
  email: 'lan.tran@company.example',
};

/** Active Ticket Resolvers of the Workspace; the ones not in a Project are its candidates. */
export const TICKET_RESOLVERS: MemberCandidateResponse[] = [
  LAN,
  {
    userId: '00000000-0000-4000-8000-000000000301',
    fullName: 'Phạm Quốc Bảo',
    email: 'bao.pham@company.example',
  },
  {
    userId: '00000000-0000-4000-8000-000000000302',
    fullName: 'Ngô Thị Mai',
    email: 'mai.ngo@company.example',
  },
  {
    userId: '00000000-0000-4000-8000-000000000303',
    fullName: 'Bùi Văn Hùng',
    email: 'hung.bui@company.example',
  },
  {
    userId: '00000000-0000-4000-8000-000000000304',
    fullName: null,
    email: 'new.tr@company.example',
  },
];

export function initialMembers(): Record<string, ProjectMemberResponse[]> {
  return {
    [ITSUP_ID]: [
      { ...QUAN, role: 'PROJECT_MANAGER', dateAdded: '2026-09-15T02:00:00Z' },
      { ...LAN, role: 'MEMBER', dateAdded: '2026-10-01T18:30:00Z' },
    ],
    [ITNET_ID]: [{ ...QUAN, role: 'PROJECT_MANAGER', dateAdded: '2026-09-20T02:00:00Z' }],
    [LEGACY_ID]: [{ ...QUAN, role: 'PROJECT_MANAGER', dateAdded: '2026-09-21T02:00:00Z' }],
    [WAIT_ID]: [],
  };
}

/** The Jira project roles of every mock Project (STORY-011), without the app role the backend leaves out. */
export const JIRA_ROLES = [
  { id: 10014, name: 'Administrator' },
  { id: 10015, name: 'Member' },
  { id: 10016, name: 'Viewer' },
];

/**
 * The people of each Jira role, with the T-Solve account each Jira account is linked to (null = not linked), and the
 * role's group actors.
 */
export const JIRA_ROLE_PEOPLE: Record<
  number,
  {
    people: { jiraAccountId: string; displayName: string; userId: string | null }[];
    groups: string[];
  }
> = {
  10014: {
    people: [{ jiraAccountId: 'jira-quan', displayName: 'Quân Admin', userId: QUAN.userId }],
    groups: [],
  },
  10015: {
    people: [
      {
        jiraAccountId: 'jira-bao',
        displayName: 'Bảo Phạm',
        userId: '00000000-0000-4000-8000-000000000301',
      },
      { jiraAccountId: 'jira-lan', displayName: 'Lan Trần', userId: LAN.userId },
      { jiraAccountId: 'jira-guest', displayName: 'Guest Contractor', userId: null },
      {
        jiraAccountId: 'jira-mai',
        displayName: 'Mai Ngô',
        userId: '00000000-0000-4000-8000-000000000302',
      },
    ],
    groups: ['it-support-team'],
  },
  10016: { people: [], groups: [] },
};

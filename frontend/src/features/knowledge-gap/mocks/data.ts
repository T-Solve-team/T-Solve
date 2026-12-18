import type {
  KnowledgeGapAssignee,
  KnowledgeGapDepartment,
  KnowledgeGapDetail,
  KnowledgeGapLinkType,
} from '@/shared/api';

const WORKSPACE_ZONE = 'Asia/Ho_Chi_Minh';
const DAY_MS = 24 * 60 * 60 * 1000;

/** Department ids match the mock session (src/mocks/session.ts). */
export const DEPARTMENT_IDS = {
  it: '00000000-0000-4000-8000-0000000000d1',
  hr: '00000000-0000-4000-8000-0000000000d2',
} as const;

/** A Department with an id (the lookup's "No Department" choice has none and is added by the handler). */
type MockDepartment = KnowledgeGapDepartment & { id: string };

const IT_DEPARTMENT: MockDepartment = { id: DEPARTMENT_IDS.it, name: 'IT' };
const HR_DEPARTMENT: MockDepartment = { id: DEPARTMENT_IDS.hr, name: 'HR' };

export const MOCK_DEPARTMENTS: readonly MockDepartment[] = [HR_DEPARTMENT, IT_DEPARTMENT];

/** Eligible Accounts (Active PM, TR or KM) match the fixture users in src/mocks/session.ts. */
export const ASSIGNEE_IDS = {
  pm: '00000000-0000-4000-8000-000000000003',
  tr: '00000000-0000-4000-8000-000000000004',
  trTwoDepartments: '00000000-0000-4000-8000-000000000005',
  km: '00000000-0000-4000-8000-000000000006',
  pmKm: '00000000-0000-4000-8000-000000000007',
  adminTr: '00000000-0000-4000-8000-000000000008',
} as const;

/** Employee-only fixture account id (ineligible for Knowledge gap assignment, AC-004.6). */
export const INELIGIBLE_ASSIGNEE_ID = '00000000-0000-4000-8000-000000000002';

/** Every seeded Account has a full name, so the handlers never fall back to the email. */
type MockAssignee = KnowledgeGapAssignee & { fullName: string };

export const MOCK_ASSIGNEES: readonly MockAssignee[] = [
  { id: ASSIGNEE_IDS.pm, fullName: 'Đỗ Minh Quân', email: 'quan.do@company.example' },
  { id: ASSIGNEE_IDS.adminTr, fullName: 'Hoàng Minh Đức', email: 'duc.hoang@company.example' },
  { id: ASSIGNEE_IDS.km, fullName: 'Lê Thu Hương', email: 'huong.le@company.example' },
  { id: ASSIGNEE_IDS.trTwoDepartments, fullName: 'Ngô Thị Mai', email: 'mai.ngo@company.example' },
  { id: ASSIGNEE_IDS.tr, fullName: 'Phạm Quốc Bảo', email: 'bao.pham@company.example' },
  { id: ASSIGNEE_IDS.pmKm, fullName: 'Võ Thanh Tâm', email: 'tam.vo@company.example' },
];

/** Linkable Published Solutions and Wiki pages match the seeded search and wiki mocks. */
export const LINK_IDS = {
  companySolution: '5ea70000-0000-4000-8000-000000000001',
  itSolution: '5ea70000-0000-4000-8000-000000000002',
  companyWiki: '00000000-0000-4000-8000-000000009001',
  hrHandbookWiki: '00000000-0000-4000-8000-000000009002',
  itOnlyWiki: '00000000-0000-4000-8000-000000009003',
  unknown: '00000000-0000-4000-8000-000000009999',
} as const;

export type MockLinkTarget = {
  type: KnowledgeGapLinkType;
  id: string;
  title: string;
  /** Null means company-wide (openable by any eligible closer). */
  departmentId: string | null;
};

export const MOCK_LINK_TARGETS: readonly MockLinkTarget[] = [
  {
    type: 'SOLUTION',
    id: LINK_IDS.companySolution,
    title: 'VPN disconnects every 10 minutes on home Wi-Fi',
    departmentId: null,
  },
  {
    type: 'SOLUTION',
    id: LINK_IDS.itSolution,
    title: 'VPN cannot connect after the Windows update',
    departmentId: DEPARTMENT_IDS.it,
  },
  {
    type: 'SOLUTION',
    id: '5ea70000-0000-4000-8000-000000000003',
    title: 'Remote desktop over VPN is very slow',
    departmentId: DEPARTMENT_IDS.it,
  },
  {
    type: 'SOLUTION',
    id: '5ea70000-0000-4000-8000-000000000004',
    title: 'Switch port flapping on floor 4 access switch',
    departmentId: DEPARTMENT_IDS.it,
  },
  {
    type: 'SOLUTION',
    id: '5ea70000-0000-4000-8000-000000000005',
    title: 'Shared mailbox not visible in Outlook',
    departmentId: null,
  },
  {
    type: 'SOLUTION',
    id: '5ea70000-0000-4000-8000-000000000006',
    title: 'Teams notifications not showing on Windows',
    departmentId: null,
  },
  {
    type: 'SOLUTION',
    id: '5ea70000-0000-4000-8000-000000000007',
    title: 'OneDrive sync stuck at processing changes',
    departmentId: DEPARTMENT_IDS.it,
  },
  {
    type: 'SOLUTION',
    id: '5ea70000-0000-4000-8000-000000000008',
    title: 'Guest Wi-Fi portal does not load',
    departmentId: DEPARTMENT_IDS.it,
  },
  {
    type: 'SOLUTION',
    id: '5ea70000-0000-4000-8000-000000000009',
    title: 'Leave balance not updated after approval',
    departmentId: DEPARTMENT_IDS.hr,
  },
  {
    type: 'SOLUTION',
    id: '5ea70000-0000-4000-8000-000000000010',
    title: 'New employee cannot see onboarding checklist',
    departmentId: null,
  },
  {
    type: 'SOLUTION',
    id: '5ea70000-0000-4000-8000-000000000011',
    title: 'Cannot download tax statement',
    departmentId: null,
  },
  {
    type: 'SOLUTION',
    id: '5ea70000-0000-4000-8000-000000000012',
    title: 'Bank account change not saved',
    departmentId: DEPARTMENT_IDS.hr,
  },
  {
    type: 'WIKI_PAGE',
    id: LINK_IDS.companyWiki,
    title: 'VPN connection guide',
    departmentId: null,
  },
  {
    type: 'WIKI_PAGE',
    id: LINK_IDS.hrHandbookWiki,
    title: 'Employee handbook',
    departmentId: null,
  },
  {
    type: 'WIKI_PAGE',
    id: LINK_IDS.itOnlyWiki,
    title: 'IT support procedures',
    departmentId: DEPARTMENT_IDS.it,
  },
];

/** Fixed UUIDs for the seeded topics; e0001 and e0002 match the notifications mock links. */
export const GAP_IDS = {
  itOverdue: '00000000-0000-4000-8000-0000000e0001',
  hrReopened: '00000000-0000-4000-8000-0000000e0002',
  itUnassigned: '00000000-0000-4000-8000-0000000e0003',
  noDepartment: '00000000-0000-4000-8000-0000000e0004',
  itClosed: '00000000-0000-4000-8000-0000000e0005',
  hrUnassigned: '00000000-0000-4000-8000-0000000e0006',
} as const;

/** Today's yyyy-MM-dd date in the Workspace time zone (Asia/Ho_Chi_Minh, AC-003.6 / AC-004.5). */
export function todayInWorkspaceZone(now = new Date()): string {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: WORKSPACE_ZONE,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).formatToParts(now);
  // formatToParts always returns the year, month and day parts asked for above.
  const { year, month, day } = Object.fromEntries(
    parts.map((part) => [part.type, part.value]),
  ) as Record<'year' | 'month' | 'day', string>;
  return `${year}-${month}-${day}`;
}

function addDays(isoDate: string, days: number): string {
  return new Date(Date.parse(`${isoDate}T00:00:00Z`) + days * DAY_MS).toISOString().slice(0, 10);
}

/**
 * Six seeded Knowledge gaps covering AC-010.10: two Departments (IT, HR), one No Department,
 * a closed topic, a reopened topic and an overdue topic.
 */
export function seedKnowledgeGaps(now = new Date()): KnowledgeGapDetail[] {
  const today = todayInWorkspaceZone(now);
  const ago = (days: number) => new Date(now.getTime() - days * DAY_MS).toISOString();

  return [
    {
      id: GAP_IDS.itOverdue,
      title: 'How to reset a shared mailbox',
      department: { ...IT_DEPARTMENT },
      status: 'OPEN',
      reopened: false,
      signalCount: 14,
      signalCountLast30Days: 9,
      lastSignalAt: ago(1),
      assignee: { id: ASSIGNEE_IDS.tr, name: 'Phạm Quốc Bảo' },
      dueDate: addDays(today, -5),
      overdue: true,
      createdAt: ago(45),
      examples: [
        {
          text: 'How do I reset the password of the finance shared mailbox?',
          kind: 'CHATBOT_WEB',
          occurredAt: ago(1),
          issueKey: null,
        },
        {
          text: 'Shared mailbox sign-in locked after MFA rollout',
          kind: 'ISSUE',
          occurredAt: ago(3),
          issueKey: 'ITSUP-142',
        },
        {
          text: 'Cannot unlock shared mailbox in Microsoft 365',
          kind: 'CHATBOT_JIRA_APP',
          occurredAt: ago(6),
          issueKey: null,
        },
      ],
      closedAt: null,
      closedBy: null,
      link: null,
      reopenedAt: null,
      previousLink: null,
    },
    {
      id: GAP_IDS.hrReopened,
      title: 'Onboarding checklist',
      department: { ...HR_DEPARTMENT },
      status: 'OPEN',
      reopened: true,
      signalCount: 11,
      signalCountLast30Days: 7,
      lastSignalAt: ago(2),
      assignee: { id: ASSIGNEE_IDS.pm, name: 'Đỗ Minh Quân' },
      dueDate: null,
      overdue: false,
      createdAt: ago(60),
      examples: [
        {
          text: 'Where is the updated onboarding checklist for remote hires?',
          kind: 'CHATBOT_WEB',
          occurredAt: ago(2),
          issueKey: null,
        },
        {
          text: 'New hire onboarding steps missing laptop pickup schedule',
          kind: 'ISSUE',
          occurredAt: ago(4),
          issueKey: 'HRHELP-208',
        },
      ],
      closedAt: null,
      closedBy: null,
      link: null,
      reopenedAt: ago(2),
      previousLink: {
        type: 'WIKI_PAGE',
        id: LINK_IDS.hrHandbookWiki,
        title: 'Employee handbook',
      },
    },
    {
      id: GAP_IDS.noDepartment,
      title: 'Where to request visitor parking badges',
      department: null,
      status: 'OPEN',
      reopened: false,
      signalCount: 6,
      signalCountLast30Days: 6,
      lastSignalAt: ago(3),
      assignee: { id: ASSIGNEE_IDS.km, name: 'Lê Thu Hương' },
      dueDate: addDays(today, 10),
      overdue: false,
      createdAt: ago(20),
      examples: [
        {
          text: 'How do I request a temporary parking badge for a client visit?',
          kind: 'CHATBOT_WEB',
          occurredAt: ago(3),
          issueKey: null,
        },
        {
          text: 'Visitor parking pass registration form',
          kind: 'CHATBOT_JIRA_APP',
          occurredAt: ago(7),
          issueKey: null,
        },
      ],
      closedAt: null,
      closedBy: null,
      link: null,
      reopenedAt: null,
      previousLink: null,
    },
    {
      id: GAP_IDS.itUnassigned,
      title: 'Configure SSO on Linux workstations',
      department: { ...IT_DEPARTMENT },
      status: 'OPEN',
      reopened: false,
      signalCount: 8,
      signalCountLast30Days: 5,
      lastSignalAt: ago(4),
      assignee: null,
      dueDate: null,
      overdue: false,
      createdAt: ago(30),
      examples: [
        {
          text: 'How do I configure company SSO on Ubuntu 24.04?',
          kind: 'CHATBOT_WEB',
          occurredAt: ago(4),
          issueKey: null,
        },
        {
          text: 'Linux SSO browser login loop on internal apps',
          kind: 'ISSUE',
          occurredAt: ago(8),
          issueKey: 'ITNET-311',
        },
        {
          text: 'Linux SSO login fails on workstation with custom proxy',
          kind: 'ISSUE',
          occurredAt: ago(12),
          issueKey: 'A/B 1',
        },
      ],
      closedAt: null,
      closedBy: null,
      link: null,
      reopenedAt: null,
      previousLink: null,
    },
    {
      id: GAP_IDS.itClosed,
      title: 'VPN drops every hour on home network',
      department: { ...IT_DEPARTMENT },
      status: 'CLOSED',
      reopened: false,
      signalCount: 12,
      signalCountLast30Days: 4,
      lastSignalAt: ago(11),
      assignee: { id: ASSIGNEE_IDS.tr, name: 'Phạm Quốc Bảo' },
      dueDate: addDays(today, -12),
      overdue: false,
      createdAt: ago(50),
      examples: [
        {
          text: 'VPN disconnects every hour when working from home',
          kind: 'CHATBOT_WEB',
          occurredAt: ago(11),
          issueKey: null,
        },
        {
          text: 'VPN session drops repeatedly on home Wi-Fi',
          kind: 'ISSUE',
          occurredAt: ago(14),
          issueKey: 'ITSUP-118',
        },
      ],
      closedAt: ago(10),
      closedBy: 'Phạm Quốc Bảo',
      link: {
        type: 'SOLUTION',
        id: LINK_IDS.companySolution,
        title: 'VPN disconnects every 10 minutes on home Wi-Fi',
      },
      reopenedAt: null,
      previousLink: null,
    },
    {
      id: GAP_IDS.hrUnassigned,
      title: 'Submit international travel expense receipts',
      department: { ...HR_DEPARTMENT },
      status: 'OPEN',
      reopened: false,
      signalCount: 5,
      signalCountLast30Days: 3,
      lastSignalAt: ago(5),
      assignee: null,
      dueDate: null,
      overdue: false,
      createdAt: ago(18),
      examples: [
        {
          text: 'Which currency rate should I use for overseas travel receipts?',
          kind: 'CHATBOT_WEB',
          occurredAt: ago(5),
          issueKey: null,
        },
      ],
      closedAt: null,
      closedBy: null,
      link: null,
      reopenedAt: null,
      previousLink: null,
    },
  ];
}

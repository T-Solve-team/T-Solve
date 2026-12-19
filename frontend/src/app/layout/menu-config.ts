import {
  ApiOutlined,
  BranchesOutlined,
  CheckSquareOutlined,
  DashboardOutlined,
  FileSearchOutlined,
  HistoryOutlined,
  ImportOutlined,
  MessageOutlined,
  QuestionCircleOutlined,
  ReadOutlined,
  SearchOutlined,
  SettingOutlined,
  TeamOutlined,
} from '@ant-design/icons';
import type { ComponentType } from 'react';
import { TRIAGE_HISTORY_ENABLED } from '@/features/triage';
import type { Role } from '@/shared/auth';
import { paths } from '@/shared/routing';

export type MenuEntry = { label: string; path: string; icon: ComponentType };

const REVIEW = { label: 'Review', path: paths.review, icon: CheckSquareOutlined };
const SOLUTIONS = { label: 'Solutions', path: paths.solutions, icon: SearchOutlined };
const KNOWLEDGE_GAPS = {
  label: 'Knowledge gaps',
  path: paths.knowledgeGaps,
  icon: QuestionCircleOutlined,
};
const IMPORT_TICKETS = { label: 'Import Tickets', path: paths.importTickets, icon: ImportOutlined };
const IMPORT_HISTORY = {
  label: 'Import History',
  path: paths.importHistory,
  icon: HistoryOutlined,
};
const DASHBOARD = {
  label: 'Knowledge Dashboard',
  path: paths.knowledgeDashboard,
  icon: DashboardOutlined,
};
const JIRA_INTEGRATION = {
  label: 'Jira Integration',
  path: paths.jiraIntegration,
  icon: ApiOutlined,
};
const USER_LIST = { label: 'User List', path: paths.userList, icon: TeamOutlined };
const WORKSPACE_SETTINGS = {
  label: 'Workspace Settings',
  path: paths.workspaceSettings,
  icon: SettingOutlined,
};
const AUDIT_LOG = { label: 'Audit Log', path: paths.auditLog, icon: FileSearchOutlined };
const TRIAGE_HISTORY = {
  label: 'Triage History',
  path: paths.triageHistory,
  icon: BranchesOutlined,
};
const ISSUE_ASSIST = { label: 'Issue Assist', path: paths.issueAssist, icon: BranchesOutlined };
const WIKI = { label: 'Wiki', path: paths.wikiHome, icon: ReadOutlined };
const KNOWLEDGE_CHATBOT = {
  label: 'Knowledge Chatbot',
  path: paths.chatbot,
  icon: MessageOutlined,
};

/**
 * Menus per role — UI design v3 decisions (brief §3, Figma "Web/App Shell" kit v4), landing page first.
 * Pre-filled; changes need a UI-decision change first (guideline 07 §5).
 */
export const MENUS: Record<Role, readonly MenuEntry[]> = {
  EMPLOYEE: [KNOWLEDGE_CHATBOT, WIKI, ISSUE_ASSIST],
  TICKET_RESOLVER: [SOLUTIONS, KNOWLEDGE_GAPS, ISSUE_ASSIST],
  PROJECT_MANAGER: [
    REVIEW,
    SOLUTIONS,
    KNOWLEDGE_GAPS,
    IMPORT_TICKETS,
    IMPORT_HISTORY,
    ISSUE_ASSIST,
    // AC-004.5: no Triage History item while it is hidden (KAN-491)
    ...(TRIAGE_HISTORY_ENABLED ? [TRIAGE_HISTORY] : []),
    DASHBOARD,
    JIRA_INTEGRATION,
  ],
  KNOWLEDGE_MANAGER: [WIKI, KNOWLEDGE_GAPS, KNOWLEDGE_CHATBOT],
  ADMIN: [USER_LIST, WORKSPACE_SETTINGS, JIRA_INTEGRATION, DASHBOARD, AUDIT_LOG],
};

/** The order in which a user's role menus are joined (D4): the landing role first, Employee items last. */
const MENU_ORDER: readonly Role[] = [
  'ADMIN',
  'PROJECT_MANAGER',
  'KNOWLEDGE_MANAGER',
  'TICKET_RESOLVER',
  'EMPLOYEE',
];

/** One menu for all of a user's roles: their role menus in MENU_ORDER, each item once (AC-004.2). */
export function menuFor(roles: readonly Role[]): readonly MenuEntry[] {
  const entries = MENU_ORDER.filter((role) => roles.includes(role)).flatMap((role) => MENUS[role]);
  return entries.filter(
    (entry, index) => entries.findIndex((e) => e.path === entry.path) === index,
  );
}

const REVIEW_LEGACY_PATHS: readonly string[] = [
  paths.reviewQueue,
  paths.expiredTickets,
  paths.reviewHistory,
];

/**
 * The menu item to highlight: the longest menu path the current path starts with, so detail screens
 * highlight their list (Ticket Detail → Ticket List). Legacy review paths highlight Review (AC-019.2).
 * Null when none matches (My Profile).
 */
export function selectedMenuPath(entries: readonly MenuEntry[], pathname: string): string | null {
  const resolved = REVIEW_LEGACY_PATHS.includes(pathname) ? paths.review : pathname;
  const matches = entries
    .map((entry) => entry.path)
    .filter((path) => resolved === path || resolved.startsWith(`${path}/`));
  return matches.sort((a, b) => b.length - a.length)[0] ?? null;
}

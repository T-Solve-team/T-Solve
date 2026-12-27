/**
 * Every web screen path (guideline 08 §1): all 25 routed screens of the 34 — features never add paths elsewhere.
 * Detail builders return the route pattern when called without an id, e.g. `paths.ticketDetail()` →
 * '/tickets/:ticketId', and a real link with one: `paths.ticketDetail(42)` → '/tickets/42'.
 * Popups (1.3.3, 2.3, 2.4, 5.3, 7.2, 7.3, 8.1, 10.2, 11.5) have no path; 2.3 is kept as `?department=` on 2.2.
 */
type Id = string | number;

export const paths = {
  home: '/',
  login: '/login', // 1.1.1
  profile: '/profile', // 1.2.1
  userList: '/users', // 1.3.1
  jiraMapping: '/users/jira-mapping', // User List tab
  userNew: '/users/new', // 1.3.2 (add mode)
  userDetail: (userId: Id = ':userId') => `/users/${userId}`, // 1.3.2
  workspaceSetup: '/workspace-setup', // 2.1
  workspaceSettings: '/workspace-settings', // 2.2
  departmentDetail: (departmentId: Id) => `/workspace-settings?department=${departmentId}`, // 2.3 popup on 2.2
  jiraIntegration: '/jira-integration', // 3.1
  projectDetail: (projectId: Id = ':projectId') => `/jira-integration/projects/${projectId}`, // 3.2
  importTickets: '/import', // 5.1 (?tab=jira|csv|manual)
  importPreview: '/import/preview', // 5.2
  importHistory: '/import/history', // 5.4
  ticketDetail: (ticketId: Id = ':ticketId') => `/tickets/${ticketId}`, // 5.5
  solutions: '/solutions', // 6.1 + 6.2 merged (KAN-503)
  myTickets: '/my-tickets', // My Tickets (tracker STORY-024)
  search: '/search', // redirects to /solutions (AC-001.18)
  ticketList: '/tickets', // redirects to /solutions (AC-001.18)
  review: '/review', // Review screen with tabs (STORY-019)
  reviewTab: (tab: 'queue' | 'expired' | 'needs-update' | 'history') => `/review?tab=${tab}`, // canonical tab link
  reviewQueue: '/review-queue', // 7.1 (legacy path, redirects to /review?tab=queue)
  reviewHistory: '/review-history', // 7.4
  expiredTickets: '/expired-tickets', // 7.5
  knowledgeDashboard: '/dashboard', // 9.1
  auditLog: '/audit-log', // 9.2
  triageHistory: '/triage-history', // 10.1
  issueAssist: '/issue-assist',
  wikiHome: '/wiki', // 11.1 (?space=&folder=)
  wikiDocument: (documentId: Id = ':documentId') => `/wiki/documents/${documentId}`, // 11.2
  wikiUpload: '/wiki/upload', // 11.4
  spaceSettings: (spaceId: Id = ':spaceId') => `/wiki/spaces/${spaceId}/settings`, // 11.7
  chatbot: '/chatbot', // 12.1
  helpHome: '/help', // the guide of the user's strongest role
  help: (guide: Id = ':guide?') => `/help/${guide}`, // the user guides, opened from the user menu
  notifications: '/notifications', // Notifications list, opened from the header bell (notification STORY-003)
  knowledgeGaps: '/knowledge-gaps', // Knowledge gaps list (knowledge-gap STORY-010)
  knowledgeGapDetail: (gapId: Id = ':gapId') => `/knowledge-gaps/${gapId}`, // Knowledge gap detail
  // The Reporter's answer page for the Solved / Not solved links (tracker STORY-017), public (AC-002.6)
  issueAnswer: (token: Id = ':token') => `/answer/${token}`,
  // Issue Assist detail (triage AC-012.3)
  issueAssistDetail: (issueKey?: string) =>
    `/issue-assist/${issueKey === undefined ? ':issueKey' : encodeURIComponent(issueKey)}`,
} as const;

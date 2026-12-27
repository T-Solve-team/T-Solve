import { auditLogRoutes } from '@/features/audit-log';
import { authRoutes } from '@/features/auth';
import { chatbotRoutes } from '@/features/chatbot';
import { feedbackRoutes } from '@/features/feedback';
import { helpRoutes } from '@/features/help';
import { issueAnswerRoutes } from '@/features/issue-answer';
import { jiraIntegrationRoutes } from '@/features/jira-integration';
import { knowledgeDashboardRoutes } from '@/features/knowledge-dashboard';
import { knowledgeGapRoutes } from '@/features/knowledge-gap';
import { myProfileRoutes } from '@/features/my-profile';
import { myTicketsRoutes } from '@/features/my-tickets';
import { notificationsRoutes } from '@/features/notifications';
import { reviewRoutes } from '@/features/review';
import { searchRoutes } from '@/features/search';
import { ticketImportRoutes } from '@/features/ticket-import';
import { ticketsRoutes } from '@/features/tickets';
import { triageRoutes } from '@/features/triage';
import { usersRoutes } from '@/features/users';
import { wikiRoutes } from '@/features/wiki';
import { workspaceRoutes } from '@/features/workspace';
import type { FeatureRoute } from '@/shared/routing';

/**
 * Every feature's screens. PRE-FILLED for all 15 features — features add screens in their own
 * routes.ts, never here (guideline 02 §2). Workspace routes only: the Platform Console's routes
 * (`platformConsoleRoutes`) are not listed here; `buildRoutes` picks them by host.
 */
export const featureRoutes: readonly FeatureRoute[] = [
  ...authRoutes,
  ...myProfileRoutes,
  ...myTicketsRoutes,
  ...usersRoutes,
  ...workspaceRoutes,
  ...jiraIntegrationRoutes,
  ...ticketImportRoutes,
  ...ticketsRoutes,
  ...searchRoutes,
  ...reviewRoutes,
  ...feedbackRoutes,
  ...knowledgeDashboardRoutes,
  ...knowledgeGapRoutes,
  ...auditLogRoutes,
  ...triageRoutes,
  ...wikiRoutes,
  ...chatbotRoutes,
  ...notificationsRoutes,
  ...helpRoutes,
  ...issueAnswerRoutes,
];

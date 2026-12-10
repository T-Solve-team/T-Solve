import { paths, type FeatureRoute } from '@/shared/routing';
import { TRIAGE_HISTORY_ENABLED } from './lib/triageHistoryEnabled';

// Popups of this feature (no route): 10.2 Triage Result Detail (popup).

const issueAssist: Omit<FeatureRoute, 'path'> = {
  title: 'Issue Assist',
  roles: ['EMPLOYEE', 'TICKET_RESOLVER', 'PROJECT_MANAGER'],
  lazy: () => import('./pages/IssueAssistPage'),
};

export const triageRoutes: FeatureRoute[] = [
  { path: paths.issueAssist, ...issueAssist },
  { path: paths.issueAssistDetail(), ...issueAssist },
];

if (TRIAGE_HISTORY_ENABLED) {
  triageRoutes.push({
    path: paths.triageHistory,
    title: 'Triage History', // 10.1
    roles: ['PROJECT_MANAGER'],
    lazy: () => import('./pages/TriageHistoryPage'),
  });
}

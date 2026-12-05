import { paths, type FeatureRoute } from '@/shared/routing';
import { TRIAGE_HISTORY_ENABLED } from './lib/triageHistoryEnabled';

// Popups of this feature (no route): 10.2 Triage Result Detail (popup).

/** Screens of the "triage" feature (guideline 08 §2); none while Triage History is hidden (AC-004.5). */
export const triageRoutes: FeatureRoute[] = TRIAGE_HISTORY_ENABLED
  ? [
      {
        path: paths.triageHistory,
        title: 'Triage History', // 10.1
        roles: ['PROJECT_MANAGER'],
        lazy: () => import('./pages/TriageHistoryPage'),
      },
    ]
  : [];

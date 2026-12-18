import { paths, type FeatureRoute } from '@/shared/routing';

// Popups of this feature (no route): 7.2 Request Changes (popup), 7.3 Reject Ticket (popup).

/** Screens of the "review" feature (guideline 08 §2, STORY-019). */
export const reviewRoutes: FeatureRoute[] = [
  {
    path: paths.review,
    title: 'Review', // STORY-019
    roles: ['PROJECT_MANAGER'],
    lazy: () => import('./pages/ReviewPage'),
  },
  {
    path: paths.reviewQueue,
    title: 'Review Queue', // 7.1 — redirects to /review?tab=queue (AC-019.2)
    roles: ['PROJECT_MANAGER'],
    lazy: () => import('./pages/ReviewPage').then((m) => ({ default: m.ReviewQueueRedirect })),
  },
  {
    path: paths.reviewHistory,
    title: 'Review History', // 7.4 — redirects to /review?tab=history (AC-019.2)
    roles: ['PROJECT_MANAGER'],
    lazy: () => import('./pages/ReviewPage').then((m) => ({ default: m.ReviewHistoryRedirect })),
  },
  {
    path: paths.expiredTickets,
    title: 'Expired Tickets', // 7.5 — redirects to /review?tab=expired (AC-019.2)
    roles: ['PROJECT_MANAGER'],
    lazy: () => import('./pages/ReviewPage').then((m) => ({ default: m.ExpiredTicketsRedirect })),
  },
];

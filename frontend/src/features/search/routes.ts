import { paths, type FeatureRoute } from '@/shared/routing';

/** Screens of the "search" feature (guideline 08 §2). */
export const searchRoutes: FeatureRoute[] = [
  {
    path: paths.solutions,
    title: 'Solutions', // 6.1 + 6.2 merged (KAN-503)
    roles: ['TICKET_RESOLVER', 'PROJECT_MANAGER'],
    lazy: () => import('./pages/SolutionsPage'),
  },
  {
    path: paths.search,
    title: 'Solutions', // legacy bookmark redirect (AC-001.18)
    roles: ['TICKET_RESOLVER', 'PROJECT_MANAGER'],
    lazy: () => import('./components/RedirectToSolutions'),
  },
  {
    path: paths.ticketList,
    title: 'Solutions', // legacy bookmark redirect (AC-001.18)
    roles: ['TICKET_RESOLVER', 'PROJECT_MANAGER'],
    lazy: () => import('./components/RedirectToSolutions'),
  },
];

import { paths, type FeatureRoute } from '@/shared/routing';

/** tracker STORY-024. */
export const myTicketsRoutes: FeatureRoute[] = [
  {
    path: paths.myTickets,
    title: 'My Tickets',
    roles: ['TICKET_RESOLVER', 'PROJECT_MANAGER'],
    lazy: () => import('./pages/MyTicketsPage'),
  },
];

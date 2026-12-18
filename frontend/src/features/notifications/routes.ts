import { paths, type FeatureRoute } from '@/shared/routing';

/** Screens of the "notifications" feature (guideline 08 §2). */
export const notificationsRoutes: FeatureRoute[] = [
  {
    path: paths.notifications,
    title: 'Notifications',
    roles: ['EMPLOYEE'], // every signed-in user
    lazy: () => import('./pages/NotificationsPage'),
  },
];

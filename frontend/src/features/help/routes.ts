import { paths, type FeatureRoute } from '@/shared/routing';

/** The user guides inside the app (fe-foundation STORY-014). */
export const helpRoutes: FeatureRoute[] = [
  {
    path: paths.help(),
    title: 'Help',
    roles: ['EMPLOYEE'],
    lazy: () => import('./pages/HelpPage'),
  },
];

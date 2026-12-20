import { paths, type FeatureRoute } from '@/shared/routing';

/** Screens of the "issue-answer" feature (tracker STORY-017): the Reporter's answer page. */
export const issueAnswerRoutes: FeatureRoute[] = [
  {
    path: paths.issueAnswer(),
    title: 'Answer',
    roles: 'PUBLIC', // the Reporter opens it from Jira, signed in to T-Solve or not (AC-002.6)
    lazy: () => import('./pages/AnswerPage'),
  },
];

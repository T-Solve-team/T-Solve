import { paths, type FeatureRoute } from '@/shared/routing';

const ROLES = ['PROJECT_MANAGER', 'TICKET_RESOLVER', 'KNOWLEDGE_MANAGER'] as const;

/** Screens of the "knowledge-gap" feature (guideline 08 §2, knowledge-gap STORY-010). */
export const knowledgeGapRoutes: FeatureRoute[] = [
  {
    path: paths.knowledgeGaps,
    title: 'Knowledge gaps',
    roles: ROLES,
    lazy: () => import('./pages/KnowledgeGapsPage'),
  },
  {
    path: paths.knowledgeGapDetail(),
    title: 'Knowledge gaps',
    roles: ROLES,
    lazy: () => import('./pages/KnowledgeGapDetailPage'),
  },
];

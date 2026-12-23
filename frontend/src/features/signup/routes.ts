import type { RouteObject } from 'react-router';

/** `/` of the bare base domain: the landing page (platform-console AC-011.3, STORY-012). */
export const landingRoutes: RouteObject[] = [
  {
    index: true,
    handle: { title: 'T-Solve' },
    lazy: async () => ({ Component: (await import('./pages/LandingPage')).LandingPage }),
  },
];

/**
 * Routes of the bare base domain, owned by the "signup" feature (platform-console STORY-001, STORY-002):
 * `/signup` (email) → `code` → `company` → `done`, and `link` for a Verify link that cannot be used.
 */
export const signupRoutes: RouteObject[] = [
  {
    path: 'signup',
    lazy: async () => {
      const { SignupLayout } = await import('./components/SignupLayout');
      return { Component: SignupLayout };
    },
    children: [
      {
        index: true,
        handle: { title: 'Sign up' },
        lazy: async () => ({ Component: (await import('./pages/EmailPage')).EmailPage }),
      },
      {
        path: 'code',
        handle: { title: 'Sign up' },
        lazy: async () => ({ Component: (await import('./pages/CodePage')).CodePage }),
      },
      {
        path: 'company',
        handle: { title: 'Sign up' },
        lazy: async () => ({ Component: (await import('./pages/CompanyPage')).CompanyPage }),
      },
      {
        path: 'done',
        handle: { title: 'Sign up' },
        lazy: async () => ({ Component: (await import('./pages/DonePage')).DonePage }),
      },
      {
        path: 'link',
        handle: { title: 'Sign up' },
        lazy: async () => ({ Component: (await import('./pages/LinkPage')).LinkPage }),
      },
    ],
  },
];

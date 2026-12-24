import type { RouteObject } from 'react-router';

/**
 * Routes of the Platform Console host (`admin.<domain>`), owned by the "platform-console" feature. A plain
 * react-router tree inside the Console layout: Overview, Workspaces, Sign-ups and Operator Audit.
 */
export const platformConsoleRoutes: RouteObject[] = [
  {
    path: '/login',
    handle: { title: 'Sign in' },
    lazy: async () => {
      const { ConsoleLoginPage } = await import('./pages/ConsoleLoginPage');
      return { Component: ConsoleLoginPage };
    },
  },
  {
    lazy: async () => {
      const { ConsoleLayout } = await import('./components/ConsoleLayout');
      return { Component: ConsoleLayout };
    },
    children: [
      {
        index: true,
        handle: { title: 'Overview' },
        lazy: async () => {
          const { OverviewPage } = await import('./pages/OverviewPage');
          return { Component: OverviewPage };
        },
      },
      {
        path: 'workspaces',
        handle: { title: 'Workspaces' },
        lazy: async () => {
          const { WorkspacesPage } = await import('./pages/WorkspacesPage');
          return { Component: WorkspacesPage };
        },
      },
      {
        path: 'signups',
        handle: { title: 'Sign-ups' },
        lazy: async () => {
          const { SignupsPage } = await import('./pages/SignupsPage');
          return { Component: SignupsPage };
        },
      },
      {
        path: 'audit',
        handle: { title: 'Operator Audit' },
        lazy: async () => {
          const { AuditPage } = await import('./pages/AuditPage');
          return { Component: AuditPage };
        },
      },
    ],
  },
];

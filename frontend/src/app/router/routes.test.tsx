import { act, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { createMemoryRouter, type RouteObject } from 'react-router';
import { RouterProvider } from 'react-router/dom';
import { AppProviders } from '@/app/providers/AppProviders';
import { DEV_USER_FOR_ROLE, resetSession, setDevUser } from '@/shared/auth';
import { env } from '@/shared/config/env';
import { msg } from '@/shared/messages';
import { createTestQueryClient, renderApp } from '@/test/render';
import { AppShell } from '../layout/AppShell';
import { MENUS } from '../layout/menu-config';
import { buildRoutes } from './routes';

function routeTitles(routes: RouteObject[]): string[] {
  return routes.flatMap((route) => {
    const handle = route.handle as { title?: string } | undefined;
    return [...(handle?.title ? [handle.title] : []), ...routeTitles(route.children ?? [])];
  });
}

describe('routing and access', () => {
  it('AC-005.6 uses title case for menu entries and route titles on every host (BUG-824)', () => {
    const labels = Object.values(MENUS)
      .flat()
      .map((entry) => entry.label);
    const titles = ['acme.localhost', 'admin.localhost', env.baseDomain].flatMap((host) =>
      routeTitles(buildRoutes(host)),
    );
    const shortWords = ['a', 'an', 'and', 'as', 'or', 'of', 'to', 'the'];
    for (const title of [...labels, ...titles]) {
      const words = title.replace(/[()]/g, '').split(' ');
      for (const [index, word] of words.entries()) {
        if (index > 0 && shortWords.includes(word.toLowerCase())) {
          expect(word, title).toBe(word.toLowerCase());
        } else {
          expect(word, title).toMatch(/^[A-Z]/);
        }
      }
    }
  });

  it('AC-003.1 sends ADMIN, PROJECT_MANAGER and TICKET_RESOLVER from "/" to their landing page (BUG-002)', async () => {
    const cases = [
      ['ADMIN', '/users', 'User List'],
      ['PROJECT_MANAGER', '/review', 'Review'],
      ['TICKET_RESOLVER', '/solutions', 'Solutions'],
    ] as const;

    const { router, queryClient } = renderApp('/', { role: cases[0][0] });
    for (const [index, [role, path, title]] of cases.entries()) {
      if (index > 0) {
        await act(async () => {
          setDevUser(DEV_USER_FOR_ROLE[role]);
          await resetSession(queryClient);
          await router.navigate('/');
        });
      }
      // The first findBy also loads the lazy page module: give it more time (guideline 10 §6).
      expect(
        await screen.findByRole('heading', { level: 1, name: title }, { timeout: 5000 }),
      ).toBeInTheDocument();
      expect(router.state.location.pathname).toBe(path);
    }
  });

  it("AC-002.2 AC-002.4 AC-002.6 AC-004.3 AC-005.5 enforces role guards, redirects signed-in users from Login, opens public screens outside AppShell, shows 404 and highlights the user's menu", async () => {
    const { router } = renderApp('/review-queue', { role: 'TICKET_RESOLVER' });
    expect(await screen.findByText(msg('MSG08'))).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/review-queue');

    await act(async () => {
      await router.navigate('/login');
    });
    await waitFor(() => expect(router.state.location.pathname).toBe('/solutions'));

    await act(async () => {
      await router.navigate('/answer/mock-solved-token');
    });
    expect(await screen.findByRole('heading', { level: 1 }, { timeout: 5000 })).toBeInTheDocument();
    expect(screen.queryByRole('menu', { name: 'Main menu' })).toBeNull();
    expect(router.state.location.pathname).toBe('/answer/mock-solved-token');

    await act(async () => {
      await router.navigate('/no-such-screen');
    });
    expect(await screen.findByText('This page does not exist.')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Go to the start page' })).toHaveAttribute('href', '/');

    await act(async () => {
      await router.navigate('/wiki/documents/42');
    });
    const menu = await screen.findByRole('menu', { name: 'Main menu' });
    const items = await waitFor(() => {
      const found = menu.querySelectorAll('[role="menuitem"]');
      expect(found).toHaveLength(6);
      return found;
    });
    expect([...items].map((item) => item.textContent)).toEqual([
      'Solutions',
      'My Tickets',
      'Knowledge Gaps',
      'Issue Assist',
      'Knowledge Chatbot',
      'Wiki',
    ]);
    expect(menu.querySelector('.ant-menu-item-selected')?.textContent).toBe('Wiki');
  });

  it('AC-002.3 AC-002.6 sends a signed-out user to Login with returnTo and opens public screens without redirect', async () => {
    const { router } = renderApp('/tickets/42', { role: null });
    await waitFor(() => expect(router.state.location.pathname).toBe('/login'));
    expect(router.state.location.search).toBe(`?returnTo=${encodeURIComponent('/tickets/42')}`);

    await act(async () => {
      await router.navigate('/answer/mock-solved-token');
    });
    expect(await screen.findByRole('heading', { level: 1 }, { timeout: 5000 })).toBeInTheDocument();
    expect(screen.queryByRole('menu', { name: 'Main menu' })).toBeNull();
    expect(router.state.location.pathname).toBe('/answer/mock-solved-token');
  });

  it('renders nothing for AppShell without a session', async () => {
    setDevUser(null);
    const queryClient = createTestQueryClient();
    const router = createMemoryRouter([{ path: '/', element: <AppShell /> }]);
    const { container } = render(
      <AppProviders queryClient={queryClient}>
        <RouterProvider router={router} />
      </AppProviders>,
    );
    await waitFor(() => expect(queryClient.getQueryCache().getAll()).not.toHaveLength(0));
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
    expect(container).toHaveTextContent(/^$/);
  });

  it('reloads the requested URL only on Try again when a lazy route rejects (BUG-748)', async () => {
    const user = userEvent.setup();
    const reload = vi.fn();
    // jsdom makes location.reload read-only on the real window.
    vi.stubGlobal('location', { ...window.location, reload });
    try {
      const router = createMemoryRouter(
        buildRoutes('localhost', [
          {
            path: '/missing-chunk',
            title: 'Missing chunk',
            roles: 'PUBLIC',
            lazy: () => Promise.reject(new Error('Chunk not found')),
          },
        ]),
        { initialEntries: ['/missing-chunk'] },
      );
      render(
        <AppProviders queryClient={createTestQueryClient()}>
          <RouterProvider router={router} />
        </AppProviders>,
      );
      expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
      expect(router.state.location.pathname).toBe('/missing-chunk');
      expect(reload).not.toHaveBeenCalled();
      await user.click(screen.getByRole('button', { name: 'Try again' }));
      expect(reload).toHaveBeenCalledTimes(1);
    } finally {
      vi.unstubAllGlobals();
    }
  });

  it('shows RouteErrorPage with MSG06 when a route throws', async () => {
    const errorSpy = vi.spyOn(console, 'error').mockImplementation(() => undefined);
    try {
      const router = createMemoryRouter(
        buildRoutes('localhost', [
          {
            path: '/boom',
            title: 'Boom',
            roles: 'PUBLIC',
            lazy: () =>
              Promise.resolve({
                default: () => {
                  throw new Error('boom');
                },
              }),
          },
        ]),
        { initialEntries: ['/boom'] },
      );
      render(
        <AppProviders queryClient={createTestQueryClient()}>
          <RouterProvider router={router} />
        </AppProviders>,
      );
      expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    } finally {
      errorSpy.mockRestore();
    }
  });
});

import { act, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import { getConsoleOverview, listSignups } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';

const { navigateTo } = vi.hoisted(() => ({ navigateTo: vi.fn<(url: string) => void>() }));
vi.mock('@/shared/lib/navigate', () => ({ navigateTo }));

const CONSOLE = { host: 'admin.localhost', role: null } as const;
const slow = { timeout: 5000 };
const title = () => screen.findByRole('heading', { name: 'Sign In to T-Solve Console' }, slow);

function refuse(status: number, code?: 'MSG08' | 'MSG135') {
  server.use(http.all('*/api/v1/console/*', () => problem(status, code)));
}

describe('Console sign-in', () => {
  beforeAll(async () => {
    await Promise.all([import('./ConsoleLoginPage'), import('./WorkspacesPage')]);
  });
  beforeEach(() => navigateTo.mockClear());

  it('AC-011.8 sends an Operator with no session to sign-in and keeps the page (BUG-566)', async () => {
    refuse(401);
    const { router } = renderApp('/workspaces?status=ACTIVE', CONSOLE);
    await title();
    expect(router.state.location.pathname).toBe('/login');
    const params = new URLSearchParams(router.state.location.search);
    expect(params.get('returnTo')).toBe('/workspaces?status=ACTIVE');
    expect(params.get('error')).toBeNull();
    expect(screen.queryByRole('menu', { name: 'Console menu' })).not.toBeInTheDocument();
  });

  it('AC-011.8 tells an Operator who left the allow-list (MSG135)', async () => {
    refuse(401, 'MSG135');
    renderApp('/', CONSOLE);
    await title();
    expect(screen.getByText(msg('MSG135'))).toBeInTheDocument();
  });

  it.each(['first', 'last'])(
    'AC-011.8 keeps MSG135 and returnTo when MSG135 arrives %s (BUG-661)',
    async (order) => {
      const path = '/signups?view=HISTORY&page=2';
      const { router, queryClient } = renderApp(path, CONSOLE);
      await screen.findByRole('table', { name: 'Sign-ups' }, slow);
      await waitFor(() => expect(queryClient.isFetching()).toBe(0));

      server.use(
        http.get('*/api/v1/console/overview', () => problem(401, 'MSG135')),
        http.get('*/api/v1/console/signups', () => problem(401)),
      );
      const overview = () =>
        queryClient.prefetchQuery({ queryKey: ['overview'], queryFn: () => getConsoleOverview() });
      const signups = () =>
        queryClient.prefetchQuery({ queryKey: ['signups'], queryFn: () => listSignups() });

      if (order === 'first') {
        // Both errors reach the guard before Login mounts.
        await act(async () => {
          await overview();
          await signups();
        });
      } else {
        // The plain 401 has already opened Login when MSG135 arrives.
        await act(signups);
        await title();
        expect(screen.queryByText(msg('MSG135'))).not.toBeInTheDocument();
        await act(overview);
      }
      await title();
      expect(await screen.findByText(msg('MSG135'))).toBeInTheDocument();
      const params = new URLSearchParams(router.state.location.search);
      expect(params.get('error')).toBe('MSG135');
      expect(params.get('returnTo')).toBe(path);
    },
  );

  it('shows the logo and the product name on the Console sign-in (BUG-782)', async () => {
    renderApp('/login', CONSOLE);
    await title();
    expect(screen.getByRole('img', { name: 'T-Solve Console' })).toBeInTheDocument();
    expect(screen.getByText('T-Solve Console')).toBeVisible();
  });

  it('AC-011.8 stays on the page for a refusal that is not 401', async () => {
    refuse(403, 'MSG08');
    const { router } = renderApp('/', CONSOLE);
    // One error box for the counts and the table (BUG-803).
    await waitFor(() => expect(screen.getAllByText(msg('MSG08'))).toHaveLength(1), slow);
    expect(router.state.location.pathname).toBe('/workspaces');
  });

  it.each([
    ['MSG135', msg('MSG135')],
    ['MSG06', msg('MSG06')],
  ])('AC-011.7 shows %s of a refused sign-in', async (code, text) => {
    renderApp(`/login?error=${code}`, CONSOLE);
    await title();
    expect(screen.getByText(text)).toBeInTheDocument();
  });

  it('AC-011.7 shows nothing for another code and starts the sign-in with returnTo', async () => {
    renderApp('/login?error=MSG09&returnTo=%2Faudit', CONSOLE);
    await title();
    expect(screen.queryByText(msg('MSG09'))).not.toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Sign in with Google' }));
    expect(navigateTo).toHaveBeenCalledTimes(1);
    expect(navigateTo.mock.calls[0]?.[0]).toMatch(/(returnTo=%2Faudit|^\/audit)$/);
  });

  it('AC-011.9 signs out and loads the logout page', async () => {
    renderApp('/', CONSOLE);
    await userEvent.click(await screen.findByRole('button', { name: 'Sign out' }, slow));
    await waitFor(() =>
      expect(navigateTo).toHaveBeenCalledWith(expect.stringContaining('/logout')),
    );
  });

  it('AC-011.9 shows the sign-in page when the server cannot end the session', async () => {
    server.use(http.post('*/api/v1/auth/logout', () => HttpResponse.error()));
    const { router } = renderApp('/', CONSOLE);
    await userEvent.click(await screen.findByRole('button', { name: 'Sign out' }, slow));
    await title();
    expect(router.state.location.search).toBe('');
  });
});

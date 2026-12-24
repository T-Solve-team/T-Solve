import { act, waitFor } from '@testing-library/react';
import { http as mock } from 'msw';
import { server } from '@/mocks/server';
import { problem } from '@/shared/api/mocks';
import { renderApp } from '@/test/render';

/**
 * AC-012.5: the cookie of another Workspace site (401 MSG123 from /me) sends the user to Login with
 * `error=MSG123` — also when the user opened Login directly, not only through a protected route.
 */
describe('GuestOnly with the cookie of another Workspace site', () => {
  it('AC-012.5 /login and /login?returnTo=... with /me answering 401 MSG123 end on /login?error=MSG123', async () => {
    server.use(mock.get('*/api/v1/me', () => problem(401, 'MSG123')));
    const { router } = renderApp('/login?returnTo=%2Freview-queue', { role: null });

    await waitFor(
      () => expect(new URLSearchParams(router.state.location.search).get('error')).toBe('MSG123'),
      { timeout: 5000 },
    );
    expect(router.state.location.pathname).toBe('/login');
    expect(router.state.location.search).toBe('?error=MSG123');

    await act(async () => {
      await router.navigate('/login');
    });
    await waitFor(() => expect(router.state.location.search).toBe('?error=MSG123'));
    expect(router.state.location.pathname).toBe('/login');
  });

  it('AC-012.5 /login?error=MSG123 stays where it is', async () => {
    let meAnswered = false;
    server.use(
      mock.get('*/api/v1/me', () => {
        meAnswered = true;
        return problem(401, 'MSG123');
      }),
    );
    const { router, queryClient } = renderApp('/login?error=MSG123', { role: null });
    const navigations: string[] = [];
    const unsubscribe = router.subscribe((state) => {
      navigations.push(`${state.location.pathname}${state.location.search}`);
    });

    await waitFor(() => expect(meAnswered).toBe(true), { timeout: 5000 });
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
    unsubscribe();

    expect(router.state.location.pathname).toBe('/login');
    expect(router.state.location.search).toBe('?error=MSG123');
    expect(navigations.every((entry) => entry === '/login?error=MSG123')).toBe(true);
  });
});

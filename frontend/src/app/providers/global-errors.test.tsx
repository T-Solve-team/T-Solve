import type { QueryClient } from '@tanstack/react-query';
import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http as mock, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import { approveTickets, getReviewQueue, resetSiteState } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { resetSession, SESSION_QUERY_KEY, setDevUser } from '@/shared/auth';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';

const SESSION_ENTRY = 'tsolve.session.test-entry';

async function openReviewQueue() {
  const rendered = renderApp('/review-queue');
  // The first findBy also loads the lazy page module: give it more time (guideline 10 §6).
  await screen.findByRole('heading', { level: 1, name: 'Review Queue' }, { timeout: 5000 });
  return rendered;
}

/** Records whether a dialog was ever added to the page from now on (even one closed again at once). */
function watchDialogs() {
  let seen = false;
  const observer = new MutationObserver((records) => {
    for (const record of records) {
      for (const node of record.addedNodes) {
        if (
          node instanceof Element &&
          (node.matches('[role="dialog"]') || node.querySelector('[role="dialog"]'))
        )
          seen = true;
      }
    }
  });
  observer.observe(document.body, { childList: true, subtree: true });
  return {
    seen: () => seen || document.querySelector('[role="dialog"]') !== null,
    stop: () => observer.disconnect(),
  };
}

function request(client: QueryClient, key: string, page?: number) {
  return client
    .fetchQuery({
      queryKey: [key, page],
      queryFn: () => getReviewQueue(page === undefined ? undefined : { page }),
    })
    .catch(() => undefined);
}

/** A mutation that keeps quiet about its own errors, so the mutation cache is not empty. */
function quietMutation(client: QueryClient) {
  return client
    .getMutationCache()
    .build(client, {
      mutationFn: () => approveTickets({ ticketIds: ['20000000-0000-4000-8000-000000000001'] }),
      meta: { handlesOwnErrors: true },
    })
    .execute(undefined)
    .catch(() => undefined);
}

async function expectLoginWithMsg123(router: ReturnType<typeof renderApp>['router']) {
  await waitFor(() => expect(router.state.location.pathname).toBe('/login'));
  expect(new URLSearchParams(router.state.location.search).get('error')).toBe('MSG123');
}

/** As at logout (AC-008.1): session signed out, every other query and mutation and tsolve.session.* gone. */
function expectSignedOutAsAtLogout(client: QueryClient) {
  expect(client.getQueryData(SESSION_QUERY_KEY)).toBeNull();
  const queues = client.getQueriesData({ queryKey: ['/api/v1/review-queue'] });
  expect(queues.every(([, data]) => data === undefined)).toBe(true);
  expect(client.getMutationCache().getAll()).toHaveLength(0);
  expect(window.sessionStorage.getItem(SESSION_ENTRY)).toBeNull();
}

afterEach(() => {
  window.sessionStorage.clear();
});

describe('global error handling', () => {
  it('shows a failed mutation as a toast with its MSG code (BUG-003), stays quiet for handlesOwnErrors, and logs out to Login', async () => {
    const user = userEvent.setup();
    server.use(mock.post('*/api/v1/reviews/approve', () => problem(403)));
    const { queryClient, router } = await openReviewQueue();

    await queryClient
      .getMutationCache()
      .build(queryClient, {
        mutationFn: () => approveTickets({ ticketIds: ['20000000-0000-4000-8000-000000000001'] }),
      })
      .execute(undefined)
      .catch(() => undefined);
    expect(await screen.findByText(msg('MSG08'))).toBeInTheDocument();

    server.use(mock.post('*/api/v1/reviews/approve', () => problem(409, 'MSG49')));
    await quietMutation(queryClient);
    expect(screen.queryByText(msg('MSG49'))).not.toBeInTheDocument();

    // The old answer (204, no logoutUrl): the app goes to Login itself. With a logoutUrl the page is left instead.
    server.use(mock.post('*/api/v1/auth/logout', () => new HttpResponse(null, { status: 204 })));
    await user.click(await screen.findByRole('button', { name: /Đỗ Minh Quân/ }));
    await user.click(await screen.findByText('Log out'));
    await waitFor(() => expect(router.state.location.pathname).toBe('/login'));
  });

  it.each(['MSG07', 'MSG10'] as const)(
    'AC-008.4 closes %s on logout and clears the session once (BUG-650, BUG-787)',
    async (code) => {
      const user = userEvent.setup();
      const { queryClient, router } = await openReviewQueue();
      const clear = vi.spyOn(queryClient.getMutationCache(), 'clear');
      let finishLogout: () => void = () => undefined;
      const pending = new Promise<void>((resolve) => {
        finishLogout = resolve;
      });
      server.use(
        mock.post('*/api/v1/auth/logout', async () => {
          await pending;
          return new HttpResponse(null, { status: 204 });
        }),
      );

      await user.click(await screen.findByRole('button', { name: /Đỗ Minh Quân/ }));
      await user.click(await screen.findByText('Log out'));
      server.use(mock.get('*/api/v1/review-queue', () => problem(401, code)));
      await request(queryClient, 'during-logout');
      expect(await screen.findByRole('dialog')).toHaveTextContent(msg(code));
      finishLogout();

      await waitFor(() => expect(router.state.location.pathname).toBe('/login'));
      await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
      expect(queryClient.getQueryData(SESSION_QUERY_KEY)).toBeNull();
      expect(clear).toHaveBeenCalledTimes(1);
    },
  );

  it('on 401 shows MSG07 once even when another 401 arrives, then sends the user to Login with returnTo', async () => {
    const user = userEvent.setup();
    const { queryClient, router } = await openReviewQueue();

    // The session expires on the server: every request now answers 401.
    setDevUser(null);
    server.use(mock.get('*/api/v1/review-queue', () => problem(401)));
    await Promise.all([request(queryClient, 'expired-1'), request(queryClient, 'expired-2', 1)]);

    const dialog = await screen.findByRole('dialog');
    expect(screen.getAllByRole('dialog')).toHaveLength(1);
    expect(dialog).toHaveTextContent(msg('MSG07'));
    await user.click(within(dialog).getByRole('button', { name: 'OK' }));

    await waitFor(() => expect(router.state.location.pathname).toBe('/login'));
    expect(router.state.location.search).toBe(
      `?returnTo=${encodeURIComponent('/review?tab=queue')}`,
    );
  });

  it.each([
    { codes: ['MSG10'] },
    { codes: ['MSG07', 'MSG10'] },
    { codes: ['MSG10', 'MSG07'] },
  ] as const)(
    'AC-001.27 keeps only MSG10 until OK and resets once for 401 responses $codes (BUG-787)',
    async ({ codes }) => {
      const user = userEvent.setup();
      const { queryClient, router } = await openReviewQueue();
      const clear = vi.spyOn(queryClient.getMutationCache(), 'clear');
      for (const code of codes) {
        server.use(mock.get('*/api/v1/review-queue', () => problem(401, code)));
        await act(async () => {
          await request(queryClient, code);
        });
        if (code === codes[0])
          expect(await screen.findByRole('dialog')).toHaveTextContent(msg(code));
      }

      await waitFor(() => expect(screen.getByRole('dialog')).toHaveTextContent(msg('MSG10')));
      expect(screen.queryByText(msg('MSG07'))).not.toBeInTheDocument();
      expect(queryClient.getQueryData(SESSION_QUERY_KEY)).toBeTruthy();
      expect(clear).not.toHaveBeenCalled();
      await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'OK' }));

      await waitFor(() => expect(router.state.location.pathname).toBe('/login'));
      await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
      expect(queryClient.getQueryData(SESSION_QUERY_KEY)).toBeNull();
      expect(clear).toHaveBeenCalledTimes(1);
    },
  );

  it.each(['first', 'second'])(
    'shows MSG07 for a 401 while signed in during the %s test (BUG-009)',
    async (key) => {
      const { queryClient } = await openReviewQueue();
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument();

      server.use(mock.get('*/api/v1/review-queue', () => problem(401)));
      await request(queryClient, key);

      // Leave MSG07 open so the next test depends on teardown releasing the dialog guard.
      expect(await screen.findByRole('dialog')).toHaveTextContent(msg('MSG07'));
    },
  );

  it('shows MSG06 when the session cannot be loaded at all and retries on Try again', async () => {
    const user = userEvent.setup();
    server.use(mock.get('*/api/v1/me', () => problem(500)));
    renderApp('/review-queue');
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    const retryButton = screen.getByRole('button', { name: 'Try again' });
    expect(retryButton).toBeInTheDocument();

    server.resetHandlers();
    await user.click(retryButton);
    expect(await screen.findByRole('heading', { level: 1, name: /^Review/ })).toBeInTheDocument();
  });
});

describe('401 with MSG123 (a session of another Workspace site)', () => {
  it.each(['MSG07', 'MSG10'] as const)(
    'edge 25 MSG123 closes the %s dialog and takes the MSG123 path (BUG-787)',
    async (code) => {
      const { queryClient, router } = await openReviewQueue();

      server.use(mock.get('*/api/v1/review-queue', () => problem(401, code)));
      await request(queryClient, 'expired');
      const dialog = await screen.findByRole('dialog');
      expect(dialog).toHaveTextContent(msg(code));

      server.use(mock.get('*/api/v1/review-queue', () => problem(401, 'MSG123')));
      await request(queryClient, 'other-site');

      await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
      await expectLoginWithMsg123(router);
    },
  );

  it('AC-012.5 on a 401 MSG123 from a query or mutation drops the session, cache and tsolve.session. entries and goes to Login with error=MSG123 without MSG07', async () => {
    const { queryClient, router } = await openReviewQueue();
    await quietMutation(queryClient);
    window.sessionStorage.setItem(SESSION_ENTRY, 'chat history');
    const dialogs = watchDialogs();

    server.use(mock.all('*/api/v1/*', () => problem(401, 'MSG123')));
    await request(queryClient, 'other-site');

    await expectLoginWithMsg123(router);
    expectSignedOutAsAtLogout(queryClient);
    expect(dialogs.seen()).toBe(false);

    // Reuse the mounted app for the mutation case.
    server.resetHandlers();
    resetSiteState();
    await act(async () => {
      await resetSession(queryClient);
      await router.navigate('/review-queue');
    });
    await screen.findByRole('heading', { level: 1, name: /^Review/ });
    window.sessionStorage.setItem(SESSION_ENTRY, 'chat history');

    server.use(mock.post('*/api/v1/reviews/approve', () => problem(401, 'MSG123')));
    await queryClient
      .getMutationCache()
      .build(queryClient, {
        mutationFn: () => approveTickets({ ticketIds: ['20000000-0000-4000-8000-000000000001'] }),
      })
      .execute(undefined)
      .catch(() => undefined);

    await expectLoginWithMsg123(router);
    expectSignedOutAsAtLogout(queryClient);
    expect(dialogs.seen()).toBe(false);
    dialogs.stop();
  });

  it('AC-012.5 /me answering 401 MSG123 on the first load goes to Login with error=MSG123', async () => {
    const dialogs = watchDialogs();
    server.use(mock.get('*/api/v1/me', () => problem(401, 'MSG123')));
    const { router } = renderApp('/review-queue');

    await waitFor(
      () => expect(new URLSearchParams(router.state.location.search).get('error')).toBe('MSG123'),
      { timeout: 5000 },
    );
    expect(router.state.location.pathname).toBe('/login');
    expect(dialogs.seen()).toBe(false);
    dialogs.stop();
  });

  it('edge 25 a 401 MSG123 with other 401s at once takes the MSG123 path with no MSG07 dialog', async () => {
    const { queryClient, router } = await openReviewQueue();
    const dialogs = watchDialogs();
    let releasePlain401: () => void = () => undefined;
    const plain401Gate = new Promise<void>((resolve) => {
      releasePlain401 = resolve;
    });

    // page=1 is a plain 401 that finishes strictly after the MSG123.
    server.use(
      mock.get('*/api/v1/review-queue', async ({ request: sent }) => {
        if (new URL(sent.url).searchParams.get('page') === '1') {
          await plain401Gate;
          return problem(401);
        }
        return problem(401, 'MSG123');
      }),
    );
    const plain401 = request(queryClient, 'second', 1);
    await request(queryClient, 'first');
    releasePlain401();
    await plain401;

    await expectLoginWithMsg123(router);
    expect(dialogs.seen()).toBe(false);
    dialogs.stop();
  });
});

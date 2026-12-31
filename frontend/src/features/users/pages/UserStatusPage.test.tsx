import { act, cleanup, fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';
import {
  getGetUserDetailQueryKey,
  getGetUsersQueryKey,
  getUserHandoverOptions,
  getUserDetail,
  type UserDetail,
} from '@/shared/api';
import { setDevUser } from '@/shared/auth';
import { store } from '../mocks/state';
import { HANDBOOK_SPACE_ID, IT_SPACE_ID } from '../mocks/data';
import styles from '../components/UserScreens.module.css';

const account = (n: number) => `10000000-0000-4000-8000-${String(n).padStart(12, '0')}`;

const clients = new Set<ReturnType<typeof renderApp>['queryClient']>();

function renderUser(n: number) {
  const rendered = renderApp(`/users/${account(n)}`, { role: 'ADMIN' });
  clients.add(rendered.queryClient);
  return rendered;
}

/** Account status onSuccess awaits real detail/session invalidations before closing its dialog. */
async function settleStatusMutation(client: ReturnType<typeof renderApp>['queryClient']) {
  const cache = client.getMutationCache();
  const mutations = cache.getAll();
  if (!mutations.length) throw new Error('Expected an account-status mutation to have started');
  await act(async () => {
    await Promise.all(
      mutations.map(
        (mutation) =>
          new Promise<void>((resolve) => {
            let unsubscribe = () => {};
            const finish = () => {
              if (mutation.state.status !== 'pending') {
                unsubscribe();
                resolve();
              }
            };
            unsubscribe = cache.subscribe(finish);
            finish();
          }),
      ),
    );
  });
}
describe('User Detail account status', () => {
  afterEach(async () => {
    for (const client of clients) {
      await waitFor(() => expect(client.isMutating()).toBe(0));
    }
    // Dispose this file's clients before the shared MSW fixture reset runs.
    cleanup();
    await Promise.all([...clients].map((client) => client.cancelQueries()));
    for (const client of clients) client.clear();
    clients.clear();
  });

  beforeAll(async () => {
    await import('./UserDetailPage');
  });

  it('UserStatusActions shows only the MSG07 dialog when reactivation answers 401 (BUG-124)', async () => {
    server.use(http.put('*/api/v1/users/:userId/status', () => problem(401)));
    const user = userEvent.setup();
    const { queryClient } = renderUser(11);
    await user.click(await screen.findByRole('button', { name: 'Reactivate' }, { timeout: 5000 }));
    const dialog = await screen.findByRole('dialog', { name: msg('MSG07') });
    try {
      await settleStatusMutation(queryClient);
      expect(screen.getAllByRole('dialog', { name: msg('MSG07') })).toHaveLength(1);
      expect(
        screen.getAllByText(msg('MSG07')).filter((el) => !el.closest('[role="dialog"]')),
      ).toHaveLength(0);
    } finally {
      await user.click(within(dialog).getByRole('button', { name: 'OK' }));
    }
  });

  it('AC-006.1 AC-014.6 AC-013.14 reactivates an Account an Admin deactivated, without an open hand-over, and refreshes detail', async () => {
    const user = userEvent.setup();
    const { queryClient } = renderUser(11);
    queryClient.setQueryData(getGetUsersQueryKey({ q: 'cached' }), { content: [] });
    const reactivate = await screen.findByRole('button', { name: 'Reactivate' }, { timeout: 5000 });
    expect(reactivate).toBeEnabled();
    expect(screen.queryByText(msg('MSG_NEW_IDENTITY_1'))).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Hand over responsibilities' })).toBeNull();
    await user.click(reactivate);
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    expect(
      queryClient.getQueryData<UserDetail>(getGetUserDetailQueryKey(account(11)))?.status,
    ).toBe('ACTIVE');
    expect(await screen.findByRole('button', { name: 'Deactivate' })).toBeInTheDocument();
    expect(queryClient.getQueryState(getGetUsersQueryKey({ q: 'cached' }))?.isInvalidated).toBe(
      true,
    );
    expect(screen.getByText('user11@company.example')).toBeInTheDocument();
  });

  it('AC-006.2 AC-006.8 confirms MSG57 for a co-manager without opening handover, cancels without changing the status, then deactivates (BUG-094)', async () => {
    const coManager = store.users.find((item) => item.id === account(7));
    const target = store.users.find((item) => item.id === account(3));
    if (!coManager || !target) throw new Error('Missing fixture');
    coManager.spaceIds.push(IT_SPACE_ID);
    // An Account without a name is shown by its email.
    target.fullName = null;
    const user = userEvent.setup();
    const { queryClient } = renderUser(3);
    await user.click(await screen.findByRole('button', { name: 'Deactivate' }, { timeout: 5000 }));
    let dialog = await screen.findByRole('dialog');
    expect(dialog).toHaveTextContent(msg('MSG57', { user_name: target.email }));
    expect(
      screen.queryByRole('dialog', { name: 'Hand Over Responsibilities' }),
    ).not.toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(await screen.findByRole('button', { name: 'Deactivate' })).toBeEnabled();
    expect(screen.queryByText(msg('MSG05'))).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Deactivate' }));
    dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByRole('button', { name: 'Deactivate' }));
    await settleStatusMutation(queryClient);
    expect(await screen.findByRole('button', { name: 'Reactivate' })).toBeInTheDocument();
    expect((await getUserDetail(account(3))).managedSpaces).toEqual([]);
  });

  it('AC-006.5 / AC-009.1 lists only the Space losing its last Active manager', async () => {
    const target = store.users.find((item) => item.id === account(3));
    const coManager = store.users.find((item) => item.id === account(7));
    if (!target || !coManager) throw new Error('Missing fixtures');
    target.spaceIds.push(HANDBOOK_SPACE_ID);
    coManager.spaceIds.push(IT_SPACE_ID);
    const user = userEvent.setup();
    renderUser(3);
    await user.click(await screen.findByRole('button', { name: 'Deactivate' }, { timeout: 5000 }));
    const dialog = await screen.findByRole('dialog', { name: 'Hand Over Responsibilities' });
    expect(
      await within(dialog).findByRole('combobox', { name: 'Engineering Handbook' }),
    ).toBeInTheDocument();
    expect(
      within(dialog).queryByRole('combobox', { name: 'IT Knowledge' }),
    ).not.toBeInTheDocument();
  });

  it('AC-006.4 explains disabled self-deactivation without hover (BUG-036)', async () => {
    const { queryClient } = renderUser(1);
    const button = await screen.findByRole('button', { name: 'Deactivate' }, { timeout: 5000 });
    expect(button).toBeDisabled();
    expect(button).toHaveAccessibleDescription(msg('MSG112'));
    expect(screen.getByText(msg('MSG112'))).toBeVisible();
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
  });

  it('AC-006.4 keeps the explanation narrow, under the button (BUG-817)', async () => {
    const { queryClient } = renderUser(1);
    const text = await screen.findByText(msg('MSG112'), {}, { timeout: 5000 });
    expect(text).toHaveClass(styles.explanation ?? 'missing');
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
  });

  it('User Detail has an arrow on its back link (BUG-816) and names its first section "Account" (BUG-818)', async () => {
    const { queryClient } = renderUser(1);
    const back = await screen.findByRole('link', { name: 'Back to User List' }, { timeout: 5000 });
    expect(back.querySelector('.anticon-arrow-left')).not.toBeNull();
    expect(screen.getByRole('heading', { level: 2, name: 'Account' })).toBeInTheDocument();
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
  });

  it('AC-006.3 shows MSG56 and keeps the confirmation and status when rejected', async () => {
    server.use(http.put('*/api/v1/users/:userId/status', () => problem(409, 'MSG56')));
    const user = userEvent.setup();
    renderUser(8);
    await user.click(await screen.findByRole('button', { name: 'Deactivate' }, { timeout: 5000 }));
    await user.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Deactivate' }),
    );
    expect(await screen.findByText(msg('MSG56'))).toBeInTheDocument();
    expect(screen.getByRole('dialog')).toBeInTheDocument();
    expect(screen.getByText('Active')).toBeInTheDocument();
    expect(screen.queryByText(msg('MSG05'))).not.toBeInTheDocument();
  });

  it('explainsSoleManagerRefusalBeforeHandOver_AC_006_6', async () => {
    let submissions = 0;
    server.use(
      http.put('*/api/v1/users/:userId/status', () => {
        submissions++;
        return problem(500);
      }),
    );
    const user = userEvent.setup();
    renderUser(5);
    const button = await screen.findByRole('button', { name: 'Deactivate' }, { timeout: 5000 });
    await user.click(button);
    const explanation = await screen.findByText(
      msg('MSG_NEW_IDENTITY_2', { project_names: 'IT Support, IT Network' }),
    );
    expect(explanation).toBeVisible();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(submissions).toBe(0);
    expect(screen.getByText('Active')).toBeInTheDocument();
    await waitFor(() => expect(screen.getByRole('button', { name: 'Deactivate' })).toBeEnabled());
  });

  it('AC-006.6 shows MSG_NEW_IDENTITY_2 when the server refuses a deactivation it was not told about', async () => {
    server.use(
      http.get('*/api/v1/users/:userId/handover-options', () =>
        HttpResponse.json({ projects: [], spaces: [] }),
      ),
      http.put('*/api/v1/users/:userId/status', () =>
        problem(409, 'MSG_NEW_IDENTITY_2', { params: { project_names: 'IT Support' } }),
      ),
    );
    const user = userEvent.setup();
    renderUser(2);
    await user.click(await screen.findByRole('button', { name: 'Deactivate' }, { timeout: 5000 }));
    await user.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Deactivate' }),
    );
    expect(
      await screen.findByText(msg('MSG_NEW_IDENTITY_2', { project_names: 'IT Support' })),
    ).toBeInTheDocument();
    expect(screen.getByText('Active')).toBeInTheDocument();
  });

  it('disablesActivationWithCatalogMessage_AC_014_6', async () => {
    let submissions = 0;
    server.use(
      http.put('*/api/v1/users/:userId/status', () => {
        submissions++;
        return problem(500);
      }),
    );
    const removed = store.users.find((item) => item.id === account(11));
    if (!removed) throw new Error('Missing fixture');
    removed.deactivationReason = 'REMOVED_FROM_JIRA';
    const user = userEvent.setup();
    renderUser(11);
    const button = await screen.findByRole('button', { name: 'Reactivate' }, { timeout: 5000 });
    expect(button).toBeDisabled();
    expect(button).toHaveAccessibleDescription(msg('MSG_NEW_IDENTITY_1'));
    expect(screen.getByText(msg('MSG_NEW_IDENTITY_1'))).toBeVisible();
    await user.click(button);
    expect(submissions).toBe(0);
    expect(removed.status).toBe('DEACTIVATED');
  });

  it('completesOpenSpaceHandOver_AC_013_14', async () => {
    const removed = store.users.find((item) => item.id === account(11));
    if (!removed) throw new Error('Missing fixture');
    removed.deactivationReason = 'REMOVED_FROM_JIRA';
    removed.handoverOpen = true;
    // No other Active Knowledge Manager holds the Handbook Space: it is the unresolved one.
    removed.spaceIds = [HANDBOOK_SPACE_ID];
    const user = userEvent.setup();
    const { queryClient } = renderUser(11);
    expect(await screen.findByText('Hand-over open', {}, { timeout: 5000 })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Reactivate' })).toBeDisabled();
    await user.click(await screen.findByRole('button', { name: 'Hand over responsibilities' }));
    const dialog = await screen.findByRole('dialog', { name: 'Hand Over Responsibilities' });
    await user.click(await within(dialog).findByRole('combobox', { name: 'Engineering Handbook' }));
    await user.click(await screen.findByRole('option', { name: /Võ Thanh Tâm/ }));
    expect(within(dialog).queryByRole('button', { name: 'Deactivate' })).not.toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Hand over' }));
    await settleStatusMutation(queryClient);
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByText('Hand-over open')).not.toBeInTheDocument());
    expect(screen.queryByRole('button', { name: 'Hand over responsibilities' })).toBeNull();
    expect(store.spaceHistory).toEqual([
      { spaceId: HANDBOOK_SPACE_ID, previousUserId: account(11), recipientId: account(7) },
    ]);
    expect((await getUserDetail(account(11))).managedSpaces).toEqual([]);
    expect(removed.status).toBe('DEACTIVATED');
  });

  it('AC-009.1 / AC-009.6 / AC-009.7 / AC-009.8 requires every Space, preserves data and choices, and prevents duplicate retry submissions (BUG-094)', async () => {
    const target = store.users.find((item) => item.id === account(3));
    const replacement = store.users.find((item) => item.id === account(7));
    if (!target || !replacement) throw new Error('Missing Knowledge Manager fixture');
    target.spaceIds.push(HANDBOOK_SPACE_ID);
    // Accounts without a name are shown by their email.
    target.fullName = null;
    replacement.fullName = null;
    const recipient = /user7@company\.example/;
    const user = userEvent.setup();
    const { queryClient } = renderUser(3);
    await user.click(await screen.findByRole('button', { name: 'Deactivate' }, { timeout: 5000 }));
    let dialog = await screen.findByRole('dialog', { name: 'Hand Over Responsibilities' });
    expect(dialog).toHaveTextContent(target.email);
    await within(dialog).findByRole('combobox', { name: 'IT Knowledge' });
    await user.click(within(dialog).getByRole('button', { name: 'Deactivate' }));
    expect(
      await within(dialog).findByText(msg('MSG01', { field_name: 'Engineering Handbook' })),
    ).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(store.spaceHistory).toEqual([]);
    expect(target.status).toBe('ACTIVE');
    expect(target.spaceIds).toHaveLength(2);

    let fails = true;
    let calls = 0;
    let finish: (() => void) | undefined;
    const pending = new Promise<void>((resolve) => {
      finish = resolve;
    });
    server.use(
      http.put('*/api/v1/users/:userId/status', async () => {
        calls++;
        if (fails) return problem(500);
        await pending;
        return undefined;
      }),
    );
    await user.click(screen.getByRole('button', { name: 'Deactivate' }));
    dialog = await screen.findByRole('dialog', { name: 'Hand Over Responsibilities' });
    for (const name of ['IT Knowledge', 'Engineering Handbook']) {
      await user.click(await within(dialog).findByRole('combobox', { name }));
      await user.click(await screen.findByRole('option', { name: recipient, selected: false }));
    }
    await user.click(within(dialog).getByRole('button', { name: 'Deactivate' }));
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    expect(within(dialog).getAllByText(recipient)).toHaveLength(2);
    expect(target.status).toBe('ACTIVE');
    expect(store.spaceHistory).toEqual([]);
    const cachedRecipient = getGetUserDetailQueryKey(account(7));
    queryClient.setQueryData(cachedRecipient, {});
    fails = false;
    try {
      await user.dblClick(within(dialog).getByRole('button', { name: 'Deactivate' }));
      await waitFor(() => expect(calls).toBe(2));
      expect(within(dialog).getByRole('button', { name: /Deactivate/ })).toBeDisabled();
      expect(within(dialog).getByRole('combobox', { name: 'IT Knowledge' })).toBeDisabled();
      expect(store.spaceHistory).toEqual([]);
      // Escape cannot close the popup while the request runs.
      fireEvent.keyDown(dialog, { key: 'Escape', code: 'Escape', keyCode: 27 });
      expect(
        screen.getByRole('dialog', { name: 'Hand Over Responsibilities' }),
      ).toBeInTheDocument();
    } finally {
      finish?.();
    }
    await settleStatusMutation(queryClient);
    expect(await screen.findByRole('button', { name: 'Reactivate' })).toBeInTheDocument();
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    expect((await getUserDetail(account(3))).managedSpaces).toEqual([]);
    expect(store.spaceHistory).toHaveLength(2);
    expect(queryClient.getQueryState(cachedRecipient)?.isInvalidated).toBe(true);
  });

  it('AC-006.6 / AC-009.5 blocks the Knowledge Manager when no eligible replacement exists', async () => {
    setDevUser('admin');
    const options = await getUserHandoverOptions(account(3));
    let submissions = 0;
    server.use(
      http.get('*/api/v1/users/:userId/handover-options', () =>
        HttpResponse.json({
          projects: [],
          spaces: options.spaces.map((item) => ({ ...item, recipients: [] })),
        }),
      ),
      http.put('*/api/v1/users/:userId/status', () => {
        submissions++;
        return problem(500);
      }),
    );
    const user = userEvent.setup();
    renderUser(3);
    await user.click(await screen.findByRole('button', { name: 'Deactivate' }, { timeout: 5000 }));
    const dialog = await screen.findByRole('dialog');
    expect((await within(dialog).findAllByText(msg('MSG118'))).length).toBeGreaterThan(0);
    expect(
      within(dialog)
        .getAllByRole('combobox')
        .every((field) => field.hasAttribute('disabled')),
    ).toBe(true);
    await user.click(within(dialog).getByRole('button', { name: 'Deactivate' }));
    expect(submissions).toBe(0);
    expect(screen.getByText('Active')).toBeInTheDocument();
  });

  it('AC-006.8 / AC-009.8 prevents deactivation until options finish loading (BUG-035)', async () => {
    setDevUser('admin');
    const options = await getUserHandoverOptions(account(3));
    let finish: (() => void) | undefined;
    const pending = new Promise<void>((resolve) => {
      finish = resolve;
    });
    let requests = 0;
    server.use(
      http.get('*/api/v1/users/:userId/handover-options', async () => {
        requests++;
        await pending;
        return HttpResponse.json(options);
      }),
    );
    const user = userEvent.setup();
    renderUser(3);
    const deactivate = await screen.findByRole('button', { name: 'Deactivate' }, { timeout: 5000 });
    // Two clicks before React re-renders: the second one must not start a second lookup.
    act(() => {
      deactivate.click();
      deactivate.click();
    });
    try {
      await waitFor(() => expect(requests).toBe(1));
      expect(screen.getByRole('button', { name: 'Deactivate' })).toBeDisabled();
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    } finally {
      finish?.();
    }
    const dialog = await screen.findByRole('dialog', { name: 'Hand Over Responsibilities' });
    await within(dialog).findByRole('combobox', { name: 'IT Knowledge' });
    await waitFor(() =>
      expect(within(dialog).getByRole('button', { name: 'Deactivate' })).toBeEnabled(),
    );
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
  });

  it('gives the focus back to Deactivate after its popup closes (BUG-800)', async () => {
    let finish: (() => void) | undefined;
    const pending = new Promise<void>((resolve) => {
      finish = resolve;
    });
    server.use(
      http.get('*/api/v1/users/:userId/handover-options', async () => {
        await pending;
        return HttpResponse.json({ projects: [], spaces: [] });
      }),
    );
    const user = userEvent.setup();
    renderUser(2);
    const deactivate = await screen.findByRole('button', { name: 'Deactivate' }, { timeout: 5000 });
    await user.click(deactivate);
    await waitFor(() => expect(deactivate).toBeDisabled());
    // A browser drops the focus of a button that gets disabled; jsdom keeps it, so drop it by hand.
    const other = document.body.appendChild(document.createElement('input'));
    other.focus();
    other.remove();
    expect(document.body).toHaveFocus();
    finish?.();
    await screen.findByRole('dialog');
    await user.keyboard('{Escape}');
    await waitFor(() => expect(deactivate).toHaveFocus());
  });

  it('AC-006.8 / AC-009.8 retries a failed detail load and a failed recipient lookup, enables handover confirmation after the retry and retains status after cancelling (BUG-035)', async () => {
    server.use(
      http.get('*/api/v1/users/:userId', () => problem(500), { once: true }),
      http.get('*/api/v1/users/:userId/handover-options', () => problem(500), { once: true }),
    );
    const user = userEvent.setup();
    renderUser(3);
    expect(await screen.findByRole('alert', {}, { timeout: 5000 })).toHaveTextContent(msg('MSG06'));
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    await user.click(await screen.findByRole('button', { name: 'Deactivate' }));
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    const dialog = await screen.findByRole('dialog', { name: 'Hand Over Responsibilities' });
    await within(dialog).findByRole('combobox', { name: 'IT Knowledge' });
    await waitFor(() =>
      expect(within(dialog).getByRole('button', { name: 'Deactivate' })).toBeEnabled(),
    );
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(await screen.findByRole('button', { name: 'Deactivate' })).toBeEnabled();
  });

  it('AC-006.8 maps recipient error spaceHandovers.0.recipientId to its handover Select and keeps choices (BUG-042)', async () => {
    const label = 'IT Knowledge';
    const recipient = /Võ Thanh Tâm/;
    server.use(
      http.put('*/api/v1/users/:userId/status', () =>
        problem(400, 'MSG01', {
          params: { field_name: label },
          fieldErrors: [
            {
              field: 'spaceHandovers.0.recipientId',
              code: 'MSG01',
              params: { field_name: label },
            },
          ],
        }),
      ),
    );
    const user = userEvent.setup();
    renderUser(3);
    await user.click(await screen.findByRole('button', { name: 'Deactivate' }, { timeout: 5000 }));
    const dialog = await screen.findByRole('dialog', { name: 'Hand Over Responsibilities' });
    await user.click(await within(dialog).findByRole('combobox', { name: label }));
    await user.click(await screen.findByRole('option', { name: recipient, selected: false }));
    await user.click(within(dialog).getByRole('button', { name: 'Deactivate' }));
    expect(
      await within(dialog).findByText(msg('MSG01', { field_name: label })),
    ).toBeInTheDocument();
    expect(within(dialog).getByRole('combobox', { name: label })).toHaveAttribute(
      'aria-invalid',
      'true',
    );
    expect(within(dialog).getAllByText(recipient).length).toBeGreaterThan(0);
    await waitFor(() =>
      expect(within(dialog).getByRole('button', { name: 'Deactivate' })).toBeEnabled(),
    );
    expect(screen.getByText('Active')).toBeInTheDocument();
  });
});

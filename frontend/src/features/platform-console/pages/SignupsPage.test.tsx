import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import type { SignupApproveRequest, SignupReviewPage } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';
import { REVIEW_TEXTS } from '../hooks/signup-review';
import { seedSignups } from '../mocks/data';

const CONSOLE = { host: 'admin.localhost' };
const APPROVE_URL = '*/api/v1/console/signups/:id/approve';
const REJECT_URL = '*/api/v1/console/signups/:id/reject';
const CONFLICT = { operator: 'minh.operator@tsolve.io.vn', at: '2026-12-14T09:30:00Z' };

function rows() {
  return within(screen.getByRole('table', { name: 'Sign-ups' }))
    .getAllByRole('row')
    .slice(1);
}

/** The row of a company; its buttons are in the same table row. */
const rowOf = (company: string) => within(screen.getByText(company).closest('tr') as HTMLElement);

/** The Reject offered in the failure message once it is there (AC-004.6). */
const offeredReject = () =>
  waitFor(() => {
    const [button] = screen
      .getAllByRole('alert')
      .flatMap((alert) => within(alert).queryAllByRole('button', { name: 'Reject' }));
    expect(button).toBeDefined();
    return button as HTMLElement;
  });

/** A field refusal: the field's message in the failure alert, without "Try again" (AC-004.6). */
async function refused(text: string) {
  // A toast still on screen is an alert too, so look for the one that holds the message.
  const alert = await waitFor(() => {
    const found = screen.getAllByRole('alert').find((el) => within(el).queryByText(text));
    expect(found, `an alert that says "${text}"`).toBeDefined();
    return found as HTMLElement;
  });
  expect(alert).not.toHaveTextContent('Try again');
}

async function open(path = '/signups') {
  const user = userEvent.setup();
  const view = renderApp(path, CONSOLE);
  await screen.findByRole('table', { name: 'Sign-ups' }, { timeout: 5000 });
  await screen.findByText('Hooli', {}, { timeout: 5000 });
  return { user, ...view };
}

describe('SignupsPage', () => {
  it('AC-004.1 lists the marked Sign-ups first', async () => {
    await open();
    expect(rows().map((row) => within(row).getAllByRole('cell')[0]?.textContent)).toEqual([
      'Massive Dynamic massivedynamic · massivedynamic.com',
      'Stark Industries stark · stark.com',
      'Hooli hooli · hooli.com',
      'Initech initech · initech.com',
      'Pied Piper piedpiper · piedpiper.com',
      'Acme Again acme · acme.com',
    ]);
  });

  it('AC-004.11 marks a stuck creation with its time and keeps the buttons disabled', async () => {
    await open();
    const stark = rowOf('Stark Industries');
    expect(stark.getByText('Creation stuck since 14/12/2026 16:30')).toBeInTheDocument();
    expect(stark.getByText('Being approved by minh.operator@tsolve.io.vn')).toBeInTheDocument();
    expect(stark.getByRole('button', { name: 'Approve' })).toBeDisabled();
    expect(stark.getByRole('button', { name: 'Reject' })).toBeDisabled();
    expect(rowOf('Pied Piper').queryByText(/Creation stuck since/)).not.toBeInTheDocument();
  });

  it('AC-004.11 fits the stuck mark beside Actions at 1512 px (BUG-662)', async () => {
    await open();
    const table = screen.getByRole('table', { name: 'Sign-ups' });
    const mark = rowOf('Stark Industries').getByText('Creation stuck since 14/12/2026 16:30');
    expect(mark.closest('td')).not.toHaveClass('ant-table-cell-ellipsis');

    // jsdom has no layout. Check both the scroll width and the column widths against the shell.
    const available = 1512 - 252 - 2 * 24;
    const widths = Array.from(table.querySelectorAll('col'), (col) => parseFloat(col.style.width));
    expect(widths).toHaveLength(5);
    expect(widths.reduce((sum, width) => sum + width, 0)).toBeLessThanOrEqual(available);
    expect(parseFloat(table.style.width)).toBeLessThanOrEqual(available);
  });

  it('AC-004.12 names the failed step', async () => {
    await open();
    const massive = rowOf('Massive Dynamic');
    expect(massive.getByText('Last approval failed (3)')).toBeInTheDocument();
    expect(massive.getByText('Pending approval')).toBeInTheDocument();
    expect(massive.getByRole('button', { name: 'Approve' })).toBeEnabled();
    expect(massive.getByRole('button', { name: 'Reject' })).toBeEnabled();
    expect(rowOf('Hooli').queryByText(/Last approval failed/)).not.toBeInTheDocument();
  });

  it('AC-004.12 names step 0 as the checks before creation', async () => {
    const [hooli] = seedSignups();
    if (!hooli) throw new Error('Missing seed sign-ups');
    const content: SignupReviewPage['content'] = [
      { ...hooli, needsAction: 'APPROVAL_FAILED', failureStep: '0' },
    ];
    server.use(
      http.get('*/api/v1/console/signups', () =>
        HttpResponse.json<SignupReviewPage>({
          content,
          page: { number: 0, size: 20, totalElements: 1, totalPages: 1 },
        }),
      ),
    );
    await open();
    const failed = rowOf('Hooli');
    expect(failed.getByText('Last approval failed (checks before creation)')).toBeInTheDocument();
    expect(failed.queryByText('Last approval failed (0)')).not.toBeInTheDocument();
  });

  it('edge 1 AC-004.12 follows needsAction, not a left-over failureStep', async () => {
    const [hooli, initech] = seedSignups();
    if (!hooli || !initech) throw new Error('Missing seed sign-ups');
    const content: SignupReviewPage['content'] = [
      {
        ...hooli,
        status: 'PROVISIONING',
        actedBy: CONFLICT.operator,
        actedAt: CONFLICT.at,
        needsAction: null,
        failureStep: 'timeout',
      },
      { ...initech, mxNotGoogle: true, needsAction: 'APPROVAL_FAILED', failureStep: 'timeout' },
    ];
    server.use(
      http.get('*/api/v1/console/signups', () =>
        HttpResponse.json<SignupReviewPage>({
          content,
          page: { number: 0, size: 20, totalElements: 2, totalPages: 1 },
        }),
      ),
    );
    await open();
    const failed = rowOf('Initech');
    expect(failed.getByText('Last approval failed (timeout)')).toBeInTheDocument();
    expect(failed.getByText('MX is not Google')).toBeInTheDocument();
    expect(
      rowOf('Hooli').queryByText(/Creation stuck since|Last approval failed/),
    ).not.toBeInTheDocument();
  });

  it('AC-004.1 shows the whole Google Workspace warning, not a cut line (BUG-806)', async () => {
    await open();
    const warning = rowOf('Initech').getByText(REVIEW_TEXTS.notGoogle);
    expect(warning.closest('.ant-typography-ellipsis')).toBeNull();
    expect(warning.closest('td')).not.toHaveClass('ant-table-cell-ellipsis');
  });

  it('AC-004.1 shows the whole decision in History, rejection reason included (BUG-813)', async () => {
    const { user } = await open();
    await user.click(screen.getByRole('tab', { name: 'History' }));
    const decision = await screen.findByText(/Rejected by .* · Not a company domain\.$/);
    expect(decision.closest('.ant-typography-ellipsis')).toBeNull();
    expect(decision.closest('td')).not.toHaveClass('ant-table-cell-ellipsis');
  });

  it('AC-004.1 AC-004.8 AC-004.9 lists the open Sign-ups with their labels, and locks one being approved', async () => {
    await open();
    expect(rowOf('Initech').getByText('MX is not Google')).toBeInTheDocument();
    expect(rowOf('Initech').getByText(REVIEW_TEXTS.notGoogle)).toBeInTheDocument();
    const pied = rowOf('Pied Piper');
    expect(pied.getByText('Being approved by minh.operator@tsolve.io.vn')).toBeInTheDocument();
    expect(pied.getByRole('button', { name: 'Approve' })).toBeDisabled();
    expect(pied.getByRole('button', { name: 'Reject' })).toBeDisabled();
  });

  it('AC-004.1 lists the decided Sign-ups newest first in History, and pages', async () => {
    const { user, router } = await open();
    await user.click(screen.getByRole('tab', { name: 'History' }));
    expect(await screen.findByText(/^Approved by lan\.operator/)).toBeInTheDocument();
    expect(router.state.location.search).toBe('?view=HISTORY');
    expect(rows().map((row) => within(row).getAllByRole('cell')[0]?.textContent)).toEqual([
      'Vandelay vandelay · vandelay.com',
      'Gmail Shop gmailshop · gmailshop.com',
    ]);
    expect(screen.getByText(/Rejected by .* · Not a company domain\.$/)).toBeInTheDocument();
    await user.click(screen.getByRole('tab', { name: 'Open' }));
    await waitFor(() => expect(router.state.location.search).toBe(''));
  });

  it('AC-004.1 tries the list again after a failure, and pages through the open and the decided Sign-ups', async () => {
    const many: SignupReviewPage = {
      content: seedSignups().slice(0, 1),
      page: { number: 0, size: 20, totalElements: 25, totalPages: 2 },
    };
    server.use(
      http.get('*/api/v1/console/signups', () => problem(500, 'MSG06'), { once: true }),
      http.get('*/api/v1/console/signups', () => HttpResponse.json(many)),
    );
    const user = userEvent.setup();
    const { router } = renderApp('/signups', CONSOLE);
    await user.click(await screen.findByRole('button', { name: 'Try again' }, { timeout: 5000 }));
    await screen.findByText('Total 25 items');
    await user.click(screen.getByTitle('Next Page'));
    await waitFor(() => expect(router.state.location.search).toBe('?page=2'));
    await user.click(screen.getByRole('tab', { name: 'History' }));
    await user.click(await screen.findByTitle('Next Page'));
    await waitFor(() => expect(router.state.location.search).toBe('?view=HISTORY&page=2'));
  });

  it('AC-004.3 approves a Sign-up and shows MSG128', async () => {
    const { user } = await open();
    await user.click(rowOf('Hooli').getByRole('button', { name: 'Approve' }));
    expect(await screen.findByText(msg('MSG128', { site_name: 'hooli' }))).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByText('Hooli')).not.toBeInTheDocument());
  });

  it('AC-011.8 opens the sign-in page, with no message of this page, when Approve answers 401', async () => {
    server.use(http.post(APPROVE_URL, () => problem(401, 'MSG07'), { once: true }));
    const { user } = await open();
    await user.click(rowOf('Hooli').getByRole('button', { name: 'Approve' }));
    expect(
      await screen.findByRole('heading', { name: 'Sign in to T-Solve Console' }),
    ).toBeVisible();
    expect(screen.queryByText(msg('MSG06'))).not.toBeInTheDocument();
  });

  it('AC-004.4 AC-004.5 AC-004.6 tells who acted first, why the create failed, and offers Reject with the taken name prefilled', async () => {
    server.use(
      http.post(
        APPROVE_URL,
        () => problem(409, undefined, { params: { status: 'REJECTED', ...CONFLICT } }),
        { once: true },
      ),
      http.post(APPROVE_URL, () => problem(502, undefined, { params: { step: 'migrate' } }), {
        once: true,
      }),
      http.post(
        APPROVE_URL,
        () =>
          problem(502, undefined, {
            params: { step: '0', taken: 'GOOGLE_DOMAIN', field: 'googleDomain', code: 'MSG138' },
          }),
        { once: true },
      ),
      http.post(APPROVE_URL, () => problem(500, 'MSG06'), { once: true }),
    );
    const { user } = await open();
    const approve = async () => {
      const button = rowOf('Hooli').getByRole('button', { name: /Approve/ });
      await waitFor(() => expect(button).toBeEnabled());
      await user.click(button);
    };
    await approve();
    expect(
      await screen.findByText(
        'This sign-up was already rejected by minh.operator@tsolve.io.vn at 14/12/2026 16:30.',
      ),
    ).toBeInTheDocument();
    await approve();
    expect(await screen.findByText(REVIEW_TEXTS.failed('migrate'))).toBeInTheDocument();
    expect(screen.queryByRole('alert')?.querySelector('button')).toBeFalsy();
    await approve();
    await refused(msg('MSG138'));
    expect(rowOf('Hooli').getByRole('button', { name: /Approve/ })).toBeEnabled();
    await user.click(await offeredReject());
    expect(await screen.findByRole('textbox', { name: 'Reason' })).toHaveValue(
      REVIEW_TEXTS.domainTaken('hooli.com'),
    );
    await user.click(screen.getByRole('button', { name: 'Cancel' }));
    await waitFor(() =>
      expect(screen.queryByRole('dialog', { name: 'Reject Sign-up' })).not.toBeInTheDocument(),
    );
    await approve();
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    await user.click(rowOf('Acme Again').getByRole('button', { name: /Approve/ }));
    await refused(msg('MSG125'));
    await user.click(await offeredReject());
    expect(await screen.findByRole('textbox', { name: 'Reason' })).toHaveValue(
      REVIEW_TEXTS.siteTaken('acme'),
    );
  });

  it('AC-004.5 AC-004.6 approves again and rejects with the version the mock raised on a 502 (BUG-507)', async () => {
    const signup = seedSignups().find((row) => row.companyName === 'Acme Again');
    if (!signup) throw new Error('Missing Acme Again sign-up');
    const path = `/api/v1/console/signups/${signup.signupId}/approve`;
    const versions: Promise<number>[] = [];
    const onRequest = ({ request }: { request: Request }) => {
      if (request.method === 'POST' && new URL(request.url).pathname === path) {
        const body = request.clone().json();
        versions.push(body.then((data: SignupApproveRequest) => data.version));
      }
    };
    server.events.on('request:start', onRequest);
    try {
      const { user } = await open();
      await user.click(rowOf('Acme Again').getByRole('button', { name: /Approve/ }));
      await refused(msg('MSG125'));
      const firstNotice = screen.getByText(msg('MSG125'));
      await user.click(rowOf('Acme Again').getByRole('button', { name: /Approve/ }));
      await waitFor(() => expect(firstNotice).not.toBeInTheDocument());
      await refused(msg('MSG125'));
      await user.click(await offeredReject());
      const dialog = within(await screen.findByRole('dialog', { name: 'Reject Sign-up' }));
      await user.click(dialog.getByRole('button', { name: 'Reject' }));
      await waitFor(() => expect(screen.queryByText('Acme Again')).not.toBeInTheDocument());
      expect(await Promise.all(versions)).toEqual([signup.version, signup.version + 2]);
    } finally {
      server.events.removeListener('request:start', onRequest);
    }
  });

  it('AC-004.5 AC-004.6 sends the refreshed version on retry and on the offered Reject (BUG-541)', async () => {
    const content = seedSignups().slice(0, 2);
    const approvals: unknown[] = [];
    let rejection: unknown;
    server.use(
      http.get('*/api/v1/console/signups', () =>
        HttpResponse.json<SignupReviewPage>({
          content,
          page: { number: 0, size: 20, totalElements: 2, totalPages: 1 },
        }),
      ),
      http.post(APPROVE_URL, async ({ params, request }) => {
        const signup = content.find((row) => row.signupId === params.id);
        if (!signup) return problem(404, 'MSG04');
        approvals.push(await request.json());
        signup.version += 2; // Claim and restore.
        return approvals.length === 1
          ? problem(502, undefined, { params: { step: 'migrate' } })
          : problem(502, undefined, {
              params: { step: '0', taken: 'SITE_NAME', field: 'siteName', code: 'MSG125' },
            });
      }),
      http.post(REJECT_URL, async ({ request }) => {
        rejection = await request.json();
        return HttpResponse.json({ emailQueued: true });
      }),
    );
    const { user } = await open();
    await user.click(rowOf('Initech').getByRole('button', { name: 'Approve' }));
    await screen.findByText(REVIEW_TEXTS.failed('migrate'));
    // The spinner icon can still be leaving, and it adds "loading" to the button's name.
    await user.click(rowOf('Initech').getByRole('button', { name: /Approve/ }));
    await refused(msg('MSG125'));
    await user.click(await offeredReject());
    expect(approvals).toEqual([{ version: 1 }, { version: 3 }]);
    const dialog = within(await screen.findByRole('dialog', { name: 'Reject Sign-up' }));
    await user.click(dialog.getByRole('button', { name: 'Reject' }));
    await waitFor(() => expect(rejection).toMatchObject({ version: 5 }));
  });

  it.each([
    { status: 'REPLACED', text: 'This Sign-up was replaced by a newer one.' },
    { status: 'PENDING_APPROVAL', text: 'This Sign-up is pending again. Review it once more.' },
    {
      status: 'PROVISIONING',
      text: 'This sign-up was already being approved by minh.operator@tsolve.io.vn at 14/12/2026 16:30.',
    },
  ])(
    'AC-004.4 says what happened to a $status Sign-up and reloads the list (BUG-542)',
    async ({ status, text }) => {
      let lists = 0;
      server.use(
        http.get('*/api/v1/console/signups', () => {
          lists += 1;
          return HttpResponse.json<SignupReviewPage>({
            content: seedSignups().slice(0, 1),
            page: { number: 0, size: 20, totalElements: 1, totalPages: 1 },
          });
        }),
        http.post(APPROVE_URL, () => problem(409, undefined, { params: { status, ...CONFLICT } })),
      );
      const { user } = await open();
      await user.click(rowOf('Hooli').getByRole('button', { name: 'Approve' }));
      expect(await screen.findByText(text)).toBeInTheDocument();
      await waitFor(() => expect(lists).toBe(2));
      expect(document.body).not.toHaveTextContent('undefined');
    },
  );

  it.each<{ field: string; why: Record<string, string>; text: string }>([
    {
      field: 'email',
      why: { code: 'MSG155' },
      text: 'This email cannot be added because it is already used in another T-Solve workspace.',
    },
    { field: 'siteName', why: { code: 'MSG139' }, text: msg('MSG139') },
    {
      field: 'companyName',
      why: { rule: 'The company name must have 1 to 200 characters after trimming.' },
      text: 'The company name must have 1 to 200 characters after trimming.',
    },
  ])(
    'AC-004.6 shows the message of a refused $field with Reject and without Try again',
    async ({ field, why, text }) => {
      server.use(
        http.post(APPROVE_URL, () =>
          problem(502, undefined, { params: { step: '0', field, ...why } }),
        ),
      );
      const { user } = await open();
      await user.click(rowOf('Hooli').getByRole('button', { name: 'Approve' }));
      await refused(text);
      expect(rowOf('Hooli').getByRole('button', { name: /Approve/ })).toBeEnabled();
      await user.click(await offeredReject());
      expect(await screen.findByRole('textbox', { name: 'Reason' })).toHaveValue('');
    },
  );

  it('AC-004.5 shows MSG06 and reloads when a 502 carries no step', async () => {
    let lists = 0;
    server.use(
      http.get('*/api/v1/console/signups', () => {
        lists += 1;
        return HttpResponse.json<SignupReviewPage>({
          content: seedSignups().slice(0, 1),
          page: { number: 0, size: 20, totalElements: 1, totalPages: 1 },
        });
      }),
      http.post(APPROVE_URL, () => new HttpResponse(null, { status: 502 })),
    );
    const { user } = await open();
    await user.click(rowOf('Hooli').getByRole('button', { name: 'Approve' }));
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    await waitFor(() => expect(lists).toBe(2));
    expect(screen.queryByText(REVIEW_TEXTS.failed('undefined'))).not.toBeInTheDocument();
  });

  it('AC-003.4 warns when the Sign-up was rejected but the email could not be queued', async () => {
    server.use(http.post(REJECT_URL, () => HttpResponse.json({ emailQueued: false })));
    const { user } = await open();
    await user.click(rowOf('Initech').getByRole('button', { name: 'Reject' }));
    const dialog = within(await screen.findByRole('dialog', { name: 'Reject Sign-up' }));
    await user.click(dialog.getByRole('button', { name: 'Reject' }));
    expect(await screen.findByText('The email could not be queued.')).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
  });

  it('AC-005.1 AC-004.9 rejects a non-Google Sign-up with its reason prefilled', async () => {
    const { user } = await open();
    await user.click(rowOf('Initech').getByRole('button', { name: 'Reject' }));
    expect(await screen.findByRole('textbox', { name: 'Reason' })).toHaveValue(
      REVIEW_TEXTS.notGoogleReason,
    );
    await user.click(
      within(screen.getByRole('dialog', { name: 'Reject Sign-up' })).getByRole('button', {
        name: 'Reject',
      }),
    );
    await waitFor(() => expect(screen.queryByText('Initech')).not.toBeInTheDocument());
  });

  it('AC-005.2 AC-005.3 checks the reason, shows the server refusals and tells who decided first (BUG-543)', async () => {
    server.use(
      http.post(
        REJECT_URL,
        () => problem(400, undefined, { params: { reason: 'REASON_TOO_LONG' } }),
        { once: true },
      ),
      http.post(
        REJECT_URL,
        () =>
          problem(400, 'MSG01', {
            fieldErrors: [{ field: 'reason', code: 'MSG01', params: { field_name: 'Reason' } }],
          }),
        { once: true },
      ),
      http.post(REJECT_URL, () => problem(500, 'MSG06'), { once: true }),
      http.post(
        REJECT_URL,
        () => problem(409, undefined, { params: { status: 'APPROVED', ...CONFLICT } }),
        { once: true },
      ),
    );
    const { user } = await open();
    await user.click(rowOf('Hooli').getByRole('button', { name: 'Reject' }));
    const dialog = within(await screen.findByRole('dialog', { name: 'Reject Sign-up' }));
    const reason = dialog.getByRole('textbox', { name: 'Reason' });
    // The form redraws its error, so a found element can be gone before it is checked (BUG-543).
    const shown = (text: string) =>
      waitFor(() => expect(dialog.getByText(text)).toBeInTheDocument());
    const send = () => user.click(dialog.getByRole('button', { name: 'Reject' }));
    await send();
    await shown(msg('MSG01', { field_name: 'Reason' }));
    await user.click(reason);
    await user.paste('x'.repeat(501));
    await send();
    await shown(REVIEW_TEXTS.reasonTooLong);
    await user.clear(reason);
    await user.type(reason, 'Duplicate company');
    await send();
    await shown(REVIEW_TEXTS.reasonTooLong);
    await user.type(reason, '.');
    await send();
    await shown(msg('MSG01', { field_name: 'Reason' }));
    await user.type(reason, '.');
    await send();
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    await send();
    expect(
      await dialog.findByText(
        'This sign-up was already approved by minh.operator@tsolve.io.vn at 14/12/2026 16:30.',
      ),
    ).toBeInTheDocument();
    expect(dialog.getByRole('button', { name: 'Reject' })).toBeDisabled();
    await user.click(dialog.getByRole('button', { name: 'Cancel' }));
    await waitFor(() =>
      expect(screen.queryByRole('dialog', { name: 'Reject Sign-up' })).not.toBeInTheDocument(),
    );
  });
});

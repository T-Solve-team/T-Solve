import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import {
  getGetSignupProgressQueryKey,
  getListSignupsQueryKey,
  type ConsoleOverview,
  type SignupApproveRequest,
  type SignupAttempt,
  type SignupAttemptStep,
  type SignupProgress,
  type SignupReview,
  type SignupReviewPage,
} from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';
import { REVIEW_TEXTS } from '../hooks/signup-review';
import { SIGNUP_IDS, seedSignups } from '../mocks/data';

const CONSOLE = { host: 'admin.localhost' };
const APPROVE_URL = '*/api/v1/console/signups/:id/approve';
const REJECT_URL = '*/api/v1/console/signups/:id/reject';
const PROGRESS_URL = '*/api/v1/console/signups/:id/progress';
const CONFLICT = { operator: 'minh.operator@tsolve.io.vn', at: '2026-12-14T09:30:00Z' };
const TABLES_FAILED = 'The workspace could not be created (Tables). Nothing was kept. Try again.';
const CLEAN_UP = 'Some parts could not be removed. Ask the operations team to clean up.';
const REFERENCE = '5d0c7a1e-1111-4000-8000-000000000001';
const EARLIER_REFERENCE = '5d0c7a1e-2222-4000-8000-000000000002';
/** Step names of platform AC-013.32, by step number. */
const STEPS = [
  'Checks',
  'Database',
  'Tables',
  'Workspace identity',
  'Catalog record',
  'Sign-in setup',
  'First Admin account',
  'Invitation email',
];

/** An instant `seconds` after 15/12/2026 09:00:00 Vietnam time. */
const at = (seconds: number) =>
  new Date(Date.parse('2026-12-15T02:00:00Z') + seconds * 1000).toISOString();

const step = (
  number: number,
  result: SignupAttemptStep['result'],
  start: number,
  end: number | null,
): SignupAttemptStep => ({
  step: number,
  result,
  startedAt: at(start),
  endedAt: end === null ? null : at(end),
  logUrl: null,
});

const attempt = (extra: Partial<SignupAttempt> = {}): SignupAttempt => ({
  referenceId: REFERENCE,
  operator: CONFLICT.operator,
  startedAt: at(0),
  endedAt: at(90),
  result: 'SUCCEEDED',
  failedStep: null,
  reasonCode: null,
  refusedField: null,
  refusedCode: null,
  refusedRule: null,
  cleanupNeeded: false,
  steps: [],
  logUrl: null,
  logsExpired: false,
  ...extra,
});

/** A failed attempt that got as far as `failedStep`. */
const failedAt = (failedStep: number, extra: Partial<SignupAttempt> = {}) =>
  attempt({
    result: 'FAILED',
    failedStep,
    steps: STEPS.slice(0, failedStep + 1).map((_, n) =>
      step(n, n === failedStep ? 'FAILED' : 'DONE', n, n + 1),
    ),
    ...extra,
  });

function serveProgress(
  attempts: SignupAttempt[],
  siteUrl: string | null = null,
  logRetentionDays = 15,
) {
  server.use(
    http.get(PROGRESS_URL, () =>
      HttpResponse.json<SignupProgress>({ attempts, siteUrl, logRetentionDays }),
    ),
  );
}

/** The block of one attempt in the panel: the smallest one that holds its heading and reference. */
function attemptOf(panel: HTMLElement, reference: string) {
  let block = within(panel).getByText(new RegExp(reference));
  while (!block.querySelector('h5')) block = block.parentElement as HTMLElement;
  return block;
}

function serveList(content: () => SignupReview[]) {
  const reads = { count: 0 };
  server.use(
    http.get('*/api/v1/console/signups', () => {
      reads.count += 1;
      const rows = content();
      return HttpResponse.json<SignupReviewPage>({
        content: rows,
        page: { number: 0, size: 20, totalElements: rows.length, totalPages: 1 },
      });
    }),
  );
  return reads;
}

function seed(id: string): SignupReview {
  const row = seedSignups().find((item) => item.signupId === id);
  if (!row) throw new Error(`Missing seed sign-up ${id}`);
  return row;
}

/** The progress panel of a company: a dialog named after it (AC-013.5, AC-013.6). */
const panelOf = (company: string) =>
  screen.findByRole('dialog', { name: new RegExp(company) }, { timeout: 5000 });

async function closePanel(user: ReturnType<typeof userEvent.setup>, company: string) {
  const panel = await panelOf(company);
  await user.click(within(panel).getByRole('button', { name: /close/i }));
  await waitFor(() =>
    expect(screen.queryByRole('dialog', { name: new RegExp(company) })).not.toBeInTheDocument(),
  );
}

/** The list item or table row of a step in the panel. */
const stepOf = (panel: HTMLElement, name: string) =>
  within(panel).getByText(name).closest('li, tr') as HTMLElement;

/** Fakes the interval timers, so that a test drives the polling. */
function fakeIntervals() {
  vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] });
  onTestFinished(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
  });
}

const advance = (ms: number) =>
  act(() => {
    vi.advanceTimersByTime(ms);
  });

/** An overview with this poll interval; wait for its menu link to know that it has arrived. */
function servePollSeconds(progressPollSeconds: number) {
  server.use(
    http.get('*/api/v1/console/overview', () =>
      HttpResponse.json<ConsoleOverview>({
        active: 5,
        suspended: 1,
        failing: 1,
        pendingSignups: 4,
        signupsNeedAction: 2,
        platformStatusUrl: 'https://grafana.tsolve.io.vn/d/tsolve-platform',
        alertsUrl: null,
        progressPollSeconds,
      }),
    ),
  );
  return () => screen.findByRole('link', { name: /Platform status/ }, { timeout: 5000 });
}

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

  it('AC-004.12 names the step in the mark', async () => {
    serveList(() => [
      seed(SIGNUP_IDS.failed),
      { ...seed(SIGNUP_IDS.initech), needsAction: 'APPROVAL_FAILED', failureStep: 'unknown' },
      seed(SIGNUP_IDS.hooli),
    ]);
    await open();
    const massive = rowOf('Massive Dynamic');
    expect(massive.getByText('Last approval failed (Workspace identity)')).toBeInTheDocument();
    expect(rowOf('Initech').getByText('Last approval failed (unknown)')).toBeInTheDocument();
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
      await screen.findByRole('heading', { name: 'Sign In to T-Solve Console' }),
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
      http.post(APPROVE_URL, () => problem(502, undefined, { params: { step: '2' } }), {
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
    await closePanel(user, 'Hooli');
    expect(await screen.findByText(TABLES_FAILED)).toBeInTheDocument();
    expect(screen.queryByRole('alert')?.querySelector('button')).toBeFalsy();
    await approve();
    await closePanel(user, 'Hooli');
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
    await closePanel(user, 'Acme Again');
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
      await closePanel(user, 'Acme Again');
      await refused(msg('MSG125'));
      const firstNotice = screen.getByText(msg('MSG125'));
      await user.click(rowOf('Acme Again').getByRole('button', { name: /Approve/ }));
      await waitFor(() => expect(firstNotice).not.toBeInTheDocument());
      await closePanel(user, 'Acme Again');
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
          ? problem(502, undefined, { params: { step: '2' } })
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
    await closePanel(user, 'Initech');
    await screen.findByText(TABLES_FAILED);
    // The spinner icon can still be leaving, and it adds "loading" to the button's name.
    await user.click(rowOf('Initech').getByRole('button', { name: /Approve/ }));
    await closePanel(user, 'Initech');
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

  it('AC-013.1 shows the running step', async () => {
    serveList(() => [
      seed(SIGNUP_IDS.hooli),
      seed(SIGNUP_IDS.pied),
      { ...seed(SIGNUP_IDS.stuck), currentStep: null },
    ]);
    await open();
    const pied = rowOf('Pied Piper');
    const running = pied.getByText('Step: Tables');
    expect(running.closest('td')).toBe(
      pied.getByText('Being approved by minh.operator@tsolve.io.vn').closest('td'),
    );
    const stark = screen.getByText('Stark Industries').closest('tr') as HTMLElement;
    expect(within(stark).queryByText(/Step:/)).not.toBeInTheDocument();
    expect(stark).not.toHaveTextContent(/undefined|null/);
  });

  it('AC-013.2 reads again while a creation runs', async () => {
    fakeIntervals();
    let currentStep = 0;
    const reads = serveList(() => [{ ...seed(SIGNUP_IDS.pied), currentStep }]);
    const intervalKnown = servePollSeconds(5);
    const { queryClient } = renderApp('/signups', CONSOLE);
    const list = { queryKey: getListSignupsQueryKey() };
    await screen.findByText('Step: Checks', {}, { timeout: 5000 });
    await intervalKnown();

    advance(4_999);
    expect(queryClient.isFetching(list)).toBe(0);
    currentStep = 1;
    advance(1);
    expect(queryClient.isFetching(list)).toBe(1);
    await screen.findByText('Step: Database');
    expect(reads.count).toBe(2);

    const visibility = vi.spyOn(document, 'visibilityState', 'get').mockReturnValue('hidden');
    advance(60_000);
    expect(queryClient.isFetching(list)).toBe(0);
    expect(reads.count).toBe(2);
    visibility.mockRestore();
    advance(5_000);
    expect(queryClient.isFetching(list)).toBe(1);
  });

  it('AC-013.2 reads again while an approve request is open', async () => {
    fakeIntervals();
    let release = () => {};
    const held = new Promise<void>((resolve) => {
      release = resolve;
    });
    let asked = () => {};
    const started = new Promise<void>((resolve) => {
      asked = resolve;
    });
    serveList(() => [seed(SIGNUP_IDS.hooli)]);
    server.use(
      http.post(APPROVE_URL, async () => {
        asked();
        await held;
        return HttpResponse.json({ siteName: 'hooli' });
      }),
    );
    const intervalKnown = servePollSeconds(3);
    const { user, queryClient } = await open();
    const list = { queryKey: getListSignupsQueryKey() };
    await intervalKnown();
    advance(3_000);
    expect(queryClient.isFetching(list)).toBe(0);

    await user.click(rowOf('Hooli').getByRole('button', { name: 'Approve' }));
    await started;
    advance(3_000);
    expect(queryClient.isFetching(list)).toBe(1);
    release();
    await screen.findByText(msg('MSG128', { site_name: 'hooli' }));
  });

  it('AC-013.2 stops reading when none runs', async () => {
    fakeIntervals();
    let running = true;
    const reads = serveList(() => [
      running
        ? seed(SIGNUP_IDS.pied)
        : { ...seed(SIGNUP_IDS.pied), status: 'PENDING_APPROVAL', currentStep: null },
    ]);
    const intervalKnown = servePollSeconds(3);
    const { queryClient } = renderApp('/signups', CONSOLE);
    const list = { queryKey: getListSignupsQueryKey() };
    await screen.findByText(/Being approved by/, {}, { timeout: 5000 });
    await intervalKnown();

    running = false;
    advance(3_000);
    expect(queryClient.isFetching(list)).toBe(1);
    await screen.findByText('Pending approval');
    advance(60_000);
    expect(queryClient.isFetching(list)).toBe(0);
    expect(reads.count).toBe(2);
  });

  it('AC-013.5 opens the result after approve', async () => {
    server.use(
      http.post(
        APPROVE_URL,
        () => problem(409, undefined, { params: { status: 'REJECTED', ...CONFLICT } }),
        { once: true },
      ),
    );
    serveProgress(
      [
        attempt({
          steps: [
            step(0, 'DONE', 0, 0.4),
            step(1, 'DONE', 1, 13),
            step(2, 'DONE', 13, 78),
            step(3, 'DONE', 78, 79),
            step(4, 'DONE', 79, 80),
            step(5, 'DONE', 80, 81),
            step(6, 'DONE', 81, 82),
            step(7, 'DONE', 82, 83),
          ],
        }),
      ],
      'https://hooli.tsolve.io.vn',
    );
    const { user } = await open();
    await user.click(rowOf('Hooli').getByRole('button', { name: 'Approve' }));
    await screen.findByText(/This sign-up was already rejected by/);
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();

    await user.click(rowOf('Hooli').getByRole('button', { name: /Approve/ }));
    const panel = await panelOf('Hooli');
    await waitFor(() => expect(panel).toHaveTextContent(REFERENCE));
    expect(panel).toHaveTextContent('Succeeded');
    expect(panel).toHaveTextContent('15/12/2026');
    const items = STEPS.map((name) => stepOf(panel, name));
    items.forEach((item, index) => {
      expect(item).toHaveTextContent('Done');
      const next = items[index + 1];
      if (next) {
        expect(item.compareDocumentPosition(next)).toBe(Node.DOCUMENT_POSITION_FOLLOWING);
      }
    });
    expect(items[0]).toHaveTextContent('09:00:00');
    expect(items[0]).toHaveTextContent('0.4 s');
    expect(items[1]).toHaveTextContent('09:00:01');
    expect(items[1]).toHaveTextContent('12 s');
    expect(items[2]).toHaveTextContent('09:00:13');
    expect(items[2]).toHaveTextContent('1 min 5 s');
    expect(within(panel).getByRole('link', { name: /hooli/ })).toHaveAttribute(
      'href',
      'https://hooli.tsolve.io.vn',
    );
  });

  it('AC-013.6 edge 6 shows earlier attempts from History', async () => {
    server.use(
      http.get(PROGRESS_URL, ({ params }) =>
        HttpResponse.json<SignupProgress>({
          attempts:
            params.id === SIGNUP_IDS.done
              ? [
                  attempt({ startedAt: at(3600), steps: [step(0, 'DONE', 3600, 3601)] }),
                  failedAt(4, {
                    referenceId: EARLIER_REFERENCE,
                    reasonCode: 'DATABASE_WRITE',
                    cleanupNeeded: true,
                  }),
                ]
              : [],
          siteUrl: null,
          logRetentionDays: 15,
        }),
      ),
    );
    const { user } = await open();
    expect(rowOf('Pied Piper').getByRole('button', { name: 'Progress' })).toBeEnabled();
    expect(rowOf('Pied Piper').getByRole('button', { name: 'Approve' })).toBeDisabled();

    await user.click(screen.getByRole('tab', { name: 'History' }));
    await screen.findByText(/^Approved by lan\.operator/);
    await user.click(rowOf('Vandelay').getByRole('button', { name: 'Progress' }));
    const panel = await panelOf('Vandelay');
    await waitFor(() => expect(panel).toHaveTextContent(EARLIER_REFERENCE));
    const text = panel.textContent ?? '';
    expect(text).toContain(REFERENCE);
    expect(text.indexOf(REFERENCE)).toBeLessThan(text.indexOf(EARLIER_REFERENCE));
    expect(text.indexOf('Succeeded')).toBeGreaterThanOrEqual(0);
    expect(text.indexOf('Succeeded')).toBeLessThan(text.indexOf('Failed'));
    expect(panel).toHaveTextContent('Some parts could not be removed.');
    await closePanel(user, 'Vandelay');

    await user.click(rowOf('Gmail Shop').getByRole('button', { name: 'Progress' }));
    const empty = await panelOf('Gmail Shop');
    expect(await within(empty).findByText('No recorded attempts.')).toBeInTheDocument();
  });

  it.each([
    {
      reasonCode: 'DATABASE_CREATE',
      failedStep: 1,
      sentence: 'The database could not be created.',
      next: 'Ask the operations team to check the database server, then approve again.',
    },
    {
      reasonCode: 'DATABASE_WRITE',
      failedStep: 4,
      sentence: 'The database could not be written.',
      next: 'Ask the operations team to check the database server, then approve again.',
    },
    {
      reasonCode: 'KEYCLOAK_NO_ANSWER',
      failedStep: 5,
      sentence: 'Keycloak did not answer.',
      next: 'Check that Keycloak is running, then approve again.',
    },
    {
      reasonCode: 'UNEXPECTED',
      failedStep: 6,
      sentence: 'Unexpected error.',
      next: 'Approve again. If it fails again, send the reference id to the operations team.',
    },
    {
      reasonCode: 'TIMEOUT',
      failedStep: 3,
      sentence: 'Creation did not finish in time.',
      next: 'Approve again.',
    },
  ] as const)(
    'AC-013.7 shows step, sentence, next action and reference ($reasonCode)',
    async ({ reasonCode, failedStep, sentence, next }) => {
      const timeout = reasonCode === 'TIMEOUT';
      const failed = failedAt(failedStep, { reasonCode });
      if (timeout) failed.steps[failedStep] = step(failedStep, 'RUNNING', failedStep, null);
      server.use(
        http.post(APPROVE_URL, () =>
          problem(502, undefined, { params: { step: String(failedStep) } }),
        ),
      );
      serveProgress([failed]);
      const { user } = await open();
      await user.click(rowOf('Hooli').getByRole('button', { name: 'Approve' }));
      const panel = await panelOf('Hooli');
      await waitFor(() => expect(panel).toHaveTextContent(REFERENCE));
      expect(panel).toHaveTextContent('Failed');
      const item = stepOf(panel, STEPS[failedStep] ?? '');
      expect(item).toHaveTextContent(timeout ? 'Not finished' : 'Failed');
      if (timeout) expect(item).toHaveTextContent('—');
      expect(panel).toHaveTextContent(sentence);
      expect(panel).toHaveTextContent(next);
      expect(panel).not.toHaveTextContent(reasonCode);
      expect(panel).not.toHaveTextContent('@');
    },
  );

  it('AC-013.8 asks for clean-up instead of Nothing was kept', async () => {
    server.use(
      http.post(APPROVE_URL, () =>
        problem(502, undefined, { params: { step: '4', cleanupNeeded: 'true' } }),
      ),
    );
    serveProgress([failedAt(4, { reasonCode: 'DATABASE_WRITE', cleanupNeeded: true })]);
    const { user } = await open();
    await user.click(rowOf('Hooli').getByRole('button', { name: 'Approve' }));
    expect(
      await screen.findByText(`The workspace could not be created (Catalog record). ${CLEAN_UP}`),
    ).toBeInTheDocument();
    const panel = await panelOf('Hooli');
    await waitFor(() => expect(panel).toHaveTextContent(REFERENCE));
    expect(panel).toHaveTextContent('Some parts could not be removed.');
    expect(panel).toHaveTextContent('Ask the operations team to clean up.');
    expect(panel).not.toHaveTextContent(/approve again/i);
    expect(document.body).not.toHaveTextContent('Nothing was kept');
    expect(document.body).not.toHaveTextContent('Try again');
    await closePanel(user, 'Hooli');
    expect(rowOf('Hooli').getByRole('button', { name: /Approve/ })).toBeEnabled();
  });

  it('AC-013.10 keeps Succeeded when the invitation step failed', async () => {
    serveProgress(
      [attempt({ steps: [step(6, 'DONE', 0, 1), step(7, 'FAILED', 1, 2)] })],
      'https://hooli.tsolve.io.vn',
    );
    const { user } = await open();
    await user.click(rowOf('Hooli').getByRole('button', { name: 'Approve' }));
    const panel = await panelOf('Hooli');
    await waitFor(() => expect(panel).toHaveTextContent(REFERENCE));
    expect(panel).toHaveTextContent('Succeeded');
    expect(stepOf(panel, 'Invitation email')).toHaveTextContent('Failed');
    expect(panel).toHaveTextContent('Use Resend invitation on the Workspace.');
    expect(within(panel).getByRole('link', { name: /hooli/ })).toHaveAttribute(
      'href',
      'https://hooli.tsolve.io.vn',
    );
  });

  it('AC-004.6 shows the refusal message of an earlier attempt', async () => {
    const rule = 'The company name must have 1 to 200 characters after trimming.';
    serveProgress([
      failedAt(0, { reasonCode: 'REFUSED', refusedField: 'siteName', refusedCode: 'MSG125' }),
      failedAt(0, {
        referenceId: EARLIER_REFERENCE,
        reasonCode: 'REFUSED',
        refusedField: 'companyName',
        refusedRule: rule,
      }),
    ]);
    const { user } = await open();
    await user.click(rowOf('Acme Again').getByRole('button', { name: 'Progress' }));
    const panel = await panelOf('Acme Again');
    await waitFor(() => expect(panel).toHaveTextContent(EARLIER_REFERENCE));
    expect(panel).toHaveTextContent(msg('MSG125'));
    expect(panel).toHaveTextContent(rule);
    expect(panel.textContent?.split('Reject the Sign-up with the reason.')).toHaveLength(3);
    expect(panel).not.toHaveTextContent(/approve again/i);
  });

  it.each([
    { number: '2', name: 'Tables' },
    { number: '0', name: 'checks before creation' },
    { number: 'unknown', name: 'unknown' },
  ])('AC-004.5 names the failed step ($number)', async ({ number, name }) => {
    server.use(http.post(APPROVE_URL, () => problem(502, undefined, { params: { step: number } })));
    const { user } = await open();
    await user.click(rowOf('Hooli').getByRole('button', { name: 'Approve' }));
    expect(
      await screen.findByText(
        `The workspace could not be created (${name}). Nothing was kept. Try again.`,
      ),
    ).toBeInTheDocument();
    await closePanel(user, 'Hooli');
    expect(rowOf('Hooli').getByRole('button', { name: /Approve/ })).toBeEnabled();
  });

  it('AC-013.13 reads the open panel again until the attempt ends or it is closed', async () => {
    fakeIntervals();
    const reads: Record<string, number> = {};
    let piedSteps = [step(0, 'RUNNING', 0, null)];
    let piedResult: SignupAttempt['result'] = 'RUNNING';
    server.use(
      http.get(PROGRESS_URL, ({ params }) => {
        const id = String(params.id);
        reads[id] = (reads[id] ?? 0) + 1;
        const running = attempt({ result: 'RUNNING', endedAt: null });
        return HttpResponse.json<SignupProgress>({
          attempts: [
            id === SIGNUP_IDS.pied
              ? attempt({ result: piedResult, steps: piedSteps })
              : { ...running, steps: [step(0, 'RUNNING', 0, null)] },
          ],
          siteUrl: null,
          logRetentionDays: 15,
        });
      }),
    );
    const intervalKnown = servePollSeconds(5);
    const { user, queryClient } = await open();
    await intervalKnown();
    const pied = { queryKey: getGetSignupProgressQueryKey(SIGNUP_IDS.pied) };

    await user.click(rowOf('Pied Piper').getByRole('button', { name: 'Progress' }));
    const panel = await panelOf('Pied Piper');
    await within(panel).findByText('Checks');
    advance(4_999);
    expect(queryClient.isFetching(pied)).toBe(0);
    piedSteps = [step(0, 'DONE', 0, 1), step(1, 'RUNNING', 1, null)];
    advance(1);
    expect(queryClient.isFetching(pied)).toBe(1);
    await within(panel).findByText('Database');
    piedSteps = [step(0, 'DONE', 0, 1), step(1, 'DONE', 1, 2)];
    piedResult = 'SUCCEEDED';
    advance(5_000);
    await waitFor(() => expect(panel).toHaveTextContent('Succeeded'));
    advance(60_000);
    expect(queryClient.isFetching(pied)).toBe(0);
    expect(reads[SIGNUP_IDS.pied]).toBe(3);
    await closePanel(user, 'Pied Piper');

    await user.click(rowOf('Stark Industries').getByRole('button', { name: 'Progress' }));
    const stuck = await panelOf('Stark Industries');
    await within(stuck).findByText('Checks');
    await closePanel(user, 'Stark Industries');
    advance(60_000);
    expect(
      queryClient.isFetching({ queryKey: getGetSignupProgressQueryKey(SIGNUP_IDS.stuck) }),
    ).toBe(0);
    expect(reads[SIGNUP_IDS.stuck]).toBe(1);
  });

  it('BUG-836 shows the new attempt when another panel is open as the approve ends', async () => {
    let release = () => {};
    const held = new Promise<void>((resolve) => {
      release = resolve;
    });
    let reference = EARLIER_REFERENCE;
    server.use(
      http.get(PROGRESS_URL, ({ params }) =>
        HttpResponse.json<SignupProgress>({
          attempts: params.id === SIGNUP_IDS.hooli ? [attempt({ referenceId: reference })] : [],
          siteUrl: null,
          logRetentionDays: 15,
        }),
      ),
      http.post(APPROVE_URL, async () => {
        await held;
        return HttpResponse.json({ siteName: 'hooli' });
      }),
    );
    const { user, queryClient } = await open();
    // The app's freshness window, which the test client leaves out: a cached answer is shown as it is.
    queryClient.setDefaultOptions({ queries: { retry: false, staleTime: 30_000 } });
    await user.click(rowOf('Hooli').getByRole('button', { name: 'Progress' }));
    await waitFor(async () => expect(await panelOf('Hooli')).toHaveTextContent(EARLIER_REFERENCE));
    await closePanel(user, 'Hooli');

    await user.click(rowOf('Hooli').getByRole('button', { name: 'Approve' }));
    await user.click(rowOf('Pied Piper').getByRole('button', { name: 'Progress' }));
    await panelOf('Pied Piper');
    reference = REFERENCE;
    release();
    const panel = await panelOf('Hooli');
    await waitFor(() => expect(panel).toHaveTextContent(REFERENCE));
  });

  it('BUG-837 records the attempt of an approve on the mocks', async () => {
    const { user } = await open();
    await user.click(rowOf('Acme Again').getByRole('button', { name: 'Approve' }));
    const failed = await panelOf('Acme Again');
    await waitFor(() => expect(failed).toHaveTextContent('Failed step: Checks'));
    expect(failed).toHaveTextContent(msg('MSG125'));
    await closePanel(user, 'Acme Again');

    await user.click(rowOf('Hooli').getByRole('button', { name: 'Approve' }));
    const panel = await panelOf('Hooli');
    await waitFor(() => expect(panel).toHaveTextContent('Succeeded'));
    expect(stepOf(panel, 'Invitation email')).toHaveTextContent('Done');
    expect(within(panel).getByRole('link', { name: /hooli/ })).toBeInTheDocument();
  });

  it('BUG-839 keeps the table when one poll fails', async () => {
    fakeIntervals();
    serveList(() => [seed(SIGNUP_IDS.pied)]);
    const intervalKnown = servePollSeconds(3);
    const { queryClient } = renderApp('/signups', CONSOLE);
    await screen.findByText(/Being approved by/, {}, { timeout: 5000 });
    await intervalKnown();

    server.use(http.get('*/api/v1/console/signups', () => problem(500)));
    advance(3_000);
    // Not testing-library's waitFor: it polls on the faked intervals, and a kept table never mutates.
    await vi.waitFor(() =>
      expect(
        queryClient.getQueryCache().find({ queryKey: getListSignupsQueryKey(), exact: false })
          ?.state.status,
      ).toBe('error'),
    );
    await act(() => new Promise((resolve) => setTimeout(resolve, 50)));
    expect(screen.getByText('Pied Piper')).toBeInTheDocument();
  });

  it.each([
    { company: 'Pied Piper', word: 'Running' },
    { company: 'Stark Industries', word: 'Not finished' },
    { company: 'Hooli', word: 'Not finished' },
  ])('BUG-840 AC-013.9 reads an unended attempt of $company as $word', async (row) => {
    serveProgress([attempt({ result: 'RUNNING', endedAt: null })]);
    const { user } = await open();
    await user.click(rowOf(row.company).getByRole('button', { name: 'Progress' }));
    const panel = await panelOf(row.company);
    expect(await within(panel).findByRole('heading', { level: 5 })).toHaveTextContent(
      `· ${row.word}`,
    );
  });

  it('AC-013.11 opens logs in a new tab', async () => {
    const url = (ref: string) =>
      `https://grafana.example.test/d/tsolve-provisioning-log?ref=${ref}`;
    serveProgress([
      attempt({
        logUrl: url('attempt'),
        steps: [
          { ...step(0, 'DONE', 0, 1), logUrl: url('checks') },
          { ...step(1, 'DONE', 1, 2), logUrl: url('database') },
        ],
      }),
    ]);
    const { user } = await open();
    await user.click(rowOf('Hooli').getByRole('button', { name: 'Progress' }));
    const panel = await panelOf('Hooli');
    await within(panel).findByText('Checks');

    const links = within(panel).getAllByRole('link', { name: /Open logs/ });
    expect(links).toHaveLength(3);
    links.forEach((link) => {
      expect(link).toHaveAttribute('target', '_blank');
      expect(link.getAttribute('rel')).toContain('noreferrer');
    });
    const checks = stepOf(panel, 'Checks');
    const database = stepOf(panel, 'Database');
    expect(within(checks).getByRole('link', { name: /Open logs/ })).toHaveAttribute(
      'href',
      url('checks'),
    );
    expect(within(database).getByRole('link', { name: /Open logs/ })).toHaveAttribute(
      'href',
      url('database'),
    );
    const outside = links.filter((link) => !checks.contains(link) && !database.contains(link));
    expect(outside).toHaveLength(1);
    expect(outside[0]).toHaveAttribute('href', url('attempt'));
  });

  it('AC-013.12 says how long log lines are kept', async () => {
    const url = 'https://grafana.example.test/d/tsolve-provisioning-log?ref=recent';
    const NO_GRAFANA_REFERENCE = '5d0c7a1e-3333-4000-8000-000000000003';
    const sentence = /Log lines are kept 30 days\./;
    serveProgress(
      [
        attempt({ logUrl: url, steps: [{ ...step(0, 'DONE', 0, 1), logUrl: url }] }),
        attempt({ referenceId: NO_GRAFANA_REFERENCE, steps: [step(0, 'DONE', 0, 1)] }),
        attempt({
          referenceId: EARLIER_REFERENCE,
          logsExpired: true,
          steps: [step(0, 'DONE', 0, 1), step(1, 'DONE', 1, 2)],
        }),
      ],
      null,
      30,
    );
    const { user } = await open();
    await user.click(rowOf('Hooli').getByRole('button', { name: 'Progress' }));
    const panel = await panelOf('Hooli');
    await waitFor(() => expect(panel).toHaveTextContent(EARLIER_REFERENCE));

    const old = attemptOf(panel, EARLIER_REFERENCE);
    expect(within(old).getAllByText(sentence)).toHaveLength(1);
    expect(within(old).queryByRole('link', { name: /Open logs/ })).not.toBeInTheDocument();
    const recent = attemptOf(panel, REFERENCE);
    expect(within(recent).getAllByRole('link', { name: /Open logs/ })).toHaveLength(2);
    expect(within(recent).queryByText(sentence)).not.toBeInTheDocument();
    const without = attemptOf(panel, NO_GRAFANA_REFERENCE);
    expect(within(without).queryByRole('link', { name: /Open logs/ })).not.toBeInTheDocument();
    expect(within(without).queryByText(sentence)).not.toBeInTheDocument();
  });
});

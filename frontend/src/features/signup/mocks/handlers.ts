import { delay, http, HttpResponse, type HttpHandler } from 'msw';
import type {
  SignupAttemptState,
  SignupCodeCheck,
  SignupCodeRequest,
  SignupCodeSent,
  SignupEmailCheck,
  SignupReceived,
  SignupSiteNameCheck,
  SignupSubmit,
  SignupVerified,
} from '@/shared/api';
import { MOCK_DELAY_MS, problem } from '@/shared/api/mocks';

/** The code every mock email gets. */
export const MOCK_CODE = '123456';
const FREE_MAIL = [
  'gmail.com',
  'yahoo.com',
  'outlook.com',
  'hotmail.com',
  'live.com',
  'icloud.com',
];
/** Domains whose MX is not Google (AC-001.14), e.g. a company on Microsoft 365. */
const NOT_GOOGLE = ['fpt.com'];
/** A domain that already has a Workspace (AC-001.12). */
const EXISTING = { domain: 'acme.com', site: 'https://acme.tsolve.io.vn' };
const TAKEN = ['acme', 'globex'];
const RESERVED = ['admin', 'login', 'api', 'www', 'grafana', 'staging'];
const SITE_RULE = /^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?$/;
const MAX_TRIES = 5;

type Attempt = { email: string; tries: number; verified: boolean };
let attempts = new Map<string, Attempt>();
let counter = 0;

const domainOf = (email: string) => email.split('@')[1] ?? '';
const tokenFor = (attemptId: string) => `token-${attemptId}`;
const mask = (email: string) => `${email[0] ?? ''}***@${domainOf(email)}`;

/** The token answer of a verified attempt: a token, or the existing Workspace of its domain. */
function verified(attemptId: string, attempt: Attempt): SignupVerified {
  const existing = domainOf(attempt.email) === EXISTING.domain;
  return {
    verificationToken: existing ? null : tokenFor(attemptId),
    existingWorkspaceSite: existing ? EXISTING.site : null,
  };
}

function attemptOfToken(request: Request): Attempt | undefined {
  const token = request.headers.get('X-Signup-Token') ?? '';
  return attempts.get(token.replace(/^token-/, ''));
}

/**
 * MSW mock handlers of the "signup" feature (guideline 10 §5): the sign-up API on the base domain with the rules of
 * platform-console STORY-001 and STORY-002.
 */
export const handlers: HttpHandler[] = [
  http.get('*/api/v1/signups/email-checks', async ({ request }) => {
    await delay(MOCK_DELAY_MS);
    const domain = domainOf(new URL(request.url).searchParams.get('email') ?? '');
    return HttpResponse.json<SignupEmailCheck>({
      freeMail: FREE_MAIL.includes(domain),
      mxNotGoogle: NOT_GOOGLE.includes(domain),
    });
  }),
  http.post('*/api/v1/signups/codes', async ({ request }) => {
    await delay(MOCK_DELAY_MS);
    const email = ((await request.json()) as SignupCodeRequest).email.trim().toLowerCase();
    if (FREE_MAIL.includes(domainOf(email))) {
      return problem(422, undefined, { params: { reason: 'FREE_MAIL' } });
    }
    counter += 1;
    const attemptId = `attempt-${counter}`;
    attempts.set(attemptId, { email, tries: 0, verified: false });
    return HttpResponse.json<SignupCodeSent>(
      { attemptId, maskedEmail: mask(email) },
      { status: 202 },
    );
  }),
  http.post('*/api/v1/signups/codes/verify', async ({ request }) => {
    await delay(MOCK_DELAY_MS);
    const { attemptId, code } = (await request.json()) as SignupCodeCheck;
    const attempt = attempts.get(attemptId);
    if (!attempt) return problem(422, undefined, { params: { reason: 'EXPIRED' } });
    if (attempt.tries >= MAX_TRIES)
      return problem(422, undefined, { params: { reason: 'LOCKED' } });
    if (code !== MOCK_CODE) {
      attempt.tries += 1;
      return attempt.tries >= MAX_TRIES
        ? problem(422, undefined, { params: { reason: 'LOCKED' } })
        : problem(422, undefined, {
            params: { reason: 'WRONG_CODE', triesLeft: MAX_TRIES - attempt.tries },
          });
    }
    attempt.verified = true;
    return HttpResponse.json<SignupVerified>(verified(attemptId, attempt));
  }),
  http.get<{ attemptId: string }>('*/api/v1/signups/attempts/:attemptId', ({ params }) => {
    const attempt = attempts.get(params.attemptId);
    if (!attempt?.verified) {
      return HttpResponse.json<SignupAttemptState>({
        verified: false,
        verificationToken: null,
        existingWorkspaceSite: null,
      });
    }
    return HttpResponse.json<SignupAttemptState>({
      verified: true,
      ...verified(params.attemptId, attempt),
    });
  }),
  http.get<{ siteName: string }>(
    '*/api/v1/signups/site-names/:siteName',
    async ({ params, request }) => {
      await delay(MOCK_DELAY_MS);
      if (!attemptOfToken(request))
        return problem(401, undefined, { params: { reason: 'VERIFY_AGAIN' } });
      const name = params.siteName;
      const refused = (code: SignupSiteNameCheck['code'], suggestions: string[] = []) =>
        HttpResponse.json<SignupSiteNameCheck>({ available: false, code, suggestions });
      if (!SITE_RULE.test(name)) return refused('MSG126');
      if (RESERVED.includes(name)) return refused('MSG139');
      if (TAKEN.includes(name)) {
        return refused('MSG125', [`${name}-vn`, `${name}2026`, name.replace(/-/g, '')]);
      }
      return HttpResponse.json<SignupSiteNameCheck>({
        available: true,
        code: null,
        suggestions: [],
      });
    },
  ),
  http.post('*/api/v1/signups', async ({ request }) => {
    await delay(MOCK_DELAY_MS);
    const attempt = attemptOfToken(request);
    if (!attempt) return problem(401, undefined, { params: { reason: 'VERIFY_AGAIN' } });
    const { siteName } = (await request.json()) as SignupSubmit;
    if (TAKEN.includes(siteName)) {
      return problem(409, 'MSG125', { fieldErrors: [{ field: 'siteName', code: 'MSG125' }] });
    }
    return HttpResponse.json<SignupReceived>({ email: attempt.email }, { status: 201 });
  }),
];

/** Restores this feature's mock data to its starting state — called after every test (src/test/setup.ts). */
export function resetMockData(): void {
  attempts = new Map();
  counter = 0;
}

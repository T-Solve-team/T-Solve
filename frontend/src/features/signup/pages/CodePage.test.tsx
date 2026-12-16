import { act, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http } from 'msw';
import { server } from '@/mocks/server';
import { requestSignupCode, verifySignupCode } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';
import { MOCK_CODE } from '../mocks/handlers';
import { TEXTS } from '../lib/texts';

const BASE = { host: 'tsolve.io.vn', role: null } as const;

/** A code sent to `email` in this tab, as the email step leaves it. */
async function codeStep(email = 'lan@globex.com') {
  const sent = await requestSignupCode({ email });
  sessionStorage.setItem('signup.email', email);
  sessionStorage.setItem('signup.attempt', JSON.stringify(sent));
  const view = renderApp('/signup/code', BASE);
  await screen.findByText(TEXTS.codeSent(sent.maskedEmail), {}, { timeout: 5000 });
  return { user: userEvent.setup(), sent, ...view };
}

async function enter(user: ReturnType<typeof userEvent.setup>, code: string) {
  await user.click(screen.getByRole('textbox', { name: 'OTP Input 1' }));
  await user.paste(code);
}

describe('CodePage', () => {
  beforeEach(() => sessionStorage.clear());

  it('AC-001.6 AC-001.13 verifies by itself once six digits are pasted and opens the company step', async () => {
    const { user, router } = await codeStep();
    await enter(user, MOCK_CODE);
    await waitFor(() => expect(router.state.location.pathname).toBe('/signup/company'));
  });

  it('AC-001.7 AC-001.8 shows the tries left, locks at the fifth wrong code, and MSG06 for another failure', async () => {
    const { user } = await codeStep();
    for (const left of [4, 3, 2, 1]) {
      await enter(user, '000000');
      expect(
        await screen.findByText(`The code is not correct. ${left} tries left.`),
      ).toBeInTheDocument();
    }
    await enter(user, '000000');
    expect(
      await screen.findByText('Too many wrong codes. Request a new code.'),
    ).toBeInTheDocument();
    server.use(http.post('*/api/v1/signups/codes/verify', () => problem(500, 'MSG06')));
    await enter(user, MOCK_CODE);
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
  });

  it('AC-001.11 AC-001.12 moves on when the email is verified on another device, and stops at an existing Workspace', async () => {
    const first = await codeStep();
    await verifySignupCode({ attemptId: first.sent.attemptId, code: MOCK_CODE });
    await waitFor(() => expect(first.router.state.location.pathname).toBe('/signup/company'), {
      timeout: 5000,
    });
    first.unmount();

    const { user } = await codeStep('an@acme.com');
    await enter(user, MOCK_CODE);
    expect(
      await screen.findByText(TEXTS.existing('https://acme.tsolve.io.vn')),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Open Workspace' })).toHaveAttribute(
      'href',
      'https://acme.tsolve.io.vn',
    );
  });

  it('AC-001.13 AC-001.5 resends a code after 60 seconds and shows the wait on 429', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    try {
      const { user } = await codeStep();
      expect(screen.getByRole('button', { name: /Resend code in \d+ s/ })).toBeDisabled();
      await act(async () => {
        await vi.advanceTimersByTimeAsync(60_000);
      });
      await user.click(screen.getByRole('button', { name: 'Resend code' }));
      expect(await screen.findByRole('button', { name: /Resend code in \d+ s/ })).toBeDisabled();
      server.use(
        http.post('*/api/v1/signups/codes', () =>
          problem(429, undefined, { params: { retryAfterSeconds: 30 } }),
        ),
      );
      await act(async () => {
        await vi.advanceTimersByTimeAsync(60_000);
      });
      await user.click(screen.getByRole('button', { name: 'Resend code' }));
      expect(await screen.findByText(TEXTS.tooMany(30))).toBeInTheDocument();
    } finally {
      vi.useRealTimers();
    }
  });

  it('AC-001.11 opens the email step when this tab has no code to wait for', async () => {
    const { router } = renderApp('/signup/code', BASE);
    await waitFor(() => expect(router.state.location.pathname).toBe('/signup'), { timeout: 5000 });
  });
});

/** A Verify link that cannot be used (AC-001.10): why, and the way on. */
import { Alert, Button, Flex } from 'antd';
import { useNavigate, useSearchParams } from 'react-router';
import { useRequestSignupCode } from '@/shared/api';
import { signupSession } from '../lib/signupSession';
import { REASONS, retryAfter, TEXTS } from '../lib/texts';

export function LinkPage() {
  const [params] = useSearchParams();
  const navigate = useNavigate();
  const reason = (params.get('reason') ?? 'unknown').toUpperCase();
  const masked = params.get('email') ?? '';
  const request = useRequestSignupCode({ mutation: { meta: { handlesOwnErrors: true } } });
  const text = REASONS[reason] ?? TEXTS.linkInvalid;

  /** "Send a new code" from this tab's email, or back to the email step on another device. */
  function sendNew() {
    const email = signupSession.email();
    if (!email) {
      void navigate('/signup');
      return;
    }
    request.mutate(
      { data: { email } },
      {
        onSuccess: (sent) => {
          signupSession.setAttempt(sent);
          void navigate('/signup/code');
        },
        onError: (error) =>
          void navigate('/signup', { state: { notice: TEXTS.tooMany(retryAfter(error)) } }),
      },
    );
  }

  const action =
    reason === 'USED' && signupSession.token() ? (
      <Button type="primary" onClick={() => void navigate('/signup/company')}>
        Continue sign-up
      </Button>
    ) : reason in REASONS ? (
      <Button type="primary" loading={request.isPending} onClick={sendNew}>
        {masked ? `Send a new code to ${masked}` : 'Send a new code'}
      </Button>
    ) : (
      <Button type="primary" onClick={() => void navigate('/signup')}>
        Start sign-up
      </Button>
    );

  return (
    <Flex vertical gap="middle" align="start">
      <Alert type="warning" showIcon title={text} />
      {action}
    </Flex>
  );
}

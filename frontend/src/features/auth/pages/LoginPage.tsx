/** 1.1.1 Login — SRS III.1.1.1 */
import { Button } from 'antd';
import { useEffect, useRef, useState } from 'react';
import { useSearchParams } from 'react-router';
import { startSignIn, useSignInMessage } from '@/shared/auth';
import { msg } from '@/shared/messages';
import { SignInPage } from '@/shared/ui';

export function LoginPage() {
  const [searchParams] = useSearchParams();
  const message = useSignInMessage();
  const [pending, setPending] = useState(false);
  const started = useRef(false);

  // Back from Google can restore this page from the back/forward cache: the button must work again.
  useEffect(() => {
    function handlePageShow(event: PageTransitionEvent) {
      if (!event.persisted) return;
      started.current = false;
      setPending(false);
    }
    window.addEventListener('pageshow', handlePageShow);
    return () => window.removeEventListener('pageshow', handlePageShow);
  }, []);

  function handleSignIn() {
    // A second click while the page is loading must not start a second sign-in (edge 40).
    if (started.current) return;
    started.current = true;
    setPending(true);
    startSignIn(searchParams.get('returnTo') ?? undefined);
  }

  return (
    <SignInPage
      product="T-Solve"
      title="Sign in to T-Solve"
      error={message ? msg(message.code, message.params) : undefined}
    >
      <Button
        type="primary"
        size="large"
        block
        loading={pending}
        aria-busy={pending}
        onClick={handleSignIn}
      >
        Sign in with Google
      </Button>
    </SignInPage>
  );
}

export default LoginPage;

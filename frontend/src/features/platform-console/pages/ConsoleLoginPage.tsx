/** Sign-in page of the Platform Console on `admin.` — platform-console AC-011.7. */
import { Button, Card, Flex, Typography } from 'antd';
import { useEffect, useState } from 'react';
import { useSearchParams } from 'react-router';
import { isSameSitePath, startSignIn } from '@/shared/auth';
import { env } from '@/shared/config/env';
import { navigateTo } from '@/shared/lib';
import { msg } from '@/shared/messages';
import { useConsoleSignInGuard } from '../hooks/useConsoleSignInGuard';
import styles from './ConsoleLoginPage.module.css';

/** The codes the Operator sign-in sends back (identity AC-001.30, AC-001.31). Any other value shows nothing. */
const ERROR_CODES = ['MSG06', 'MSG135'] as const;

export function ConsoleLoginPage() {
  useConsoleSignInGuard();
  const [searchParams] = useSearchParams();
  const [pending, setPending] = useState(false);
  const error = ERROR_CODES.find((code) => code === searchParams.get('error'));

  // Back from Google can restore this page from the back/forward cache: the button must work again.
  useEffect(() => {
    const handlePageShow = (event: PageTransitionEvent) => {
      if (event.persisted) setPending(false);
    };
    window.addEventListener('pageshow', handlePageShow);
    return () => window.removeEventListener('pageshow', handlePageShow);
  }, []);

  function handleSignIn() {
    const returnTo = searchParams.get('returnTo') ?? '/';
    setPending(true);
    // The dev-only sign-in page picks a Workspace user; the mocked Console needs no session.
    if (import.meta.env.DEV && env.apiMocking) {
      navigateTo(isSameSitePath(returnTo) ? returnTo : '/');
      return;
    }
    startSignIn(returnTo);
  }

  return (
    <Flex justify="center" align="center" className={styles.page}>
      <Card className={styles.card}>
        <Flex vertical align="center" gap="middle">
          <Typography.Title level={1} className={styles.title}>
            Sign in to T-Solve Console
          </Typography.Title>
          <div aria-live="polite" className={styles.message}>
            {error && <Typography.Text type="danger">{msg(error)}</Typography.Text>}
          </div>
          <Button type="primary" size="large" block loading={pending} onClick={handleSignIn}>
            Sign in with Google
          </Button>
        </Flex>
      </Card>
    </Flex>
  );
}

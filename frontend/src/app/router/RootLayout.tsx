import { lazy, Suspense, useEffect } from 'react';
import { Outlet } from 'react-router';
import { useSiteStatus } from '@/shared/api';
import { usePageTitle } from '@/shared/routing';
import { SiteUnavailablePage } from '../pages/SiteUnavailablePage';

// Dev builds in mock mode only (with a real backend the session cookie decides who you are).
// `import.meta.env.…` must be written literally here: Vite replaces it with `false` in production builds
// and drops the switcher's code entirely.
const DevUserSwitcher =
  import.meta.env.DEV && import.meta.env.VITE_API_MOCKING === 'true'
    ? lazy(() => import('../dev/DevUserSwitcher').then((m) => ({ default: m.DevUserSwitcher })))
    : null;

type RootLayoutProps = {
  /**
   * The dev user switcher picks a Workspace user and role. The Platform Console (`admin.`) is used by the T-Solve
   * team, who are no Workspace's users, so its tree turns the switcher off.
   */
  showDevUser?: boolean;
};

export function RootLayout({ showDevUser = true }: RootLayoutProps) {
  const title = usePageTitle();
  const { site } = useSiteStatus();

  // Browser tab: "<screen name> · T-Solve" (syncs with the document, an external system — guideline 05 C7).
  useEffect(() => {
    document.title = title ? `${title} · T-Solve` : 'T-Solve';
  }, [title]);

  return (
    <>
      {/* An unknown site or a Suspended Workspace replaces every screen, Login included (STORY-011). */}
      {site === 'ok' ? <Outlet /> : <SiteUnavailablePage site={site} />}
      {DevUserSwitcher && showDevUser && (
        <Suspense fallback={null}>
          <DevUserSwitcher />
        </Suspense>
      )}
    </>
  );
}

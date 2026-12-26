import { useQueryClient } from '@tanstack/react-query';
import { useEffect } from 'react';
import { useLocation, useNavigate } from 'react-router';
import { isApiError } from '@/shared/api';

/**
 * Sends the Operator to the Console's sign-in page when any request answers 401 (AC-011.8): no session, an ended
 * one, or an email that left the allow-list (MSG135). The Console has no `/me`, so its own requests tell.
 */
export function useConsoleSignInGuard(): void {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const { pathname, search } = useLocation();

  useEffect(() => {
    // Share the redirect across concurrent requests, including a late MSG135 after Login mounts.
    const onLogin = pathname === '/login';
    const params = onLogin
      ? new URLSearchParams(search)
      : new URLSearchParams({ returnTo: `${pathname}${search}` });
    const handle = (error: unknown) => {
      if (!isApiError(error) || error.status !== 401) return;
      if (params.get('error') === 'MSG135') return;
      if (onLogin && (!params.has('returnTo') || error.code !== 'MSG135')) return;
      if (error.code === 'MSG135') params.set('error', 'MSG135');
      void navigate(`/login?${params.toString()}`, { replace: true });
    };
    const stopQueries = queryClient.getQueryCache().subscribe((event) => {
      if (event.type === 'updated' && event.action.type === 'error') handle(event.action.error);
    });
    const stopMutations = queryClient.getMutationCache().subscribe((event) => {
      if (event.type === 'updated' && event.action.type === 'error') handle(event.action.error);
    });
    return () => {
      stopQueries();
      stopMutations();
    };
  }, [queryClient, navigate, pathname, search]);
}

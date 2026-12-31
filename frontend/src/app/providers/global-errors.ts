import type { QueryClient } from '@tanstack/react-query';
import { createQueryClient, getSiteStatus, type ApiError, type SiteStatus } from '@/shared/api';
import { resetSession, SESSION_QUERY_KEY } from '@/shared/auth';
import { dismissAcknowledgement, showAcknowledgement, showMessage } from '@/shared/messages';

/**
 * What the app does when a request fails and the screen does not handle it (guideline 06 §6):
 * - 401 with MSG123 (the cookie belongs to another Workspace site) → the session ends as at logout, no dialog;
 *   the route guard sends the user to `/login?error=MSG123`. It closes any MSG07 or MSG10 dialog.
 * - other 401s while signed in → one acknowledgement. MSG10 (deactivated Account) takes priority over MSG07
 *   (expired session) in either arrival order. After OK the cache is dropped and the guard goes to Login with returnTo.
 * - MSG119 / MSG120 (unknown site, Suspended Workspace) → no toast and no dialog: `http()` already switched the
 *   app to the site page; here the cache is dropped, once however many requests answer it. Also when the request
 *   is a mutation with `handlesOwnErrors`: `createQueryClient` sends these two codes to `onSiteUnavailable` before
 *   it looks at `handlesOwnErrors`, and `showMessage` never shows them.
 * - a mutation fails → toast with the error's MSG code (MSG08 for 403, MSG06 for 5xx / network),
 *   unless the mutation set `meta: { handlesOwnErrors: true }`.
 * - a query fails → nothing here: the screen shows ErrorState in place (never two messages for one error).
 */
let sessionDialog: 'MSG07' | 'MSG10' | null = null;

/** The site status each client was last reset for: a status object changes only when the status does. */
const resetFor = new WeakMap<QueryClient, SiteStatus>();

/** Ends the session once per site status, whichever request noticed it first. */
async function endSessionOnce(client: QueryClient): Promise<void> {
  const status = getSiteStatus();
  if (resetFor.get(client) === status) return;
  resetFor.set(client, status);
  await resetSession(client, { signedOut: true });
}

async function handleUnauthorized(error: ApiError, client: QueryClient): Promise<void> {
  if (getSiteStatus().foreignSession) {
    await endSessionOnce(client);
    return;
  }
  // Not signed in at all: the route guards already send the user to Login; nothing has "expired".
  if (!client.getQueryData(SESSION_QUERY_KEY)) return;

  const code = error.code === 'MSG10' ? 'MSG10' : 'MSG07';
  if (sessionDialog === code || sessionDialog === 'MSG10') return;
  if (sessionDialog === 'MSG07') dismissAcknowledgement('MSG07');

  sessionDialog = code;
  try {
    await showAcknowledgement(code);
    // Dismissal also resolves the promise. A replacement owns the reset, and logout or MSG123 already signed out.
    if (sessionDialog === code && client.getQueryData(SESSION_QUERY_KEY)) {
      await resetSession(client, { signedOut: true });
    }
  } finally {
    if (sessionDialog === code) sessionDialog = null;
  }
}

function handleMutationError(error: ApiError): void {
  showMessage(error.code, error.params);
}

/** The app's QueryClient: shared/api defaults plus the global error behaviour above. */
export function createAppQueryClient(): QueryClient {
  return createQueryClient({
    onUnauthorized: (error, client) => void handleUnauthorized(error, client),
    onSiteUnavailable: (client) => void endSessionOnce(client),
    onMutationError: handleMutationError,
  });
}

import { useEffect, useRef } from 'react';
import { useBlocker, type Location } from 'react-router';
import { paths } from '@/shared/routing';
import { ConfirmDialog } from '../ConfirmDialog';

type UnsavedChangesGuardProps = {
  /** Asked at the moment of leaving, so the form need not re-render on every key. */
  hasChanges: () => boolean;
  /** A move that loses the text although the path stays, such as opening another Draft in the same form. */
  replacesForm?: (current: Location, next: Location) => boolean;
};

/**
 * Asks before the user leaves a form with text that is not saved: inside the app with MSG_NEW_LEAVE_1, and with the
 * browser's own question when the tab is closed or reloaded. A move to Login (session ended) is never held up.
 */
export function UnsavedChangesGuard({ hasChanges, replacesForm }: UnsavedChangesGuardProps) {
  const latest = useRef(hasChanges);
  useEffect(() => {
    latest.current = hasChanges;
  });
  const blocker = useBlocker(
    ({ currentLocation, nextLocation }) =>
      (currentLocation.pathname !== nextLocation.pathname ||
        replacesForm?.(currentLocation, nextLocation) === true) &&
      nextLocation.pathname !== paths.login &&
      hasChanges(),
  );

  useEffect(() => {
    function handleBeforeUnload(event: BeforeUnloadEvent) {
      if (latest.current()) event.preventDefault();
    }
    window.addEventListener('beforeunload', handleBeforeUnload);
    return () => window.removeEventListener('beforeunload', handleBeforeUnload);
  }, []);

  return (
    <ConfirmDialog
      isOpen={blocker.state === 'blocked'}
      code="MSG_NEW_LEAVE_1"
      okText="Leave"
      isDanger
      onConfirm={() => blocker.proceed?.()}
      onCancel={() => blocker.reset?.()}
    />
  );
}

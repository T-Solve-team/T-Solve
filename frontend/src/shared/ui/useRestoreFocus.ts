import { useLayoutEffect } from 'react';

/**
 * Screens mount a popup only while it is open and drop it on close, so antd never gets to give the focus back
 * (BUG-800). Remembers what had it when the popup opened and returns it once the popup is gone.
 */
export function useRestoreFocus(isOpen: boolean) {
  useLayoutEffect(() => {
    if (!isOpen) return;
    const opener = document.activeElement;
    return () => {
      // Later: the popup's focus trap is gone then. Only when the focus was really lost.
      setTimeout(() => {
        if (document.activeElement === document.body && opener instanceof HTMLElement) {
          opener.focus();
        }
      });
    };
  }, [isOpen]);
}

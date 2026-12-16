import { useEffect, useState } from 'react';

/** `value` once it has not changed for `delayMs` (AC-002.2: check the site name 300 ms after the last key). */
export function useDebounced<T>(value: T, delayMs: number): T {
  const [settled, setSettled] = useState(value);
  useEffect(() => {
    const timer = setTimeout(() => setSettled(value), delayMs);
    return () => clearTimeout(timer);
  }, [value, delayMs]);
  return settled;
}

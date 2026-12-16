import { useEffect, useState } from 'react';

/** Seconds left of a countdown that starts when the component mounts; 0 once it has run out. */
export function useCountdown(seconds: number): number {
  const [left, setLeft] = useState(seconds);
  useEffect(() => {
    const timer = setInterval(() => setLeft((value) => Math.max(0, value - 1)), 1000);
    return () => clearInterval(timer);
  }, []);
  return left;
}

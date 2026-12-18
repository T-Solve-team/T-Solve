/**
 * Typed access to the VITE_* variables (see .env.example). Read env only through this module.
 * There is no API base URL: requests go to the page's own origin (AC-011.2).
 * `apiMocking` and `isDev` are read when used, not when this file loads, so a test can stub the variable.
 */
export const env = {
  get apiMocking(): boolean {
    return import.meta.env.VITE_API_MOCKING === 'true';
  },
  get isDev(): boolean {
    return import.meta.env.DEV;
  },
  /** The bare base domain, whose pages are the company sign-up (platform-console AC-011.3); lower case. */
  get baseDomain(): string {
    return (import.meta.env.VITE_BASE_DOMAIN ?? 'tsolve.io.vn').toLowerCase();
  },
};

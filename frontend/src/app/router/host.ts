import { env } from '@/shared/config/env';

function normalise(hostname: string): string {
  return hostname.toLowerCase().replace(/\.$/, '');
}

/** True when the app is opened on the bare base domain (`VITE_BASE_DOMAIN`): the sign-up pages (AC-011.3). */
export function isBaseDomainHost(hostname: string, baseDomain = env.baseDomain): boolean {
  return normalise(hostname) === baseDomain;
}

/**
 * True when the app is opened on the Platform Console host: the first label of the hostname is `admin`
 * (`admin.tsolve.io.vn`, `admin.localhost`, a bare `admin`). Compared lower-cased, one trailing dot ignored.
 */
export function isPlatformConsoleHost(hostname: string): boolean {
  return normalise(hostname).split('.')[0] === 'admin';
}

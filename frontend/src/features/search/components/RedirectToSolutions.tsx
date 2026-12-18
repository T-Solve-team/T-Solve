import { Navigate, useSearchParams } from 'react-router';
import { paths } from '@/shared/routing';

const KNOWN_PARAMS = [
  'q',
  'projectId',
  'departmentId',
  'status',
  'scope',
  'source',
  'mine',
  'page',
  'sort',
] as const;

/** Redirects legacy /tickets and /search URLs to /solutions, keeping only known params (AC-001.18). */
export function RedirectToSolutions() {
  const [searchParams] = useSearchParams();
  const kept = new URLSearchParams();
  for (const name of KNOWN_PARAMS) {
    const value = searchParams.get(name);
    if (value !== null) kept.set(name, value);
  }
  const search = kept.toString();
  return <Navigate to={search ? `${paths.solutions}?${search}` : paths.solutions} replace />;
}

export default RedirectToSolutions;

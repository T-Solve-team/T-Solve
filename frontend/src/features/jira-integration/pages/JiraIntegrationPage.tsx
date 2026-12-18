/** 3.1 Jira Integration — SRS III.3.1 */
import { useSession } from '@/shared/auth';
import { MyProjectsTable } from '../components/MyProjectsTable';
import { SiteProjectsTable } from '../components/SiteProjectsTable';

/**
 * Same route for Admin and Project Manager (design W10, AC-017.4): an Admin (including an Admin who
 * is also a Project Manager) sees every project of the Jira site; a Project Manager who is not an
 * Admin sees My Projects.
 */
export function JiraIntegrationPage() {
  const { hasRole } = useSession();
  return hasRole('ADMIN') ? <SiteProjectsTable /> : <MyProjectsTable />;
}

export default JiraIntegrationPage;

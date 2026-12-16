/** 3.1 Jira Integration — SRS III.3.1 */
import { DepartmentProjects } from '../components/DepartmentProjects';

/**
 * The route lets only a Project Manager in (fe-foundation AC-005.1, KAN-491): an Admin without that role gets the
 * not-allowed page before this screen mounts, so the Projects query never runs for them (AC-008.9).
 */
export function JiraIntegrationPage() {
  return <DepartmentProjects />;
}

export default JiraIntegrationPage;

/** 9.1 Knowledge Dashboard — SRS III.9.1 */
import { Flex } from 'antd';
import { useSession } from '@/shared/auth';
import { ErrorState, LoadingState } from '@/shared/ui';
import { useKnowledgeDashboard } from '../hooks/useKnowledgeDashboard';
import { CoverageSection } from '../components/CoverageSection';
import { DashboardFigures } from '../components/DashboardFigures';
import { DashboardFilters } from '../components/DashboardFilters';
import { FeedbackSection } from '../components/FeedbackSection';
import { OutcomesSection } from '../components/OutcomesSection';
import { useDashboardFilters } from '../hooks/useDashboardFilters';

export function KnowledgeDashboardPage() {
  const { session, hasRole } = useSession();
  const filters = useDashboardFilters();
  const isAdmin = hasRole('ADMIN');
  const own = isAdmin ? undefined : session?.department?.departmentId;
  const dashboard = useKnowledgeDashboard(
    { ...filters.params, departmentId: own ?? filters.departmentId },
    filters.isRangeValid && session !== null,
  );
  // AC-005.4: one Department in the response leaves a Project Manager nothing to choose.
  const available = dashboard.data?.options.departments;
  const only = !isAdmin && available?.length === 1 ? available[0]?.departmentId : undefined;
  const fixed = own ?? only;
  const departmentId = fixed ?? filters.departmentId;
  const projectScope = departmentId ? 'Department' : isAdmin ? 'Workspace' : 'Departments';

  return (
    <Flex vertical gap="large">
      <DashboardFilters
        filters={filters}
        options={dashboard.data?.options}
        canChooseDepartment={!fixed}
        departmentId={departmentId}
      />
      {filters.isRangeValid &&
        (dashboard.isFetching || dashboard.isPending ? (
          <LoadingState />
        ) : dashboard.isError ? (
          <ErrorState error={dashboard.error} onRetry={() => void dashboard.refetch()} />
        ) : (
          dashboard.data && (
            <Flex vertical gap="middle">
              <DashboardFigures
                issueAssist={dashboard.data.issueAssist}
                chatbot={dashboard.data.chatbot}
                freshness={dashboard.data.freshness}
                outcomes={dashboard.data.outcomes}
                knowledgeGaps={dashboard.data.knowledgeGaps}
                projectScope={filters.projectId ? projectScope : undefined}
              />
              <OutcomesSection outcomes={dashboard.data.outcomes} />
              <CoverageSection coverage={dashboard.data.coverage} />
              <FeedbackSection
                feedback={dashboard.data.feedback}
                canOpenTickets={hasRole('PROJECT_MANAGER')}
              />
            </Flex>
          )
        ))}
    </Flex>
  );
}

export default KnowledgeDashboardPage;

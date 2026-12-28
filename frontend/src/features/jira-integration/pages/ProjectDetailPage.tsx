/** 3.2 Project Detail — SRS III.3.2 (STORY-001, STORY-018..021) */
import { Flex, Tabs } from 'antd';
import { useParams, useSearchParams } from 'react-router';
import { ApiError, useGetProject, useListProjectMembers } from '@/shared/api';
import { ErrorState, LoadingState } from '@/shared/ui';
import { MembersTable } from '../components/MembersTable';
import { ProjectHeader } from '../components/ProjectHeader';
import { ProjectSettingsTab } from '../components/ProjectSettingsTab';
import styles from './ProjectDetailPage.module.css';

/** AC-001.6: 403 → MSG08, 404 → MSG04, anything else → MSG06. */
function screenError(error: ApiError): ApiError {
  const code = error.status === 403 ? 'MSG08' : error.status === 404 ? 'MSG04' : 'MSG06';
  return new ApiError({ status: error.status, code });
}

export function ProjectDetailPage() {
  const { projectId = '' } = useParams();
  const [searchParams, setSearchParams] = useSearchParams();
  const project = useGetProject(projectId);
  const members = useListProjectMembers(projectId);
  const activeTab = searchParams.get('tab') === 'settings' ? 'settings' : 'members';

  const error = project.error ?? members.error;
  if (error) {
    return (
      <ErrorState
        error={screenError(error)}
        onRetry={() => {
          void project.refetch();
          void members.refetch();
        }}
      />
    );
  }
  if (!project.data || !members.data) return <LoadingState />;

  return (
    <Flex vertical gap="middle">
      <ProjectHeader project={project.data} />
      <Tabs
        type="card"
        classNames={{ header: styles.header, body: styles.body }}
        activeKey={activeTab}
        onChange={(key) => setSearchParams({ tab: key }, { replace: true })}
        items={[
          {
            key: 'members',
            label: 'Members',
            children: <MembersTable project={project.data} members={members.data} />,
          },
          {
            key: 'settings',
            label: 'Settings',
            children: (
              <ProjectSettingsTab
                projectId={projectId}
                isRemoved={project.data.status === 'REMOVED'}
                members={members.data}
              />
            ),
          },
        ]}
      />
    </Flex>
  );
}

export default ProjectDetailPage;

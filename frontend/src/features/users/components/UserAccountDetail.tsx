import { Descriptions, Flex, Typography } from 'antd';
import { Link } from 'react-router';
import { formatDateTime } from '@/shared/lib';
import { UserAccountSource } from '@/shared/api';
import { msg } from '@/shared/messages';
import { paths } from '@/shared/routing';
import { ErrorState, LoadingState, SectionCard, StatusTag } from '@/shared/ui';
import { useUserDetail } from '../hooks/useUserDetail';
import { UserStatusActions } from './UserStatusActions';
import { FromJiraLabel } from './FromJiraLabel';
import { UserMarks } from './UserMarks';
import { UserRolesForm } from './UserRolesForm';

type UserAccountDetailProps = { userId: string };

export function UserAccountDetail({ userId }: UserAccountDetailProps) {
  const detail = useUserDetail(userId);
  if (detail.isPending) return <LoadingState />;
  if (detail.isError)
    return <ErrorState error={detail.error} onRetry={() => void detail.refetch()} />;
  const user = detail.data;
  const isJira = user.source === UserAccountSource.JIRA;
  return (
    <Flex vertical gap="middle">
      <Flex justify="space-between" align="center" wrap>
        <Link to={paths.userList}>Back to User List</Link>
        <UserStatusActions user={user} />
      </Flex>
      <SectionCard title="User Detail">
        <Descriptions
          column={1}
          items={[
            {
              key: 'fullName',
              label: 'Full name',
              children: (
                <Flex gap="small" wrap>
                  {user.fullName ?? ''}
                  {isJira && <FromJiraLabel />}
                </Flex>
              ),
            },
            {
              key: 'email',
              label: 'Email',
              children: (
                <Flex gap="small" wrap>
                  {user.email}
                  {isJira && <FromJiraLabel />}
                </Flex>
              ),
            },
            {
              key: 'status',
              label: 'Status',
              children: (
                <Flex gap="small" wrap align="center">
                  <StatusTag status={user.status} />
                  <UserMarks user={user} />
                </Flex>
              ),
            },
            {
              key: 'lastSignIn',
              label: 'Last sign-in',
              children: user.lastSignInAt ? formatDateTime(user.lastSignInAt) : '',
            },
          ]}
        />
      </SectionCard>
      <UserRolesForm
        key={[
          user.id,
          ...user.roles,
          ...user.departments.map((department) => department.departmentId),
          ...user.managedSpaces.map((space) => space.spaceId),
        ].join(':')}
        user={user}
      />
      <SectionCard title="Projects">
        {user.projects.length ? (
          <ul>
            {user.projects.map((project) => (
              <li key={project.projectId}>{project.name}</li>
            ))}
          </ul>
        ) : (
          <Typography.Text>{msg('MSG04')}</Typography.Text>
        )}
      </SectionCard>
      <SectionCard title="Managed Spaces">
        {user.managedSpaces.length ? (
          <ul>
            {user.managedSpaces.map((space) => (
              <li key={space.spaceId}>{space.name}</li>
            ))}
          </ul>
        ) : (
          <Typography.Text>{msg('MSG04')}</Typography.Text>
        )}
      </SectionCard>
    </Flex>
  );
}

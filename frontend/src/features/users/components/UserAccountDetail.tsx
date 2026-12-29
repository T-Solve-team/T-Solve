import { ArrowLeftOutlined, CaretRightOutlined } from '@ant-design/icons';
import { Descriptions, Flex, Typography } from 'antd';
import { Link } from 'react-router';
import { formatDateTime } from '@/shared/lib';
import { UserAccountSource } from '@/shared/api';
import { msg } from '@/shared/messages';
import { paths } from '@/shared/routing';
import { ErrorState, LoadingState, StatusTag } from '@/shared/ui';
import { Section } from './Section';
import styles from './UserScreens.module.css';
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
    <div>
      <Flex justify="space-between" align="center" gap="middle" wrap className={styles.bar}>
        <Link to={paths.userList}>
          <ArrowLeftOutlined aria-hidden /> Back to User List
        </Link>
        <UserStatusActions user={user} />
      </Flex>
      <div className={styles.columns}>
        <div className={styles.main}>
          <Section title="Account">
            <Descriptions
              column={1}
              colon={false}
              className={styles.rows}
              classNames={{ label: styles.label }}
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
                  children: user.lastSignInAt ? formatDateTime(user.lastSignInAt) : '—',
                },
              ]}
            />
          </Section>
          <UserRolesForm
            key={[
              user.id,
              ...user.roles,
              ...user.departments.map((department) => department.departmentId),
              ...user.managedSpaces.map((space) => space.spaceId),
            ].join(':')}
            user={user}
          />
        </div>
        <div className={styles.side}>
          <NameSection
            title="Projects"
            items={user.projects.map(({ projectId, name }) => ({ id: projectId, name }))}
          />
          <NameSection
            title="Managed Spaces"
            items={user.managedSpaces.map(({ spaceId, name }) => ({ id: spaceId, name }))}
          />
        </div>
      </div>
    </div>
  );
}

function NameSection({ title, items }: { title: string; items: { id: string; name: string }[] }) {
  return (
    <Section title={title}>
      {items.length ? (
        <ul className={styles.list}>
          {items.map((item) => (
            <li key={item.id}>
              <CaretRightOutlined aria-hidden />
              <span>{item.name}</span>
            </li>
          ))}
        </ul>
      ) : (
        <Typography.Text>{msg('MSG04')}</Typography.Text>
      )}
    </Section>
  );
}

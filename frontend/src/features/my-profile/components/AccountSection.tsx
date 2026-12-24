import { Button, Card, Descriptions, Flex } from 'antd';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router';
import { ROLE_LABELS, ROLES, useSignOut, type Session } from '@/shared/auth';
import { paths } from '@/shared/routing';
import { canSeeMySolutions } from '../lib/canSeeMySolutions';

type AccountSectionProps = { session: Session };

/**
 * Account card of My Profile (SRS 1.2.1): who you are, your Roles and Departments, Log out, and for the people who
 * write Solutions a link to their own ones on the Solutions screen (AC-003.25).
 */
export function AccountSection({ session }: AccountSectionProps) {
  const signOut = useSignOut();
  const navigate = useNavigate();
  const [loggingOut, setLoggingOut] = useState(false);

  async function handleLogOut() {
    setLoggingOut(true);
    await signOut();
    await navigate(paths.login, { replace: true });
  }

  const roles = ROLES.filter((role) => session.roles.includes(role))
    .map((role) => ROLE_LABELS[role])
    .join(', ');
  const items = [
    { key: 'roles', label: 'Roles', children: roles },
    ...(session.roles.includes('PROJECT_MANAGER') && session.department
      ? [{ key: 'department', label: 'Department', children: session.department.name }]
      : []),
    ...(session.departments.length
      ? [
          {
            key: 'departments',
            label: 'Departments',
            children: session.departments.map((department) => department.name).join(', '),
          },
        ]
      : []),
  ];

  return (
    <Card
      title="Account"
      variant="borderless"
      role="region"
      aria-label="Account"
      extra={
        <Flex align="center" gap="middle">
          {canSeeMySolutions(session.roles) && (
            <Link to={`${paths.solutions}?mine=true`}>My Solutions</Link>
          )}
          <Button loading={loggingOut} onClick={() => void handleLogOut()}>
            Log out
          </Button>
        </Flex>
      }
    >
      <Descriptions
        column={1}
        items={[
          { key: 'fullName', label: 'Full name', children: session.user.fullName },
          { key: 'email', label: 'Email', children: session.user.email },
          ...items,
        ]}
      />
    </Card>
  );
}

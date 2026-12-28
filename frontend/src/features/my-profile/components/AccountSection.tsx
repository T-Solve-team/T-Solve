import { Descriptions } from 'antd';
import { Link } from 'react-router';
import { ROLE_LABELS, ROLES, type Session } from '@/shared/auth';
import { paths } from '@/shared/routing';
import { canSeeMySolutions } from '../lib/canSeeMySolutions';
import styles from './MyProfile.module.css';
import { Section } from './Section';

type AccountSectionProps = { session: Session };

/**
 * Account card of My Profile (SRS 1.2.1): who you are, your Roles and Departments, and for the people who
 * write Solutions a link to their own ones on the Solutions screen (AC-003.25).
 */
export function AccountSection({ session }: AccountSectionProps) {
  const roles = ROLES.filter((role) => session.roles.includes(role))
    .map((role) => ROLE_LABELS[role])
    .join(', ');
  // The Department a Project Manager runs is one of theirs: one row says it all.
  const departments = [
    ...new Set(
      [
        session.roles.includes('PROJECT_MANAGER') ? session.department : null,
        ...session.departments,
      ].flatMap((department) => (department ? [department.name] : [])),
    ),
  ];
  const items = [
    { key: 'roles', label: 'Roles', children: roles },
    ...(departments.length
      ? [
          {
            key: 'departments',
            label: departments.length === 1 ? 'Department' : 'Departments',
            children: departments.join(', '),
          },
        ]
      : []),
  ];

  return (
    <Section
      title="Account"
      extra={
        canSeeMySolutions(session.roles) && (
          <Link to={`${paths.solutions}?mine=true`}>My Solutions</Link>
        )
      }
    >
      <Descriptions
        column={1}
        colon={false}
        className={styles.rows}
        classNames={{ label: styles.label }}
        items={[
          { key: 'fullName', label: 'Full name', children: session.user.fullName },
          { key: 'email', label: 'Email', children: session.user.email },
          ...items,
        ]}
      />
    </Section>
  );
}

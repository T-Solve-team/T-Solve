import { Tabs } from 'antd';
import type { ReactNode } from 'react';
import { useNavigate } from 'react-router';
import { paths } from '@/shared/routing';
import styles from './UserScreens.module.css';

const tabs = [
  { key: paths.userList, label: 'User List' },
  { key: paths.jiraMapping, label: 'Jira mapping' },
];

type UserListTabsProps = {
  active: typeof paths.userList | typeof paths.jiraMapping;
  children: ReactNode;
};

export function UserListTabs({ active, children }: UserListTabsProps) {
  const navigate = useNavigate();
  return (
    <Tabs
      type="card"
      classNames={{ header: styles.tabsHeader, body: styles.frame }}
      activeKey={active}
      items={tabs.map((tab) => ({ ...tab, children: tab.key === active ? children : undefined }))}
      onChange={(path) => void navigate(path)}
    />
  );
}

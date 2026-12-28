import {
  AppstoreOutlined,
  BellOutlined,
  DashboardOutlined,
  FileSearchOutlined,
  LogoutOutlined,
  MenuOutlined,
  UserAddOutlined,
} from '@ant-design/icons';
import { Button, Drawer, Layout, Menu, Typography } from 'antd';
import { useState } from 'react';
import { Link, Outlet, useLocation, useNavigate } from 'react-router';
import { useSignOut } from '@/shared/auth';
import { usePageTitle } from '@/shared/routing';
import { LogoMark } from '@/shared/ui';
import { useConsoleSignInGuard } from '../hooks/useConsoleSignInGuard';
import { useConsoleOverview } from '../hooks/useWorkspaceLoad';
import styles from './ConsoleLayout.module.css';

const MENU = [
  { path: '/workspaces', label: 'Workspaces', icon: <AppstoreOutlined /> },
  { path: '/signups', label: 'Sign-ups', icon: <UserAddOutlined /> },
  { path: '/audit', label: 'Operator Audit', icon: <FileSearchOutlined /> },
];

/**
 * Shell of the Platform Console on `admin.`: its own menu, no Workspace data (STORY-011). It looks like the Workspace
 * app's AppShell; below 992 px the menu is in a drawer.
 */
export function ConsoleLayout() {
  const { pathname } = useLocation();
  const navigate = useNavigate();
  const signOut = useSignOut();
  const title = usePageTitle();
  const [signingOut, setSigningOut] = useState(false);
  const [isMenuOpen, setMenuOpen] = useState(false);
  // Any navigation closes the drawer, Back and Forward included.
  const [menuPath, setMenuPath] = useState(pathname);
  if (menuPath !== pathname) {
    setMenuPath(pathname);
    setMenuOpen(false);
  }
  useConsoleSignInGuard();
  const selected = MENU.find((entry) => pathname.startsWith(entry.path))?.path;
  const { data: overview } = useConsoleOverview();
  // Null without a usable Grafana address (AC-011.11).
  const external = [
    { label: 'Platform status', url: overview?.platformStatusUrl, icon: <DashboardOutlined /> },
    { label: 'Alerts', url: overview?.alertsUrl, icon: <BellOutlined /> },
  ];

  async function handleSignOut() {
    setSigningOut(true);
    if (!(await signOut())) void navigate('/login', { replace: true });
  }

  const menu = (
    <nav aria-label="Console">
      <Menu
        mode="inline"
        aria-label="Console menu"
        classNames={{ root: styles.menu, item: styles.item }}
        onClick={() => setMenuOpen(false)}
        selectedKeys={selected ? [selected] : []}
        items={[
          ...MENU.map(({ path, label, icon }) => ({
            key: path,
            className: path === selected ? styles.selectedItem : undefined,
            icon,
            label: <Link to={path}>{label}</Link>,
          })),
          ...external.flatMap(({ label, url, icon }) =>
            url
              ? [
                  {
                    key: url,
                    icon,
                    label: (
                      <a href={url} target="_blank" rel="noreferrer">
                        {label}
                      </a>
                    ),
                  },
                ]
              : [],
          ),
        ]}
      />
      <Button
        type="text"
        block
        className={styles.signOut}
        icon={<LogoutOutlined aria-hidden />}
        loading={signingOut}
        onClick={() => void handleSignOut()}
      >
        Sign out
      </Button>
    </nav>
  );

  return (
    <Layout className={styles.shell}>
      <Layout.Sider width={224} className={styles.sider}>
        <div className={styles.logo}>
          <LogoMark />
          <span className={styles.productName}>T-Solve Console</span>
        </div>
        {menu}
      </Layout.Sider>
      <Layout>
        <Layout.Header className={styles.header}>
          <Button
            type="text"
            className={styles.menuButton}
            icon={<MenuOutlined />}
            aria-label="Open menu"
            onClick={() => setMenuOpen(true)}
          />
          <Typography.Title level={1} className={styles.title}>
            {title}
          </Typography.Title>
        </Layout.Header>
        <Layout.Content className={styles.content}>
          <Outlet />
        </Layout.Content>
      </Layout>
      <Drawer
        open={isMenuOpen}
        placement="left"
        size={284}
        title="Menu"
        classNames={{ title: styles.drawerTitle, body: styles.drawerBody }}
        destroyOnHidden
        onClose={() => setMenuOpen(false)}
      >
        {menu}
      </Drawer>
    </Layout>
  );
}

import { Button, Layout, Menu } from 'antd';
import { useState } from 'react';
import { Link, Outlet, useLocation, useNavigate } from 'react-router';
import { useSignOut } from '@/shared/auth';
import { useConsoleSignInGuard } from '../hooks/useConsoleSignInGuard';
import { useConsoleOverview } from '../hooks/useWorkspaceLoad';
import styles from './ConsoleLayout.module.css';

const MENU = [
  { path: '/workspaces', label: 'Workspaces' },
  { path: '/signups', label: 'Sign-ups' },
  { path: '/audit', label: 'Operator Audit' },
];

/** Shell of the Platform Console on `admin.`: its own menu, no Workspace data (STORY-011). */
export function ConsoleLayout() {
  const { pathname } = useLocation();
  const navigate = useNavigate();
  const signOut = useSignOut();
  const [signingOut, setSigningOut] = useState(false);
  useConsoleSignInGuard();
  const selected = MENU.find((entry) => pathname.startsWith(entry.path))?.path;
  const { data: overview } = useConsoleOverview();
  // Null without a usable Grafana address (AC-011.11).
  const external = [
    { label: 'Platform status', url: overview?.platformStatusUrl },
    { label: 'Alerts', url: overview?.alertsUrl },
  ];

  async function handleSignOut() {
    setSigningOut(true);
    if (!(await signOut())) void navigate('/login', { replace: true });
  }

  return (
    <Layout className={styles.shell}>
      <Layout.Sider width={252} className={styles.sider}>
        <div className={styles.productName}>T-Solve Console</div>
        <Menu
          mode="inline"
          aria-label="Console menu"
          classNames={{ item: styles.item }}
          selectedKeys={selected ? [selected] : []}
          items={[
            ...MENU.map(({ path, label }) => ({
              key: path,
              className: path === selected ? styles.selectedItem : undefined,
              label: <Link to={path}>{label}</Link>,
            })),
            ...external.flatMap(({ label, url }) =>
              url
                ? [
                    {
                      key: url,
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
          className={styles.signOut}
          loading={signingOut}
          onClick={() => void handleSignOut()}
        >
          Sign out
        </Button>
      </Layout.Sider>
      <Layout.Content className={styles.content}>
        <Outlet />
      </Layout.Content>
    </Layout>
  );
}

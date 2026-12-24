import { Button, Layout, Menu } from 'antd';
import { useState } from 'react';
import { Link, Outlet, useLocation, useNavigate } from 'react-router';
import { useSignOut } from '@/shared/auth';
import { useConsoleSignInGuard } from '../hooks/useConsoleSignInGuard';
import styles from './ConsoleLayout.module.css';

const MENU = [
  { path: '/', label: 'Overview' },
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
  // The longest menu path the current path starts with; "/" matches every path.
  const selected = MENU.reduce(
    (best, entry) => (pathname.startsWith(entry.path) ? entry.path : best),
    '/',
  );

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
          selectedKeys={[selected]}
          items={MENU.map(({ path, label }) => ({
            key: path,
            label: <Link to={path}>{label}</Link>,
          }))}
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

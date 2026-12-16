import { Layout, Menu } from 'antd';
import { Link, Outlet, useLocation } from 'react-router';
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
  // The longest menu path the current path starts with; "/" matches every path.
  const selected = MENU.reduce(
    (best, entry) => (pathname.startsWith(entry.path) ? entry.path : best),
    '/',
  );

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
      </Layout.Sider>
      <Layout.Content className={styles.content}>
        <Outlet />
      </Layout.Content>
    </Layout>
  );
}

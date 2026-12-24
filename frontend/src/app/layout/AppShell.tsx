import { MenuOutlined } from '@ant-design/icons';
import { Button, Drawer, Layout, Typography } from 'antd';
import { useEffect, useRef, useState, type MouseEvent } from 'react';
import { Outlet, useLocation } from 'react-router';
import { NotificationBell } from '@/features/notifications';
import { useSession } from '@/shared/auth';
import { usePageTitle } from '../router/usePageTitle';
import { SideMenu } from './SideMenu';
import { UserMenu } from './UserMenu';
import styles from './AppShell.module.css';

const CONTENT_ID = 'main-content';

/**
 * One shell for all roles (Figma "Web/App Shell"); the menu comes from the signed-in user's roles. Below 992 px CSS
 * hides the side menu and shows the menu button, which opens the same menu in a drawer (AC-004.6).
 */
export function AppShell() {
  const { session } = useSession();
  const title = usePageTitle();
  const { pathname } = useLocation();
  // The drawer belongs to the page it was opened on: any navigation closes it.
  const [menuOpenAt, setMenuOpenAt] = useState<string | null>(null);
  const titleRef = useRef<HTMLHeadingElement>(null);

  // AC-004.8: when the control the user pressed went away with its page, focus would restart at the top of the document.
  const shownPath = useRef(pathname);
  useEffect(() => {
    if (shownPath.current === pathname) return; // the first page keeps the browser's own start
    shownPath.current = pathname;
    if (document.activeElement === document.body) titleRef.current?.focus({ preventScroll: true });
  }, [pathname]);

  if (!session) return null; // RequireAuth renders the shell only for a signed-in user

  function skipToContent(event: MouseEvent) {
    event.preventDefault(); // a hash in the URL would be a navigation
    document.getElementById(CONTENT_ID)?.focus();
  }

  return (
    <Layout className={styles.shell}>
      <a href={`#${CONTENT_ID}`} className={styles.skipLink} onClick={skipToContent}>
        Skip to content
      </a>
      <Layout.Sider width={252} className={styles.sider}>
        <div className={styles.logo}>
          <span className={styles.logoMark} aria-hidden="true">
            T
          </span>
          <span className={styles.productName}>T-Solve</span>
        </div>
        <nav aria-label="Main">
          <SideMenu roles={session.roles} />
        </nav>
      </Layout.Sider>
      <Layout>
        <Layout.Header className={styles.header}>
          <Button
            type="text"
            className={styles.menuButton}
            icon={<MenuOutlined />}
            aria-label="Open menu"
            onClick={() => setMenuOpenAt(pathname)}
          />
          <Typography.Title
            level={1}
            ref={titleRef}
            tabIndex={-1}
            className={styles.title}
            ellipsis
          >
            {title}
          </Typography.Title>
          <NotificationBell />
          <UserMenu fullName={session.user.fullName} />
        </Layout.Header>
        <Layout.Content id={CONTENT_ID} tabIndex={-1} className={styles.content}>
          <Outlet />
        </Layout.Content>
      </Layout>
      <Drawer
        open={menuOpenAt === pathname}
        placement="left"
        size={284}
        title="Menu"
        destroyOnHidden
        onClose={() => setMenuOpenAt(null)}
      >
        <nav aria-label="Main">
          <SideMenu roles={session.roles} />
        </nav>
      </Drawer>
    </Layout>
  );
}

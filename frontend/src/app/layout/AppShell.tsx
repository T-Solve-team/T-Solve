import { MenuOutlined } from '@ant-design/icons';
import { Button, Drawer, Layout, Typography } from 'antd';
import { useEffect, useRef, useState, type MouseEvent } from 'react';
import { Outlet, useLocation } from 'react-router';
import { NotificationBell } from '@/features/notifications';
import { useSession } from '@/shared/auth';
import { paths } from '@/shared/routing';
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
  const [isMenuOpen, setMenuOpen] = useState(false);
  // Any navigation closes the drawer, Back and Forward included.
  const [menuPath, setMenuPath] = useState(pathname);
  if (menuPath !== pathname) {
    setMenuPath(pathname);
    setMenuOpen(false);
  }
  const titleRef = useRef<HTMLHeadingElement>(null);

  // AC-004.8: when the control the user pressed went away with its page, focus would restart at the top of the document.
  const shownPath = useRef(pathname);
  useEffect(() => {
    const previous = shownPath.current;
    shownPath.current = pathname;
    // The first page keeps the browser's own start; "/" only leads to it.
    if (previous === pathname || previous === paths.home) return;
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
      <Layout.Sider width={224} className={styles.sider}>
        <div className={styles.logo}>
          <span className={styles.logoMark} aria-hidden="true">
            <svg viewBox="0 0 30 30" width="30" height="30" fill="none" stroke="currentColor">
              <path d="M7 8.5h13M13.5 8.5V22" strokeWidth="3.5" />
              <path d="m17.5 21 2.5 2.5 5-5.5" strokeWidth="2" />
            </svg>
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
            onClick={() => setMenuOpen(true)}
          />
          <Typography.Title level={1} ref={titleRef} tabIndex={-1} className={styles.title}>
            {title}
          </Typography.Title>
          <NotificationBell />
          <UserMenu fullName={session.user.fullName} />
        </Layout.Header>
        <Layout.Content className={styles.content}>
          {/* A mark, not the content itself: a focusable parent would take the focus of every click in it (BUG-089). */}
          <div id={CONTENT_ID} tabIndex={-1} className={styles.contentStart} />
          <Outlet />
        </Layout.Content>
      </Layout>
      <Drawer
        open={isMenuOpen}
        placement="left"
        size={284}
        title="Menu"
        classNames={{ body: styles.drawerBody }}
        destroyOnHidden
        onClose={() => setMenuOpen(false)}
      >
        <nav aria-label="Main">
          <SideMenu roles={session.roles} onSelect={() => setMenuOpen(false)} />
        </nav>
      </Drawer>
    </Layout>
  );
}

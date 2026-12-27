import { Menu } from 'antd';
import { Link, useLocation } from 'react-router';
import type { Role } from '@/shared/auth';
import { menuFor, selectedMenuPath } from './menu-config';
import styles from './AppShell.module.css';

type SideMenuProps = {
  roles: readonly Role[];
  /** Any item was chosen, also the one of the page already shown. */
  onSelect?: () => void;
};

/** Figma "Web/Menu Item" list for the signed-in user: the menus of all their roles (D4). */
export function SideMenu({ roles, onSelect }: SideMenuProps) {
  const { pathname } = useLocation();
  const entries = menuFor(roles);
  const selected = selectedMenuPath(entries, pathname);

  return (
    <Menu
      mode="inline"
      onClick={onSelect}
      aria-label="Main menu"
      classNames={{ root: styles.menu, item: styles.item }}
      selectedKeys={selected ? [selected] : []}
      items={entries.map(({ label, path, icon: Icon }) => ({
        key: path,
        className: path === selected ? styles.selectedItem : undefined,
        icon: <Icon />,
        label: <Link to={path}>{label}</Link>,
      }))}
    />
  );
}

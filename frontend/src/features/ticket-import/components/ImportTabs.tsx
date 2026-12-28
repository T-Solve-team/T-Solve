import { Tabs } from 'antd';
import type { ReactNode } from 'react';
import { useNavigate, useSearchParams } from 'react-router';
import { paths } from '@/shared/routing';
import { useOwnDrafts } from '../hooks/useOwnDrafts';
import styles from './ImportTabs.module.css';

export type ImportTab = 'new' | 'drafts' | 'history';

/** The one Import screen: start an import, go on with a Draft, or look back (import-ticket-list AC-008.9). */
export function ImportTabs({ active, children }: { active: ImportTab; children: ReactNode }) {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const { rows } = useOwnDrafts();

  function open(tab: string) {
    if (tab === 'history') return navigate(paths.importHistory);
    // New import and Drafts are one page: the Draft open in Manual entry stays open behind the list (AC-008.9).
    const next = new URLSearchParams();
    if (tab === 'drafts') next.set('tab', 'drafts');
    const draftId = searchParams.get('draftId');
    if (draftId) next.set('draftId', draftId);
    return navigate({ pathname: paths.importTickets, search: next.toString() });
  }

  // The content is a sibling of the tabs, not a tab panel: New import and Drafts must keep the same tree.
  return (
    <div>
      <Tabs
        type="card"
        classNames={{ header: styles.header }}
        activeKey={active}
        onChange={(key) => void open(key)}
        items={[
          { key: 'new', label: 'New import' },
          { key: 'drafts', label: rows?.length ? `Drafts (${rows.length})` : 'Drafts' },
          { key: 'history', label: 'History' },
        ]}
      />
      <div className={styles.frame}>{children}</div>
    </div>
  );
}

import { Tabs } from 'antd';
import { useNavigate } from 'react-router';
import { paths } from '@/shared/routing';
import { useOwnDrafts } from '../hooks/useOwnDrafts';

export type ImportTab = 'new' | 'drafts' | 'history';

const TAB_PATHS: Record<ImportTab, string> = {
  new: paths.importTickets,
  drafts: `${paths.importTickets}?tab=drafts`,
  history: paths.importHistory,
};

/** The one Import screen: start an import, go on with a Draft, or look back (import-ticket-list AC-008.9). */
export function ImportTabs({ active }: { active: ImportTab }) {
  const navigate = useNavigate();
  const { rows } = useOwnDrafts();

  return (
    <Tabs
      activeKey={active}
      onChange={(key) => void navigate(TAB_PATHS[key as ImportTab])}
      items={[
        { key: 'new', label: 'New import' },
        { key: 'drafts', label: rows?.length ? `Drafts (${rows.length})` : 'Drafts' },
        { key: 'history', label: 'History' },
      ]}
    />
  );
}

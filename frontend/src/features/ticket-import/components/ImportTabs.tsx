import { Tabs } from 'antd';
import { useNavigate, useSearchParams } from 'react-router';
import { paths } from '@/shared/routing';
import { useOwnDrafts } from '../hooks/useOwnDrafts';

export type ImportTab = 'new' | 'drafts' | 'history';

/** The one Import screen: start an import, go on with a Draft, or look back (import-ticket-list AC-008.9). */
export function ImportTabs({ active }: { active: ImportTab }) {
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

  return (
    <Tabs
      type="card"
      activeKey={active}
      onChange={(key) => void open(key)}
      items={[
        { key: 'new', label: 'New import' },
        { key: 'drafts', label: rows?.length ? `Drafts (${rows.length})` : 'Drafts' },
        { key: 'history', label: 'History' },
      ]}
    />
  );
}

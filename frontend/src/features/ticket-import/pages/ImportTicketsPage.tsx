/** 5.1 Import Tickets — SRS III.5.1 */
import { Tabs } from 'antd';
import { useState } from 'react';
import { useSearchParams } from 'react-router';
import { SectionCard } from '@/shared/ui';
import { CsvImportForm } from '../components/CsvImportForm';
import { DraftsList } from '../components/DraftsList';
import { ImportTabs } from '../components/ImportTabs';
import { JiraPullForm } from '../components/JiraPullForm';
import { ManualEntryForm } from '../components/ManualEntryForm';

const TABS = [
  { key: 'jira', label: 'Jira', children: <JiraPullForm /> },
  { key: 'csv', label: 'CSV', children: <CsvImportForm /> },
  { key: 'manual', label: 'Manual entry', children: <ManualEntryForm /> },
];

/**
 * The first two tabs of the Import screen. `?tab=` names the import type (a Manual Draft opens
 * `?tab=manual&draftId=N`, AC-006.11), CSV by default, or `drafts`.
 */
export function ImportTicketsPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const tab = searchParams.get('tab');
  const isDrafts = tab === 'drafts';
  const [importType, setImportType] = useState('csv');
  const urlType = TABS.find(({ key }) => key === tab)?.key;
  if (urlType && urlType !== importType) setImportType(urlType);

  return (
    <div>
      <ImportTabs active={isDrafts ? 'drafts' : 'new'} />
      {/* Hidden, not removed: a look at the Drafts must not throw away what was typed. */}
      <div hidden={isDrafts}>
        <SectionCard>
          <Tabs
            activeKey={importType}
            onChange={(type) =>
              setSearchParams(
                (params) => {
                  params.set('tab', type);
                  return params;
                },
                { replace: true },
              )
            }
            items={TABS}
          />
        </SectionCard>
      </div>
      {isDrafts && (
        <SectionCard>
          <DraftsList />
        </SectionCard>
      )}
    </div>
  );
}

export default ImportTicketsPage;

/** 5.1 Import Tickets — SRS III.5.1 */
import { Tabs } from 'antd';
import { useRef, useState } from 'react';
import { useSearchParams } from 'react-router';
import { SectionCard } from '@/shared/ui';
import { CsvImportForm } from '../components/CsvImportForm';
import { DraftsList } from '../components/DraftsList';
import { ImportTabs } from '../components/ImportTabs';
import { JiraPullForm } from '../components/JiraPullForm';
import { ManualEntryForm } from '../components/ManualEntryForm';

const TYPES = ['jira', 'csv', 'manual'];

/**
 * The first two tabs of the Import screen. `?tab=` names the import type (a Manual Draft opens
 * `?tab=manual&draftId=N`, AC-006.11), CSV by default, or `drafts`.
 */
export function ImportTicketsPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const tab = searchParams.get('tab');
  const isDrafts = tab === 'drafts';
  const [importType, setImportType] = useState('csv');
  const urlType = TYPES.find((key) => key === tab);
  if (urlType && urlType !== importType) setImportType(urlType);

  // Deleting the Draft that is open in Manual entry empties that form (AC-008.9).
  const openDraftIdRef = useRef<number | null>(null);
  const [formKey, setFormKey] = useState(0);
  function handleDraftDeleted(previewId: number) {
    if (openDraftIdRef.current !== previewId) return;
    openDraftIdRef.current = null;
    setFormKey((key) => key + 1);
    if (searchParams.has('draftId')) {
      setSearchParams(
        (params) => {
          params.delete('draftId');
          return params;
        },
        { replace: true },
      );
    }
  }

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
            items={[
              { key: 'jira', label: 'Jira', children: <JiraPullForm /> },
              { key: 'csv', label: 'CSV', children: <CsvImportForm /> },
              {
                key: 'manual',
                label: 'Manual entry',
                children: <ManualEntryForm key={formKey} openDraftIdRef={openDraftIdRef} />,
              },
            ]}
          />
        </SectionCard>
      </div>
      {isDrafts && (
        <SectionCard>
          <DraftsList onDeleted={handleDraftDeleted} />
        </SectionCard>
      )}
    </div>
  );
}

export default ImportTicketsPage;

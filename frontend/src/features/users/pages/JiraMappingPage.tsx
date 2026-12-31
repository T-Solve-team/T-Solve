import { Flex } from 'antd';
import { paths } from '@/shared/routing';
import { ErrorState, LoadingState } from '@/shared/ui';
import { JiraMappingForm } from '../components/JiraMappingForm';
import { JiraSyncPanel } from '../components/JiraSyncPanel';
import { useJiraSync } from '../hooks/useJiraSync';
import { UserListTabs } from '../components/UserListTabs';
import { useJiraMapping } from '../hooks/useJiraMapping';

export function JiraMappingPage() {
  const { mapping, options, save } = useJiraMapping();
  const sync = useJiraSync();
  // One error box for the screen (BUG-803): a lookup of the form wins over the sync status.
  const isLookupError = mapping.isError || options.isError;

  function retryLookups() {
    if (mapping.isError) void mapping.refetch();
    if (options.isError) void options.refetch();
    if (sync.run.isError) void sync.run.refetch();
  }

  return (
    <UserListTabs active={paths.jiraMapping}>
      <Flex vertical>
        <JiraSyncPanel
          run={sync.run.data}
          loading={sync.run.isPending}
          loadError={sync.run.isError && !isLookupError ? sync.run.error : null}
          startError={sync.start.error}
          starting={sync.start.isPending}
          onRefresh={() => void sync.run.refetch()}
          onStart={() => sync.start.mutate()}
        />
        {isLookupError && (
          <ErrorState
            sectionName="Jira mapping"
            error={mapping.error ?? options.error}
            onRetry={retryLookups}
          />
        )}
        {(mapping.isPending || options.isPending) && <LoadingState />}
        {mapping.data && !options.isPending && (
          <JiraMappingForm
            mapping={mapping.data}
            options={mapping.isError || options.isError ? undefined : options.data}
            saveError={save.error}
            saving={save.isPending}
            onSave={(data) => save.mutate({ data })}
          />
        )}
      </Flex>
    </UserListTabs>
  );
}

export default JiraMappingPage;

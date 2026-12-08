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

  return (
    <UserListTabs active={paths.jiraMapping}>
      <Flex vertical gap="middle">
        <JiraSyncPanel
          run={sync.run.data}
          loading={sync.run.isPending}
          loadError={sync.run.isError ? sync.run.error : null}
          startError={sync.start.error}
          starting={sync.start.isPending}
          onRefresh={() => void sync.run.refetch()}
          onStart={() => sync.start.mutate()}
        />
        {mapping.isError && (
          <ErrorState error={mapping.error} onRetry={() => void mapping.refetch()} />
        )}
        {options.isError && (
          <ErrorState error={options.error} onRetry={() => void options.refetch()} />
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

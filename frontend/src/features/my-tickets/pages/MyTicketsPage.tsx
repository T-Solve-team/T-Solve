import { useQueryClient } from '@tanstack/react-query';
import { Button, Flex, Select, Switch, Typography } from 'antd';
import { useEffect, useState } from 'react';
import { useSearchParams } from 'react-router';
import { getListMyTicketsQueryKey, useListMyTicketFilters, type MyTicket } from '@/shared/api';
import { PAGE_SIZE } from '@/shared/lib';
import { msg } from '@/shared/messages';
import { useListSearchParams } from '@/shared/routing';
import { cells, DataTable, ErrorState, type DataTableColumn } from '@/shared/ui';
import { MyTicketStatusCell } from '../components/MyTicketStatusCell';
import { MAX_MY_TICKETS_PARTS, useMyTickets } from '../hooks/useMyTickets';
import styles from './MyTicketsPage.module.css';

const COLUMNS: DataTableColumn<MyTicket>[] = [
  {
    key: 'key',
    title: 'Issue key',
    width: 140,
    render: (_, issue) => (
      <a href={issue.url} target="_blank" rel="noreferrer">
        {issue.key}
      </a>
    ),
  },
  { key: 'summary', title: 'Summary', dataIndex: 'summary', width: 250 },
  { key: 'projectName', title: 'Project', dataIndex: 'projectName', width: 140 },
  { key: 'priority', title: 'Priority', width: 100, render: (_, issue) => issue.priority ?? '—' },
  {
    key: 'status',
    title: 'Status',
    width: 190,
    ellipsis: false,
    render: (_, issue) => <MyTicketStatusCell issue={issue} />,
  },
  {
    key: 'updatedAt',
    title: 'Updated',
    width: 150,
    render: (_, issue) => cells.dateTime(issue.updatedAt),
  },
];

/** My Tickets — tracker STORY-024. */
export function MyTicketsPage() {
  const {
    page: requestedPage,
    setPage,
    getFilter,
    setFilter,
  } = useListSearchParams({ field: 'updatedAt', order: 'desc' });
  const [, setSearchParams] = useSearchParams();
  const queryClient = useQueryClient();
  const includeDone = getFilter('done') === 'true';
  const project = getFilter('project') ?? '';
  const status = getFilter('status') ?? '';
  const filters = useListMyTicketFilters();
  const projects = filters.isError ? [] : (filters.data?.projects ?? []);
  const selectedProject = projects.find((choice) => choice.projectId === project);
  const availableStatuses = (selectedProject ? [selectedProject] : projects).flatMap(
    (choice) => choice.statuses,
  );
  const statuses = [...new Set(availableStatuses.map((choice) => choice.name))].sort();
  const statusIds = [
    ...new Set(
      availableStatuses.filter((choice) => choice.name === status).map((choice) => choice.id),
    ),
  ];
  const waitingForFilters = Boolean(project || status) && filters.isPending;
  const params = {
    includeDone,
    ...(selectedProject ? { projectId: selectedProject.projectId } : {}),
    ...(statusIds.length ? { statusId: statusIds } : {}),
  };
  const tickets = useMyTickets(params, !waitingForFilters);
  const issues = tickets.data?.pages[0]?.linked ? tickets.issues : [];
  const [knownProjects, setKnownProjects] = useState<Readonly<Record<string, string>>>({});
  const projectMap = new Map(issues.map((issue) => [issue.projectId, issue.projectName]));
  const hasNewProjectName = [...projectMap.entries()].some(
    ([id, name]) => knownProjects[id] !== name,
  );
  if (hasNewProjectName) {
    setKnownProjects((previous) => ({ ...previous, ...Object.fromEntries(projectMap) }));
  }
  const unknownProject = filters.isSuccess && Boolean(project) && !selectedProject;
  const unknownStatus = filters.isSuccess && Boolean(status) && !statuses.includes(status);
  const page = Math.min(requestedPage, Math.max(1, Math.ceil(issues.length / PAGE_SIZE)));

  useEffect(() => {
    if (!unknownProject && !unknownStatus) return;
    setSearchParams(
      (current) => {
        const next = new URLSearchParams(current);
        if (unknownProject) next.delete('project');
        if (unknownStatus) next.delete('status');
        next.delete('page');
        return next;
      },
      { replace: true },
    );
  }, [unknownProject, unknownStatus, setSearchParams]);

  useEffect(() => {
    if (tickets.data && requestedPage !== page) setPage(page);
  }, [tickets.data, requestedPage, page, setPage]);

  function changeFilters(nextProject: string, nextStatus: string, nextDone = includeDone) {
    const choices = projects.filter((choice) => !nextProject || choice.projectId === nextProject);
    const ids = [
      ...new Set(
        choices
          .flatMap((choice) => choice.statuses)
          .filter((choice) => choice.name === nextStatus)
          .map((choice) => choice.id),
      ),
    ];
    const keptStatus = ids.length ? nextStatus : '';
    queryClient.removeQueries({
      queryKey: getListMyTicketsQueryKey({
        includeDone: nextDone,
        ...(nextProject ? { projectId: nextProject } : {}),
        ...(ids.length ? { statusId: ids } : {}),
      }),
      exact: true,
    });
    setSearchParams((current) => {
      const next = new URLSearchParams(current);
      for (const [name, value] of Object.entries({
        project: nextProject,
        status: keptStatus,
        done: nextDone ? 'true' : '',
      })) {
        if (value) next.set(name, value);
        else next.delete(name);
      }
      next.delete('page');
      return next;
    });
  }

  const tableError = tickets.isError && !tickets.isFetchNextPageError ? tickets.error : null;
  const atLimit =
    tickets.data &&
    tickets.data.pages.length >= MAX_MY_TICKETS_PARTS &&
    Boolean(tickets.data.pages.at(-1)?.nextPageToken);

  return (
    <Flex vertical gap="large">
      <Flex gap="middle" align="end" wrap>
        <Flex vertical gap="small">
          <label htmlFor="my-tickets-project">Project</label>
          <Select<string>
            id="my-tickets-project"
            className={styles.filter}
            virtual={false}
            value={selectedProject?.projectId ?? ''}
            loading={filters.isPending}
            disabled={filters.isPending || filters.isError}
            onChange={(value) => changeFilters(value, status)}
            options={[
              { value: '', label: 'All Projects' },
              ...projects.map((choice) => ({
                value: choice.projectId,
                label: knownProjects[choice.projectId] ?? choice.key,
              })),
            ]}
          />
        </Flex>
        <Flex vertical gap="small">
          <label htmlFor="my-tickets-status">Status</label>
          <Select<string>
            id="my-tickets-status"
            className={styles.filter}
            virtual={false}
            value={statuses.includes(status) ? status : ''}
            loading={filters.isPending}
            disabled={filters.isPending || filters.isError}
            onChange={(value) => changeFilters(project, value)}
            options={[
              { value: '', label: 'All statuses' },
              ...statuses.map((value) => ({ value, label: value })),
            ]}
          />
        </Flex>
        <Flex gap="small" align="center">
          <Switch
            id="my-tickets-done"
            aria-label="Show done"
            checked={includeDone}
            onChange={(checked) => {
              if (filters.isError) {
                queryClient.removeQueries({
                  queryKey: getListMyTicketsQueryKey({ includeDone: checked }),
                  exact: true,
                });
                setFilter('done', checked ? 'true' : null);
              } else {
                changeFilters(project, status, checked);
              }
            }}
          />
          <label htmlFor="my-tickets-done">Show done</label>
        </Flex>
        <Button
          loading={tickets.isFetching && !tickets.isFetchingNextPage}
          disabled={waitingForFilters}
          onClick={() => void tickets.refetch()}
        >
          Refresh
        </Button>
      </Flex>
      {/* One error box: when the list failed too, its Try again reloads both (BUG-803). */}
      {filters.isError && !tableError && (
        <ErrorState
          sectionName="Project and Status"
          error={filters.error}
          onRetry={() => void filters.refetch()}
        />
      )}
      <DataTable<MyTicket>
        label="My Tickets"
        columns={COLUMNS}
        rows={
          tickets.isPending || waitingForFilters
            ? undefined
            : issues.slice((page - 1) * PAGE_SIZE, page * PAGE_SIZE)
        }
        rowKey={(issue) => issue.key}
        loading={tickets.isPending || waitingForFilters}
        error={tableError}
        onRetry={() => {
          void tickets.refetch();
          if (filters.isError) void filters.refetch();
        }}
        emptyCode={tickets.data?.pages[0]?.linked === false ? 'MSG_NEW_MT_1' : 'MSG04'}
        pagination={{ page, total: issues.length, onChange: setPage }}
        scrollX={970}
      />
      {!tableError &&
        !waitingForFilters &&
        (atLimit ? (
          <Typography.Text type="secondary">
            {msg('MSG_NEW_MT_6', { count: issues.length })}
          </Typography.Text>
        ) : tickets.hasNextPage ? (
          <Button
            loading={tickets.isFetchingNextPage}
            disabled={tickets.isFetching && !tickets.isFetchingNextPage}
            onClick={() => void tickets.fetchNextPage()}
          >
            Load more
          </Button>
        ) : null)}
    </Flex>
  );
}

export default MyTicketsPage;

import { Button, Flex, Select, Switch } from 'antd';
import { useEffect, useState } from 'react';
import type { MyTicket } from '@/shared/api';
import { PAGE_SIZE } from '@/shared/lib';
import { useListSearchParams } from '@/shared/routing';
import { cells, DataTable, type DataTableColumn } from '@/shared/ui';
import { MyTicketStatusCell } from '../components/MyTicketStatusCell';
import { useMyTickets } from '../hooks/useMyTickets';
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
  const includeDone = getFilter('done') === 'true';
  const tickets = useMyTickets(includeDone);
  const issues = tickets.data?.linked ? tickets.data.issues : [];
  const [knownProjects, setKnownProjects] = useState<Readonly<Record<string, string>>>({});
  const projectMap = new Map(issues.map((issue) => [issue.projectId, issue.projectName]));
  const hasNewProjectName = [...projectMap.entries()].some(
    ([id, name]) => knownProjects[id] !== name,
  );
  if (hasNewProjectName) {
    setKnownProjects((previous) => ({ ...previous, ...Object.fromEntries(projectMap) }));
  }
  const project = getFilter('project') ?? '';
  const projects = [...projectMap.entries()];
  if (project && !projectMap.has(project)) {
    projects.push([project, knownProjects[project] ?? 'Selected Project']);
  }
  const status = getFilter('status') ?? '';
  const statuses = [
    ...new Set([...issues.map((issue) => issue.status.name), ...(status ? [status] : [])]),
  ];
  const filtered = issues.filter(
    (issue) =>
      (!project || issue.projectId === project) && (!status || issue.status.name === status),
  );
  const page = Math.min(requestedPage, Math.max(1, Math.ceil(filtered.length / PAGE_SIZE)));

  useEffect(() => {
    if (tickets.data && requestedPage !== page) setPage(page);
  }, [tickets.data, requestedPage, page, setPage]);

  return (
    <Flex vertical gap="large">
      <Flex gap="middle" align="end" wrap>
        <Flex vertical gap="small">
          <label htmlFor="my-tickets-project">Project</label>
          <Select<string>
            id="my-tickets-project"
            className={styles.filter}
            virtual={false}
            value={project}
            onChange={(value) => setFilter('project', value || null)}
            options={[
              { value: '', label: 'All Projects' },
              ...projects.map(([value, label]) => ({ value, label })),
            ]}
          />
        </Flex>
        <Flex vertical gap="small">
          <label htmlFor="my-tickets-status">Status</label>
          <Select<string>
            id="my-tickets-status"
            className={styles.filter}
            virtual={false}
            value={status}
            onChange={(value) => setFilter('status', value || null)}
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
            onChange={(checked) => setFilter('done', checked ? 'true' : null)}
          />
          <label htmlFor="my-tickets-done">Show done</label>
        </Flex>
        <Button loading={tickets.isFetching} onClick={() => void tickets.refetch()}>
          Refresh
        </Button>
      </Flex>
      <DataTable<MyTicket>
        label="My Tickets"
        columns={COLUMNS}
        rows={filtered.slice((page - 1) * PAGE_SIZE, page * PAGE_SIZE)}
        rowKey={(issue) => issue.key}
        loading={tickets.isPending}
        error={tickets.isError ? tickets.error : null}
        onRetry={() => void tickets.refetch()}
        emptyCode={tickets.data?.linked === false ? 'MSG_NEW_MT_1' : 'MSG04'}
        pagination={{ page, total: filtered.length, onChange: setPage }}
        scrollX={970}
      />
    </Flex>
  );
}

export default MyTicketsPage;

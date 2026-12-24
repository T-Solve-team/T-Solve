/** 10.1 Suggestion History (KAN-149). */
import { useState } from 'react';
import { Button, Flex, Typography } from 'antd';
import { Navigate, useSearchParams } from 'react-router';
import type { SuggestionResultSummary } from '@/shared/api';
import { useSession } from '@/shared/auth';
import { useListSearchParams } from '@/shared/routing';
import { cells, DataTable, LoadingState, type DataTableColumn } from '@/shared/ui';
import { HistoryFilters } from '../components/HistoryFilters';
import { TriageResultDetailModal } from '../components/TriageResultDetailModal';
import styles from '../components/TriageHistory.module.css';
import { historyDateRange } from '../hooks/history-filters';
import { useHistoryProjects, useSuggestionHistory } from '../hooks/useSuggestionHistory';

function safeIssueUrl(value: string | null): string | null {
  if (value === null) return null;
  try {
    const url = new URL(value);
    return url.protocol === 'https:' && url.hostname && !url.username && !url.password
      ? url.href
      : null;
  } catch {
    return null;
  }
}

export function TriageHistoryPage() {
  const list = useListSearchParams({ field: 'createdAt', order: 'desc' });
  const [params] = useSearchParams();
  const { session } = useSession();
  const projects = useHistoryProjects();
  const range = historyDateRange(list.getFilter('from'), list.getFilter('to'));
  const [selectedIssue, setSelectedIssue] = useState<string | null>(null);
  const answer = list.getFilter('answer');
  const projectId = list.getFilter('projectId');
  const staleAnswer = answer !== null && !['YES', 'NO', 'NONE'].includes(answer);
  // Use the filter's options because the session is cached for the whole visit.
  const unknownProject =
    projectId !== null && !projects.data?.some((project) => project.projectId === projectId);
  const checkingProject = unknownProject && (projects.isPending || projects.isFetching);
  const staleProject =
    projectId === '' || (unknownProject && projects.isSuccess && !projects.isFetching);
  const staleFilters = staleAnswer || staleProject;
  const history = useSuggestionHistory(
    {
      projectId: projectId || undefined,
      answer: answer === 'YES' || answer === 'NO' || answer === 'NONE' ? answer : undefined,
      from: range.from,
      to: range.to,
      page: list.apiPaging.page,
      size: list.apiPaging.size,
      sort: ['createdAt,desc'],
    },
    range.valid && Boolean(session) && !staleFilters && !checkingProject,
  );

  if (session && staleFilters) {
    const cleaned = new URLSearchParams(params);
    if (staleAnswer) cleaned.delete('answer');
    if (staleProject) cleaned.delete('projectId');
    cleaned.delete('page');
    return <Navigate to={{ search: cleaned.toString() }} replace />;
  }

  const columns: DataTableColumn<SuggestionResultSummary>[] = [
    {
      key: 'issue',
      title: 'Issue',
      width: 220,
      render: (_, row) => {
        const url = safeIssueUrl(row.jiraIssueUrl);
        return (
          <div className={styles.issueCell}>
            {url ? (
              <a href={url} target="_blank" rel="noopener noreferrer">
                {row.issueKey}
              </a>
            ) : (
              <Typography.Text>{row.issueKey}</Typography.Text>
            )}
            <Typography.Text type="secondary">{row.project.key}</Typography.Text>
            <Button type="link" onClick={() => setSelectedIssue(row.issueKey)}>
              View details
            </Button>
          </div>
        );
      },
    },
    {
      key: 'sources',
      title: 'Sources',
      width: 170,
      render: (_, row) =>
        cells.text(`${row.ticketSourceCount} Tickets · ${row.wikiSourceCount} Wiki`),
    },
    {
      key: 'solution',
      title: 'Suggested solution',
      width: 380,
      render: (_, row) => cells.text(row.suggestedSolutionExcerpt ?? '—'),
    },
    {
      key: 'answer',
      title: "Reporter's answer",
      width: 180,
      render: (_, row) =>
        cells.text(
          row.reporterAnswer === 'YES'
            ? 'Solved'
            : row.reporterAnswer === 'NO'
              ? 'Not solved'
              : 'No answer',
        ),
    },
  ];

  return (
    <Flex vertical gap="large">
      <HistoryFilters />
      {range.valid &&
        ((checkingProject || history.isPending) && !history.data ? (
          <LoadingState />
        ) : (
          <DataTable<SuggestionResultSummary>
            label="Suggestion history"
            columns={columns}
            rows={history.data?.content}
            rowKey={(row) => row.issueKey}
            loading={checkingProject || history.isFetching}
            error={history.isError ? history.error : null}
            onRetry={() => void history.refetch()}
            pagination={{
              page: list.page,
              total: history.data?.page.totalElements ?? 0,
              onChange: list.setPage,
            }}
            scrollX={950}
          />
        ))}
      {selectedIssue && (
        <TriageResultDetailModal
          key={selectedIssue}
          issueKey={selectedIssue}
          onClose={() => setSelectedIssue(null)}
        />
      )}
    </Flex>
  );
}

export default TriageHistoryPage;

import { WarningOutlined } from '@ant-design/icons';
import { Pagination } from 'antd';
import { NavLink, useParams, useSearchParams } from 'react-router';
import type { IssueAssistSummary } from '@/shared/api';
import { useSession } from '@/shared/auth';
import { formatDateTime } from '@/shared/lib';
import { paths } from '@/shared/routing';
import { EmptyState, ErrorState, LoadingState, StatusTag } from '@/shared/ui';
import styles from '../components/IssueAssist.module.css';
import { IssueAssistDetail, UnclassifiedIssueLabel } from '../components/IssueAssistDetail';
import { IssueAssistFilters } from '../components/IssueAssistFilters';
import {
  issueAssistProjects,
  readIssueAssistFilters,
  updateIssueAssistFilters,
} from '../hooks/issue-assist-filters';
import { useIssueAssistList } from '../hooks/useIssueAssist';
import { OUTCOME_LABELS, percentage } from '../lib/issue-assist-labels';

function IssueRow({ issue, search }: { issue: IssueAssistSummary; search: string }) {
  const {
    issueKey,
    issueSummary,
    project,
    createdAt,
    outcome,
    classification,
    confidence,
    possibleDuplicateKey,
  } = issue;
  const hasNoResult = !outcome && !classification && confidence === null && !possibleDuplicateKey;
  return (
    <NavLink
      className={styles.row}
      to={{ pathname: paths.issueAssistDetail(issueKey), search }}
      end
    >
      <div className={styles.rowTop}>
        <div>
          <strong className={styles.issueTitle}>{issueSummary || issueKey}</strong>
          <div className={styles.muted}>
            {issueSummary ? issueKey : project.key} · {formatDateTime(createdAt)}
          </div>
        </div>
        {outcome && (
          <span className={styles.outcome} data-outcome={outcome}>
            {OUTCOME_LABELS[outcome]}
          </span>
        )}
      </div>
      <div className={styles.rowMeta}>
        {hasNoResult && (
          <span className={styles.muted}>
            <UnclassifiedIssueLabel createdAt={createdAt} />
          </span>
        )}
        {classification && <StatusTag status={classification} />}
        {confidence !== null && <span className={styles.muted}>{percentage(confidence)}</span>}
        {possibleDuplicateKey && (
          <span className={styles.duplicateText}>
            <WarningOutlined aria-hidden /> dup {possibleDuplicateKey}
          </span>
        )}
      </div>
    </NavLink>
  );
}

export default function IssueAssistPage() {
  const [search, setSearch] = useSearchParams();
  const { issueKey } = useParams();
  const { session } = useSession();
  const filters = readIssueAssistFilters(search);
  const list = useIssueAssistList(filters.apiParams, filters.range.valid);
  const projects = session ? issueAssistProjects(session.projects, session.roles) : [];

  function setPage(page: number) {
    setSearch((current) => {
      const next = new URLSearchParams(current);
      if (page > 1) next.set('page', String(page));
      else next.delete('page');
      return next;
    });
  }

  return (
    <div className={styles.layout}>
      <section className={styles.listPane} aria-labelledby="issue-assist-heading">
        <header className={styles.listHeader}>
          <h2 id="issue-assist-heading">Issue Assist</h2>
          <IssueAssistFilters
            filters={filters}
            projects={projects}
            onChange={(change) => setSearch((current) => updateIssueAssistFilters(current, change))}
          />
        </header>
        {filters.range.valid && (
          <>
            <div className={styles.listBody} aria-busy={list.isPending}>
              {list.isError ? (
                <ErrorState error={list.error} onRetry={() => void list.refetch()} />
              ) : list.isPending ? (
                <LoadingState />
              ) : list.data.content.length ? (
                <ul className={styles.rows}>
                  {list.data.content.map((issue) => (
                    <li key={issue.issueKey}>
                      <IssueRow issue={issue} search={search.toString()} />
                    </li>
                  ))}
                </ul>
              ) : (
                <EmptyState />
              )}
            </div>
            {list.data && list.data.page.totalPages > 1 && (
              <nav className={styles.pager} aria-label="Issue Assist pages">
                <Pagination
                  size="small"
                  current={filters.page}
                  pageSize={list.data.page.size}
                  total={list.data.page.totalElements}
                  showSizeChanger={false}
                  onChange={setPage}
                />
              </nav>
            )}
          </>
        )}
      </section>
      <section className={styles.detailPane} aria-label="Issue details">
        {issueKey ? (
          <IssueAssistDetail key={issueKey} issueKey={issueKey} />
        ) : (
          <p className={styles.selectionHint}>Select an issue to view its details.</p>
        )}
      </section>
    </div>
  );
}

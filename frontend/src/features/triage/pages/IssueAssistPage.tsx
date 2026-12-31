import { WarningOutlined } from '@ant-design/icons';
import { Pagination } from 'antd';
import { useEffect, useRef } from 'react';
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
import { percentage } from '../lib/issue-assist-labels';

type IssueRowProps = { issue: IssueAssistSummary; search: string; onChoose: () => void };

function IssueRow({ issue, search, onChoose }: IssueRowProps) {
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
      onClick={onChoose}
    >
      <strong className={styles.issueTitle}>{issueSummary || issueKey}</strong>
      <div className={styles.muted}>
        {issueSummary ? issueKey : project.key} · {formatDateTime(createdAt)}
      </div>
      <div className={styles.rowMeta}>
        {outcome && <StatusTag status={outcome} />}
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
  const detailRef = useRef<HTMLElement>(null);

  // Where the panes stack, the detail is below the whole list (BUG-713).
  function showDetail() {
    if (window.matchMedia('(max-width: 760px)').matches) detailRef.current?.scrollIntoView?.();
  }

  useEffect(() => {
    if (issueKey) showDetail();
  }, [issueKey]);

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
      <section className={styles.listPane} aria-label="Issue Assist">
        <IssueAssistFilters
          filters={filters}
          projects={projects}
          onChange={(change) => setSearch((current) => updateIssueAssistFilters(current, change))}
        />
        {filters.range.valid && (
          <>
            <div className={styles.listBody} aria-busy={list.isPending}>
              {list.isError ? (
                <ErrorState
                  sectionName="Issue Assist"
                  error={list.error}
                  onRetry={() => void list.refetch()}
                />
              ) : list.isPending ? (
                <LoadingState />
              ) : list.data.content.length ? (
                <ul className={styles.rows}>
                  {list.data.content.map((issue) => (
                    <li key={issue.issueKey}>
                      <IssueRow issue={issue} search={search.toString()} onChoose={showDetail} />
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
      <section
        ref={detailRef}
        className={issueKey ? `${styles.detailPane} ${styles.chosen}` : styles.detailPane}
        aria-label="Issue details"
      >
        {issueKey ? (
          <IssueAssistDetail key={issueKey} issueKey={issueKey} />
        ) : (
          <EmptyState text="Select an issue to view its details." />
        )}
      </section>
    </div>
  );
}

import { WarningOutlined } from '@ant-design/icons';
import { Button } from 'antd';
import { useState } from 'react';
import { Link } from 'react-router';
import { isApiError, type IssueAssistDecision } from '@/shared/api';
import { useSession } from '@/shared/auth';
import { formatDateTime } from '@/shared/lib';
import { paths } from '@/shared/routing';
import { ConfirmDialog, EmptyState, ErrorState, LoadingState, StatusTag } from '@/shared/ui';
import { useIssueAssist, useIssueAssistActions } from '../hooks/useIssueAssist';
import {
  BEFORE_ISSUE_ASSIST,
  COMPLEX_REASON_LABELS,
  timelineText,
  WRONG_MARK_LABELS,
  percentage,
} from '../lib/issue-assist-labels';
import styles from './IssueAssist.module.css';
import { ReassignResolverDialog } from './ReassignResolverDialog';
import { WrongMarkDialog } from './WrongMarkDialog';

const ANSWER_LABELS: ReadonlyMap<string, string> = new Map([
  ['SOLVED', 'Solved'],
  ['NOT_SOLVED', 'Not solved'],
  ['REPORTER_REASON', 'Reason provided'],
]);

// Pending and historical issues have the same empty fields until classification finishes.
const PROCESSING_WINDOW_MS = 5 * 60_000;

export function UnclassifiedIssueLabel({ createdAt }: { createdAt: string }) {
  const [openedAt] = useState(Date.now);
  const age = openedAt - Date.parse(createdAt);
  return age >= 0 && age < PROCESSING_WINDOW_MS ? 'Processing' : BEFORE_ISSUE_ASSIST;
}

function jiraUrl(value: string | null) {
  if (!value) return null;
  try {
    const url = new URL(value);
    return url.protocol === 'https:' && !url.username && !url.password ? url.href : null;
  } catch {
    return null;
  }
}

export function IssueAssistDetail({ issueKey }: { issueKey: string }) {
  const apiIssueKey = encodeURIComponent(issueKey);
  const query = useIssueAssist(apiIssueKey);
  const { duplicate, reassign, wrongMark } = useIssueAssistActions(apiIssueKey);
  const { session } = useSession();
  const [reassignOpen, setReassignOpen] = useState(false);
  const [wrongMarkOpen, setWrongMarkOpen] = useState(false);
  const [duplicateDecision, setDuplicateDecision] = useState<
    IssueAssistDecision['decision'] | null
  >(null);

  if (query.isError) {
    const { error } = query;
    if (isApiError(error) && (error.status === 403 || error.status === 404)) return <EmptyState />;
    return (
      <ErrorState sectionName="Issue details" error={error} onRetry={() => void query.refetch()} />
    );
  }
  if (query.isPending) return <LoadingState />;

  const issue = query.data;
  const candidate = issue.possibleDuplicate;
  const isDismiss = duplicateDecision === 'DISMISS';
  const candidateUrl = jiraUrl(candidate?.jiraIssueUrl ?? null);
  const issueUrl = jiraUrl(issue.jiraIssueUrl);
  // AC-009.13: a Project Manager of this Project only; an issue from before Issue Assist was never handed over.
  const canReassign =
    issue.classification !== null &&
    (session?.projects ?? []).some(
      (project) =>
        project.projectId === issue.project.projectId &&
        project.roleInProject === 'PROJECT_MANAGER',
    );
  const timeline = issue.timeline.toSorted(
    (first, second) => Date.parse(first.at) - Date.parse(second.at),
  );

  function confirmDuplicateDecision() {
    if (!duplicateDecision || duplicate.isPending) return;
    duplicate.mutate(
      { issueKey: apiIssueKey, data: { decision: duplicateDecision } },
      { onSuccess: () => setDuplicateDecision(null) },
    );
  }

  return (
    <article className={styles.detail}>
      <header className={styles.detailHeader}>
        <div>
          <h2>{issue.issueSummary || issue.issueKey}</h2>
          {issue.issueSummary && <span className={styles.muted}>{issue.issueKey}</span>}
        </div>
        {issueUrl && (
          <a href={issueUrl} target="_blank" rel="noopener noreferrer">
            Open in Jira
          </a>
        )}
      </header>
      <div className={styles.detailBody}>
        <dl className={styles.detailsGrid}>
          <dt>Project</dt>
          <dd>{issue.project.key}</dd>
          <dt>Created</dt>
          <dd>{formatDateTime(issue.createdAt)}</dd>
          <dt>Classification</dt>
          <dd>
            {issue.classification ? <StatusTag status={issue.classification} /> : '—'}
            {issue.complexReason && (
              <span className={styles.muted}>{COMPLEX_REASON_LABELS[issue.complexReason]}</span>
            )}
          </dd>
          <dt>Confidence</dt>
          <dd>{percentage(issue.confidence)}</dd>
          <dt>Outcome</dt>
          <dd>
            {issue.outcome ? (
              <StatusTag status={issue.outcome} />
            ) : issue.classification ? (
              '—'
            ) : (
              <UnclassifiedIssueLabel createdAt={issue.createdAt} />
            )}
            {issue.resolverName && <span> · {issue.resolverName}</span>}
            {canReassign && (
              <Button type="link" size="small" onClick={() => setReassignOpen(true)}>
                Reassign
              </Button>
            )}
          </dd>
        </dl>
        {candidate && (
          <div className={styles.duplicate}>
            <span>
              <WarningOutlined aria-hidden /> Possible duplicate of{' '}
              {candidateUrl ? (
                <a href={candidateUrl} target="_blank" rel="noopener noreferrer">
                  {candidate.issueKey}
                </a>
              ) : (
                candidate.issueKey
              )}
              {candidate.similarity !== null && ` (${percentage(candidate.similarity)} similar)`}
            </span>
            {issue.actions.canDecideDuplicate && (
              <div className={styles.actions}>
                <Button
                  size="small"
                  disabled={duplicate.isPending}
                  onClick={() => setDuplicateDecision('DISMISS')}
                >
                  Not a duplicate
                </Button>
                <Button
                  size="small"
                  type="primary"
                  disabled={duplicate.isPending}
                  onClick={() => setDuplicateDecision('CONFIRM')}
                >
                  Confirm
                </Button>
              </div>
            )}
          </div>
        )}
        <section className={styles.section}>
          <h3>Suggested solution</h3>
          <p className={styles.solution}>{issue.suggestedSolution ?? '—'}</p>
        </section>
        <section className={styles.section}>
          <h3>Sources</h3>
          {issue.sources.length > 0 && (
            <ul className={styles.sourceList}>
              {issue.sources.map((source) => {
                const isTicket = source.type === 'TICKET';
                const id = encodeURIComponent(source.id);
                return (
                  <li key={`${source.type}:${source.id}`}>
                    <span className={styles.sourceKind}>{isTicket ? 'Ticket' : 'Wiki'}</span>
                    <Link to={isTicket ? paths.ticketDetail(id) : paths.wikiDocument(id)}>
                      {source.title}
                    </Link>
                    {source.similarity !== null && (
                      <span className={styles.similarity}>{percentage(source.similarity)}</span>
                    )}
                  </li>
                );
              })}
            </ul>
          )}
          {issue.restrictedSourceCount > 0 && (
            <p className={styles.muted}>{issue.restrictedSourceCount} restricted sources</p>
          )}
          {!issue.sources.length && issue.restrictedSourceCount === 0 && (
            <p className={styles.muted}>—</p>
          )}
        </section>
        <section className={styles.section}>
          <div className={styles.sectionHeader}>
            <h3>Wrong marks</h3>
            {issue.actions.canMarkWrong && (
              <Button size="small" danger onClick={() => setWrongMarkOpen(true)}>
                Mark as wrong
              </Button>
            )}
          </div>
          {issue.wrongMarks.length ? (
            <ul className={styles.wrongMarks}>
              {issue.wrongMarks.map((mark, index) => (
                <li key={`${mark.markedAt}:${index}`}>
                  {mark.resolverName && (
                    <>
                      <strong>{mark.resolverName}</strong> ·{' '}
                    </>
                  )}
                  {WRONG_MARK_LABELS[mark.reason]}{' '}
                  <span className={styles.muted}>· {formatDateTime(mark.markedAt)}</span>
                  {mark.text && <p className={styles.literal}>{mark.text}</p>}
                </li>
              ))}
            </ul>
          ) : (
            <p className={styles.muted}>—</p>
          )}
        </section>
        <section className={styles.section}>
          <h3 id="issue-assist-timeline">Timeline</h3>
          {timeline.length ? (
            <ol className={styles.timeline} aria-labelledby="issue-assist-timeline">
              {timeline.map((entry, index) => {
                const { label, reason } = timelineText(entry);
                return (
                  <li key={`${entry.at}:${index}`}>
                    <span>{label}</span>
                    {entry.actorName && <span> · {entry.actorName}</span>}
                    <time className={styles.muted} dateTime={entry.at}>
                      {' '}
                      · {formatDateTime(entry.at)}
                    </time>
                    {reason && (
                      <p className={styles.literal}>
                        {entry.type === 'ANSWERED' ? (ANSWER_LABELS.get(reason) ?? reason) : reason}
                      </p>
                    )}
                  </li>
                );
              })}
            </ol>
          ) : (
            <p className={styles.muted}>—</p>
          )}
        </section>
      </div>
      <ConfirmDialog
        isOpen={
          duplicateDecision !== null && Boolean(candidate) && issue.actions.canDecideDuplicate
        }
        code={isDismiss ? 'MSG_NEW_TRIAGE_2' : 'MSG_NEW_TRIAGE_1'}
        params={{ issue_key: issueKey, candidate_key: candidate?.issueKey ?? '' }}
        okText={isDismiss ? 'Not a duplicate' : 'Confirm'}
        isConfirming={duplicate.isPending}
        onConfirm={confirmDuplicateDecision}
        onCancel={() => setDuplicateDecision(null)}
      />
      {reassignOpen && canReassign && (
        <ReassignResolverDialog
          projectId={issue.project.projectId}
          isSubmitting={reassign.isPending}
          onClose={() => setReassignOpen(false)}
          onSubmit={(data, callbacks) =>
            reassign.mutate({ issueKey: apiIssueKey, data }, callbacks)
          }
        />
      )}
      <WrongMarkDialog
        isOpen={wrongMarkOpen && issue.actions.canMarkWrong}
        isSubmitting={wrongMark.isPending}
        onClose={() => setWrongMarkOpen(false)}
        onSubmit={(data, callbacks) => wrongMark.mutate({ issueKey: apiIssueKey, data }, callbacks)}
      />
    </article>
  );
}

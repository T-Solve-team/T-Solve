import { Descriptions, Flex, Typography } from 'antd';
import type { ReactNode } from 'react';
import type { ReviewTicketDetail, SolutionScope } from '@/shared/api';
import { formatDate, TICKET_SOURCE_LABELS } from '@/shared/lib';
import { msg } from '@/shared/messages';
import { StatusTag } from '@/shared/ui';
import { DetailSection } from './DetailSection';
import { ReviewDueDate } from './ReviewDueDate';
import styles from './ReviewTicketDetail.module.css';
import { VersionTag } from './VersionTag';

const SOLUTION_SCOPE_LABELS: Record<SolutionScope, string> = {
  DEPARTMENT: 'Department',
  COMPANY: 'Whole company',
  PROJECT: 'This Project only',
};

function safeReference(value: string | null): string | undefined {
  if (!value || /^[/\\]{2}/.test(value.trim())) return undefined;
  try {
    const url = new URL(value, window.location.origin);
    if (!['http:', 'https:'].includes(url.protocol)) return undefined;
    return /^https?:\/\//i.test(value) || url.origin === window.location.origin ? value : undefined;
  } catch {
    return undefined;
  }
}

function readableSize(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${Number((bytes / 1024).toFixed(1))} KB`;
  return `${Number((bytes / (1024 * 1024)).toFixed(1))} MB`;
}

function sourceReference(value: string | null | undefined): string | undefined {
  if (!value) return undefined;
  try {
    return ['http:', 'https:'].includes(new URL(value).protocol) ? value : undefined;
  } catch {
    return undefined;
  }
}

/**
 * Ticket Detail's content (AC-006.1): the Solution first, because it is what people come for, then the problem. The AI
 * check, the Evidence and the facts about the ticket stand beside them; a small screen has one column.
 */
export function ReviewTicketContent({
  ticket,
  renderSolutionScope,
  aside,
  timeZone,
}: {
  ticket: ReviewTicketDetail;
  /** The Workspace's zone, which decides "Due today" (AC-001.9). */
  timeZone?: string;
  renderSolutionScope?: (scope: SolutionScope) => ReactNode;
  /** Shown above the facts, e.g. the AI check. */
  aside?: ReactNode;
}) {
  const sourceHref = sourceReference(ticket.sourceLink);
  const isUpdate = ticket.source === 'UPDATE' && ticket.version !== undefined;
  const replaced = ticket.versions?.find((v) => v.ticketId === ticket.replacesTicketId);
  const solutionParts: [string, string | null][] = [
    ['Symptoms', ticket.solution.symptoms],
    ['Root cause', ticket.solution.rootCause],
    ['Resolution steps', ticket.solution.resolutionSteps],
    ['Workaround', ticket.solution.workaround],
    ['Scope', ticket.solution.scope],
  ];
  return (
    <Flex vertical gap="large" className={styles.content}>
      <Flex vertical gap="small">
        <Typography.Title level={2} className={styles.title}>
          {ticket.title}
        </Typography.Title>
        <Flex align="center" gap="small" wrap>
          <span className={styles.ticketId}>{ticket.sourceTicketId}</span>
          <StatusTag status={ticket.status} />
          {isUpdate && ticket.version !== undefined && (
            <VersionTag
              version={ticket.version}
              replacesTicketId={ticket.replacesTicketId}
              replacesVersion={replaced?.version}
            />
          )}
          <Typography.Text type="secondary">{ticket.project.name}</Typography.Text>
          <Typography.Text type="secondary">
            Used {ticket.useCount} {ticket.useCount === 1 ? 'time' : 'times'}
          </Typography.Text>
        </Flex>
        {ticket.source !== 'SOLUTION_FORM' &&
          ticket.source !== 'UPDATE' &&
          ticket.status === 'PUBLISHED' && (
            <p role="note" className={styles.note}>
              {msg('MSG18')}
            </p>
          )}
      </Flex>
      <div className={styles.layout}>
        <Flex vertical gap="large" className={styles.main}>
          <DetailSection title="Solution" className={styles.solution}>
            {ticket.lastReviewComment && (
              <div className={styles.comment}>
                <Typography.Title level={3}>Review comment</Typography.Title>
                <p className={styles.text}>{ticket.lastReviewComment}</p>
              </div>
            )}
            <ol className={styles.parts}>
              {solutionParts.map(([name, value], index) => (
                <li key={name} className={`${styles.part} ${value ? '' : styles.emptyPart}`}>
                  <span aria-hidden className={styles.number}>
                    {index + 1}
                  </span>
                  <div>
                    <h3 className={styles.partName}>{name}</h3>
                    <p className={styles.partText}>{value || '—'}</p>
                  </div>
                </li>
              ))}
            </ol>
          </DetailSection>
          <DetailSection title="Description" className={styles.description}>
            <p className={styles.text}>{ticket.description}</p>
          </DetailSection>
        </Flex>
        <Flex vertical gap="large" className={styles.side}>
          {aside && <div className={styles.aiCheck}>{aside}</div>}
          <DetailSection title="Evidence" className={styles.evidenceSection}>
            <EvidenceList evidence={ticket.evidence} />
          </DetailSection>
          <DetailSection title="Details" className={styles.details}>
            <Descriptions
              column={1}
              colon={false}
              classNames={{ label: styles.detailName }}
              items={[
                { key: 'project', label: 'Project', children: ticket.project.name },
                {
                  key: 'department',
                  label: 'Department',
                  children: ticket.department?.name ?? '—',
                },
                ...(ticket.solutionScope
                  ? [
                      {
                        key: 'solutionScope',
                        label: 'Visible to',
                        children: renderSolutionScope
                          ? renderSolutionScope(ticket.solutionScope)
                          : SOLUTION_SCOPE_LABELS[ticket.solutionScope],
                      },
                    ]
                  : []),
                ...(ticket.version !== undefined
                  ? [{ key: 'version', label: 'Version', children: `Version ${ticket.version}` }]
                  : []),
                { key: 'author', label: 'Author', children: ticket.authorName ?? '—' },
                ...(ticket.status === 'PENDING_REVIEW'
                  ? [
                      {
                        key: 'due',
                        label: 'Review due date',
                        children: ticket.reviewDueDate ? (
                          <ReviewDueDate value={ticket.reviewDueDate} timeZone={timeZone} />
                        ) : (
                          '—'
                        ),
                      },
                    ]
                  : []),
                {
                  key: 'resolved',
                  label: 'Resolved date',
                  children: formatDate(ticket.resolvedDate) || '—',
                },
                { key: 'source', label: 'Source', children: TICKET_SOURCE_LABELS[ticket.source] },
                {
                  key: 'sourceLink',
                  label: 'Source link',
                  children: sourceHref ? (
                    <a href={sourceHref} target="_blank" rel="noopener noreferrer">
                      {ticket.sourceLink}
                    </a>
                  ) : (
                    (ticket.sourceLink ?? '—')
                  ),
                },
              ]}
            />
          </DetailSection>
        </Flex>
      </div>
    </Flex>
  );
}

function EvidenceList({ evidence }: { evidence: ReviewTicketDetail['evidence'] }) {
  if (evidence.length === 0) {
    return <Typography.Text type="secondary">No Evidence files.</Typography.Text>;
  }
  return (
    <ul className={styles.evidence}>
      {evidence.map((file) => {
        const href = safeReference(file.url);
        return (
          <li key={file.id}>
            {href ? (
              <a href={href} target="_blank" rel="noopener noreferrer">
                {file.filename}
              </a>
            ) : (
              <span>{file.filename}</span>
            )}{' '}
            <span>({readableSize(file.sizeBytes)})</span>
          </li>
        );
      })}
    </ul>
  );
}

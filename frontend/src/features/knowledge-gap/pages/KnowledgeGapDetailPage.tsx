/** Knowledge gap detail — knowledge-gap STORY-010 (AC-003.5, AC-010.4–AC-010.9). */
import { ArrowLeftOutlined } from '@ant-design/icons';
import { Alert, Button, Descriptions, Flex, Typography, type DescriptionsProps } from 'antd';
import { useCallback, useState, type ReactNode } from 'react';
import { Link, useNavigate, useParams, useSearchParams } from 'react-router';
import {
  KnowledgeGapStatus,
  type KnowledgeGapDetail,
  type KnowledgeGapExample,
  type KnowledgeGapExampleKind,
  type KnowledgeGapLink,
  type KnowledgeGapLinkType,
} from '@/shared/api';
import { useSession } from '@/shared/auth';
import { formatDate, formatDateTime } from '@/shared/lib';
import { paths, type GapToSolve } from '@/shared/routing';
import { EmptyState, ErrorState, LoadingState, SectionCard, StatusTag } from '@/shared/ui';
import { AssignKnowledgeGapModal } from '../components/AssignKnowledgeGapModal';
import { CloseKnowledgeGapModal } from '../components/CloseKnowledgeGapModal';
import { RenameKnowledgeGapModal } from '../components/RenameKnowledgeGapModal';
import { useKnowledgeGapDetail } from '../hooks/useKnowledgeGapDetail';
import styles from './KnowledgeGapDetailPage.module.css';

const EXAMPLE_KIND_LABELS: Record<KnowledgeGapExampleKind, string> = {
  CHATBOT_WEB: 'Chatbot (Web)',
  CHATBOT_JIRA_APP: 'Chatbot (Jira App)',
  ISSUE: 'Issue',
};

const LINK_TYPE_LABELS: Record<KnowledgeGapLinkType, string> = {
  SOLUTION: 'Solution',
  WIKI_PAGE: 'Wiki page',
};

function Badge({ children }: { children: string }) {
  return <span className={styles.badge}>{children}</span>;
}

function linkDestination(link: KnowledgeGapLink): string {
  return link.type === 'SOLUTION' ? paths.ticketDetail(link.id) : paths.wikiDocument(link.id);
}

function KnowledgeGapLinkValue({ link }: { link: KnowledgeGapLink }) {
  const { hasAnyRole } = useSession();
  // Ticket Detail refuses a user who is only a Knowledge Manager (AC-010.4).
  const mayOpen = link.type !== 'SOLUTION' || hasAnyRole(['TICKET_RESOLVER', 'PROJECT_MANAGER']);
  return (
    <Flex gap="small" align="center" wrap>
      <Badge>{LINK_TYPE_LABELS[link.type]}</Badge>
      {mayOpen ? <Link to={linkDestination(link)}>{link.title}</Link> : <span>{link.title}</span>}
    </Flex>
  );
}

function detailItems(gap: KnowledgeGapDetail): NonNullable<DescriptionsProps['items']> {
  return [
    {
      key: 'status',
      label: 'Status',
      children: (
        <Flex gap="small" align="center" wrap>
          <StatusTag status={gap.status} />
          {gap.reopened && <StatusTag status="REOPENED" />}
        </Flex>
      ),
    },
    {
      key: 'department',
      label: 'Department',
      children: gap.department ? gap.department.name : 'No Department',
    },
    {
      key: 'signalCountLast30Days',
      label: 'Signals (last 30 days)',
      children: gap.signalCountLast30Days,
    },
    {
      key: 'signalCount',
      label: 'Total signals',
      children: gap.signalCount,
    },
    {
      key: 'lastSignalAt',
      label: 'Last signal',
      children: formatDateTime(gap.lastSignalAt),
    },
    {
      key: 'createdAt',
      label: 'Created',
      children: formatDateTime(gap.createdAt),
    },
    {
      key: 'assignee',
      label: 'Assignee',
      children: gap.assignee ? gap.assignee.name : '—',
    },
    {
      key: 'dueDate',
      label: 'Due date',
      children: gap.dueDate ? (
        <Flex gap="small" align="center" wrap>
          <span>{formatDate(gap.dueDate)}</span>
          {gap.overdue && <StatusTag status="OVERDUE" />}
        </Flex>
      ) : (
        '—'
      ),
    },
    ...(gap.closedAt
      ? [{ key: 'closedAt', label: 'Closed at', children: formatDateTime(gap.closedAt) }]
      : []),
    ...(gap.closedBy ? [{ key: 'closedBy', label: 'Closed by', children: gap.closedBy }] : []),
    ...(gap.link
      ? [{ key: 'link', label: 'Link', children: <KnowledgeGapLinkValue link={gap.link} /> }]
      : []),
    ...(gap.reopenedAt
      ? [{ key: 'reopenedAt', label: 'Last reopened', children: formatDateTime(gap.reopenedAt) }]
      : []),
    ...(gap.previousLink
      ? [
          {
            key: 'previousLink',
            label: 'Previous link',
            children: <KnowledgeGapLinkValue link={gap.previousLink} />,
          },
        ]
      : []),
  ];
}

function ExampleItem({ example }: { example: KnowledgeGapExample }) {
  const occurredAt = formatDateTime(example.occurredAt);
  return (
    <li className={styles.exampleItem}>
      <Flex vertical gap="small">
        <Flex gap="small" align="center" wrap>
          <Badge>{EXAMPLE_KIND_LABELS[example.kind]}</Badge>
          {example.kind === 'ISSUE' && example.issueKey && (
            <Link to={paths.issueAssistDetail(example.issueKey)}>{example.issueKey}</Link>
          )}
          <Typography.Text type="secondary">{occurredAt}</Typography.Text>
        </Flex>
        <p className={styles.exampleText}>{example.text}</p>
      </Flex>
    </li>
  );
}

/** The sticky bar of Ticket Detail: the way back on the left, the actions on the right. */
function TopBar({ children }: { children?: ReactNode }) {
  /** A control that takes the focus must scroll to below the sticky bar, whose height changes with its wrapping. */
  const clearTheBar = useCallback((bar: HTMLDivElement) => {
    const page = document.documentElement;
    const observer = new ResizeObserver(() => {
      page.style.scrollPaddingTop = `${bar.offsetHeight}px`;
    });
    observer.observe(bar);
    return () => {
      observer.disconnect();
      page.style.scrollPaddingTop = '';
    };
  }, []);

  return (
    <Flex
      ref={clearTheBar}
      className={styles.bar}
      justify="space-between"
      align="center"
      gap="middle"
      wrap
    >
      <Link to={paths.knowledgeGaps}>
        <ArrowLeftOutlined aria-hidden /> Back to Knowledge gaps
      </Link>
      {children}
    </Flex>
  );
}

function KnowledgeGapDetailContent({ gap }: { gap: KnowledgeGapDetail }) {
  const { session, hasAnyRole } = useSession();
  const [isAssignOpen, setAssignOpen] = useState(false);
  const [isRenameOpen, setRenameOpen] = useState(false);
  const navigate = useNavigate();
  // Back from publishing the Solution: the link is the only step left (AC-010.11).
  const [searchParams] = useSearchParams();
  const [isCloseOpen, setCloseOpen] = useState(searchParams.get('close') === 'true');

  const canManage = hasAnyRole(['PROJECT_MANAGER', 'KNOWLEDGE_MANAGER']);
  const isAssignee = Boolean(session && gap.assignee?.id === session.user.id);
  const isOpenTopic = gap.status === KnowledgeGapStatus.OPEN;
  const canAssign = canManage && isOpenTopic;
  const canRename = canManage;
  const canClose = isOpenTopic && (canManage || isAssignee);
  const canPublish = isOpenTopic && hasAnyRole(['PROJECT_MANAGER']);
  const canUpload = isOpenTopic && hasAnyRole(['KNOWLEDGE_MANAGER']);
  const hasActions = canAssign || canRename || canClose;
  // A Ticket Resolver writes Solutions in Jira, on the issue itself.
  const writesInJira = isOpenTopic && !canManage && hasAnyRole(['TICKET_RESOLVER']);
  const exampleIssue = gap.examples.find((example) => example.issueKey)?.issueKey;

  function writeSolution() {
    const gapToSolve: GapToSolve = {
      id: gap.id,
      title: gap.title,
      example: gap.examples[0]?.text ?? '',
    };
    void navigate(`${paths.importTickets}?tab=manual`, { state: { gapToSolve } });
  }

  return (
    <Flex vertical gap="large" className={styles.content}>
      <TopBar>
        {hasActions && (
          <div className={styles.actions}>
            {canPublish && <Button onClick={writeSolution}>Write Solution</Button>}
            {canUpload && (
              <Button onClick={() => void navigate(paths.wikiUpload)}>Upload document</Button>
            )}
            {canRename && <Button onClick={() => setRenameOpen(true)}>Rename</Button>}
            {canClose && (
              <Button type={canAssign ? undefined : 'primary'} onClick={() => setCloseOpen(true)}>
                Close
              </Button>
            )}
            {canAssign && (
              <Button type="primary" onClick={() => setAssignOpen(true)}>
                Assign
              </Button>
            )}
          </div>
        )}
      </TopBar>
      <Typography.Title level={2} className={styles.title}>
        {gap.title}
      </Typography.Title>
      {writesInJira && (
        <Alert
          type="info"
          showIcon
          title="Write the Solution on a Jira issue about this question: open the issue in Jira and use the T-Solve panel. Once it is published, link it here."
          action={
            exampleIssue && (
              <Link to={paths.issueAssistDetail(exampleIssue)}>Open {exampleIssue}</Link>
            )
          }
        />
      )}
      <section aria-label="Details">
        <SectionCard title="Details">
          <Descriptions column={1} items={detailItems(gap)} />
        </SectionCard>
      </section>
      {gap.examples.length > 0 && (
        <SectionCard title="Examples">
          <ul aria-label="Examples" className={styles.examples}>
            {gap.examples.map((example, index) => (
              <ExampleItem
                key={`${example.kind}-${example.occurredAt}-${example.issueKey ?? ''}-${index}`}
                example={example}
              />
            ))}
          </ul>
        </SectionCard>
      )}
      {canManage && (
        <>
          <AssignKnowledgeGapModal
            timeZone={session?.timeZone}
            gap={gap}
            isOpen={isAssignOpen}
            onClose={() => setAssignOpen(false)}
          />
          <RenameKnowledgeGapModal
            gap={gap}
            isOpen={isRenameOpen}
            onClose={() => setRenameOpen(false)}
          />
        </>
      )}
      {(canManage || isAssignee) && (
        <CloseKnowledgeGapModal
          gap={gap}
          isOpen={isCloseOpen && canClose}
          onClose={() => setCloseOpen(false)}
        />
      )}
    </Flex>
  );
}

export function KnowledgeGapDetailPage() {
  const { gapId = '' } = useParams();
  const detail = useKnowledgeGapDetail(gapId);

  if (gapId && detail.data && !detail.isError) {
    return <KnowledgeGapDetailContent gap={detail.data} />;
  }

  let content: ReactNode;
  if (!gapId) {
    content = <EmptyState code="MSG04" />;
  } else if (detail.isPending) {
    content = <LoadingState />;
  } else if (detail.error?.status === 404) {
    content = <EmptyState code="MSG04" />;
  } else if (detail.isError) {
    content = <ErrorState error={detail.error} onRetry={() => void detail.refetch()} />;
  }

  return (
    <Flex vertical gap="large">
      <TopBar />
      {content}
    </Flex>
  );
}

export default KnowledgeGapDetailPage;

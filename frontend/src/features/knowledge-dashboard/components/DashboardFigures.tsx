import { Alert, Flex, Typography } from 'antd';
import dayjs from 'dayjs';
import type { KnowledgeDashboard } from '@/shared/api';
import { formatDateTime } from '@/shared/lib';
import { msg } from '@/shared/messages';
import { EmptyState, SectionCard, StatCard } from '@/shared/ui';
import { dashboardFormulas, dashboardMessages } from '../catalog';
import styles from './DashboardFigures.module.css';
import { FormulaList } from './FormulaList';
import { IssueAssistSection } from './IssueAssistSection';
import { SolutionStatusSection } from './OutcomesSection';
import { RateFigure } from './RateFigure';
import { TimeSavedSection } from './TimeSavedSection';

type FigureGroup = 'issueAssist' | 'chatbot' | 'freshness' | 'knowledgeGaps' | 'outcomes';
export type DashboardFiguresProps = {
  [Group in FigureGroup]?: KnowledgeDashboard[Group] | null;
} & { projectScope?: 'Department' | 'Workspace' };

export function DashboardFigures({
  issueAssist,
  chatbot,
  freshness,
  knowledgeGaps,
  outcomes,
  projectScope,
}: DashboardFiguresProps) {
  const latestRun = freshness?.lastSuccessAt;
  const {
    MSG_NEW_DASHBOARD_2: asOfMessage,
    MSG_NEW_DASHBOARD_3: failedMessage,
    MSG_NEW_DASHBOARD_4: noRun,
  } = dashboardMessages;
  const asOf = formatDateTime(latestRun);
  const runNote = asOf ? asOfMessage(asOf) : undefined;
  const scopeNote = projectScope && dashboardMessages.projectScope(projectScope);

  return (
    <Flex vertical gap="middle">
      {freshness && (
        <Alert
          type={freshness.lastRunFailed ? 'warning' : 'info'}
          showIcon
          title={runNote ? (freshness.lastRunFailed ? failedMessage(asOf) : runNote) : noRun}
        />
      )}
      <div className={styles.primaryGrid}>
        <IssueAssistSection issueAssist={issueAssist} />
        <section aria-label="Resolution time">
          <TimeSavedSection issueAssist={issueAssist} latestRun={latestRun} runNote={runNote} />
        </section>
      </div>
      <div className={styles.secondaryGrid}>
        <section aria-label="Chatbot">
          <SectionCard title="Chatbot">
            <Flex vertical gap="middle">
              {scopeNote && <Typography.Text type="secondary">{scopeNote}</Typography.Text>}
              {!chatbot || latestRun === undefined ? (
                <EmptyState />
              ) : latestRun === null ? (
                <Typography.Text>{noRun}</Typography.Text>
              ) : (
                <>
                  <RateFigure
                    label={dashboardFormulas.deflection.label}
                    rate={chatbot.deflection}
                  />
                  <Typography.Text type="secondary">{runNote}</Typography.Text>
                  {chatbot.countedThrough && (
                    <Typography.Text type="secondary">
                      {dashboardMessages.countedThrough(
                        dayjs(chatbot.countedThrough).format('DD/MM/YYYY'),
                      )}
                    </Typography.Text>
                  )}
                  {chatbot.deflection.value !== null && <FormulaList formulas={['deflection']} />}
                </>
              )}
            </Flex>
          </SectionCard>
        </section>
        <SolutionStatusSection outcomes={outcomes} />
        <section aria-label="Knowledge gaps">
          <SectionCard title="Knowledge gaps">
            <Flex vertical gap="small">
              {scopeNote && <Typography.Text type="secondary">{scopeNote}</Typography.Text>}
              {knowledgeGaps ? (
                <StatCard label="Open topics" value={knowledgeGaps.openTopics ?? msg('MSG04')} />
              ) : (
                <EmptyState />
              )}
            </Flex>
          </SectionCard>
        </section>
      </div>
    </Flex>
  );
}

import { Descriptions, Flex, Typography } from 'antd';
import type { ProjectSummaryResponse } from '@/shared/api';
import { SectionCard, StatusTag } from '@/shared/ui';
import { waitingReasonText } from './waitingReasonText';

function renderProjectState(project: ProjectSummaryResponse) {
  if (project.state === 'ACTIVE' || project.state === 'REMOVED') {
    return <StatusTag status={project.state} />;
  }
  const reason = waitingReasonText(project.waitingReason, project.membersSource);
  return (
    <Flex vertical>
      <Typography.Text type="warning">Waiting to complete</Typography.Text>
      {reason && <Typography.Text type="secondary">{reason}</Typography.Text>}
    </Flex>
  );
}

/** 3.2 Project Detail — read-only header (AC-001.5, AC-015.6). */
export function ProjectHeader({ project }: { project: ProjectSummaryResponse }) {
  const title = project.jiraProjectName
    ? `${project.jiraProjectKey} — ${project.jiraProjectName}`
    : project.jiraProjectKey;
  return (
    <SectionCard>
      <Descriptions
        column={2}
        items={[
          { key: 'project', label: 'Jira project', children: title },
          { key: 'department', label: 'Department', children: project.departmentName ?? '' },
          {
            key: 'managers',
            label: 'Project Managers',
            children: project.projectManagers.join(', '),
          },
          { key: 'state', label: 'State', children: renderProjectState(project) },
        ]}
      />
    </SectionCard>
  );
}

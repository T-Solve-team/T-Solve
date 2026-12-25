import { Flex, Tooltip, Typography } from 'antd';
import type { WorkspaceFlag } from '@/shared/api';
import { reasonText } from '../hooks/workspace-load';

/** Only Failing is red and Heavy amber; the other two use the plain text colour. */
const FLAGS = {
  FAILING: { label: 'Failing', type: 'danger' },
  HEAVY: { label: 'Heavy', type: 'warning' },
  UNKNOWN: { label: 'Unknown', type: undefined },
  JIRA_NOT_CONNECTED: { label: 'Jira not connected', type: undefined },
} as const;

/** The flags of one Workspace; the pointer on a flag shows each reason with value and limit (AC-007.4). */
export function HealthFlags({ flags }: { flags: readonly WorkspaceFlag[] }) {
  if (flags.length === 0) return <Typography.Text type="secondary">No problem</Typography.Text>;
  return (
    <Flex gap="small" wrap>
      {flags.map((flag) => (
        <Tooltip key={flag.kind} title={flag.reasons.map(reasonText).join('; ')}>
          <Typography.Text type={FLAGS[flag.kind].type} strong tabIndex={0}>
            {FLAGS[flag.kind].label}
          </Typography.Text>
        </Tooltip>
      ))}
    </Flex>
  );
}

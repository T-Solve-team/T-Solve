import { Flex, Tooltip, Typography } from 'antd';
import type { WorkspaceFlag } from '@/shared/api';
import { reasonText } from '../hooks/workspace-load';

const LABELS = { FAILING: 'Failing', HEAVY: 'Heavy' } as const;

/** The flags of one Workspace; the pointer on a flag shows each reason with value and limit (AC-007.4). */
export function HealthFlags({ flags }: { flags: readonly WorkspaceFlag[] }) {
  if (flags.length === 0) return <Typography.Text type="secondary">No problem</Typography.Text>;
  return (
    <Flex gap="small">
      {flags.map((flag) => (
        <Tooltip key={flag.kind} title={flag.reasons.map(reasonText).join('; ')}>
          <Typography.Text
            type={flag.kind === 'FAILING' ? 'danger' : 'warning'}
            strong
            tabIndex={0}
          >
            {LABELS[flag.kind]}
          </Typography.Text>
        </Tooltip>
      ))}
    </Flex>
  );
}

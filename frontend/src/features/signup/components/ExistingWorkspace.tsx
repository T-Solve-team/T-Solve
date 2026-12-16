import { Button, Flex, Typography } from 'antd';
import { TEXTS } from '../lib/texts';

/** The company already has a Workspace: no way on with the sign-up (AC-001.12). */
export function ExistingWorkspace({ site }: { site: string }) {
  return (
    <Flex vertical gap="middle" align="start">
      <Typography.Text>{TEXTS.existing(site)}</Typography.Text>
      <Button type="primary" href={site}>
        Open Workspace
      </Button>
    </Flex>
  );
}

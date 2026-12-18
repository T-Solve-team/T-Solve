import { Typography } from 'antd';

type FromJiraLabelProps = { id?: string };

/** AC-014.2: marks a field that the Jira synchronisation owns. */
export function FromJiraLabel({ id }: FromJiraLabelProps) {
  return (
    <Typography.Text id={id} type="secondary">
      From Jira
    </Typography.Text>
  );
}

import { Typography } from 'antd';

type FromJiraLabelProps = {
  id?: string;
  /** The Roles follow from the Projects while no Jira project role is mapped (decision ID20). */
  source?: 'Jira' | 'Projects';
};

/** AC-014.2: marks a field that the Admin does not change here, with where it comes from. */
export function FromJiraLabel({ id, source = 'Jira' }: FromJiraLabelProps) {
  return (
    <Typography.Text id={id} type="secondary">
      From {source}
    </Typography.Text>
  );
}

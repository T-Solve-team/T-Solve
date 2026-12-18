import { Flex, Typography } from 'antd';
import { UserAccountDeactivationReason, UserAccountSource, type UserAccount } from '@/shared/api';

type UserMarksProps = {
  user: Pick<UserAccount, 'source' | 'departmentConflict' | 'handoverOpen' | 'deactivationReason'>;
};

/** STORY-014 marks (AC-014.3, AC-014.4) shown beside an Account in the User List and User Detail. */
export function UserMarks({ user }: UserMarksProps) {
  const marks = [
    user.departmentConflict && 'Department conflict',
    user.handoverOpen && 'Hand-over open',
    user.deactivationReason === UserAccountDeactivationReason.REMOVED_FROM_JIRA &&
      'Removed from Jira',
    user.source === UserAccountSource.T_SOLVE && 'Added by hand',
  ].filter((mark) => typeof mark === 'string');
  if (!marks.length) return null;
  return (
    <Flex gap="small" wrap>
      {marks.map((mark) => (
        <Typography.Text key={mark} type="secondary">
          {mark}
        </Typography.Text>
      ))}
    </Flex>
  );
}

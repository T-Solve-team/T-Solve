import { Typography } from 'antd';
import { UserAccountDeactivationReason, UserAccountSource, type UserAccount } from '@/shared/api';
import styles from './UserScreens.module.css';

type UserMarksProps = {
  user: Pick<UserAccount, 'source' | 'handoverOpen' | 'deactivationReason'>;
};

/** STORY-014 marks (AC-014.3, AC-014.4) shown beside an Account in the User List and User Detail. */
export function UserMarks({ user }: UserMarksProps) {
  const marks = [
    user.handoverOpen && 'Hand-over open',
    user.deactivationReason === UserAccountDeactivationReason.REMOVED_FROM_JIRA &&
      'Removed from Jira',
    user.source === UserAccountSource.T_SOLVE && 'Added by hand',
  ].filter((mark) => typeof mark === 'string');
  return marks.map((mark) => (
    <Typography.Text key={mark} type="secondary" className={styles.mark}>
      {mark}
    </Typography.Text>
  ));
}

import { Result } from 'antd';
import { Link } from 'react-router';
import { msg } from '@/shared/messages';
import styles from './ErrorPages.module.css';

/** Shown in place (URL unchanged) when the signed-in role may not open a screen (guideline 08 §3). */
export function ForbiddenPage() {
  return (
    <Result
      // The 403 and 404 statuses always draw antd's picture.
      status="info"
      icon={null}
      classNames={{
        root: styles.root,
        title: styles.code,
        subTitle: styles.message,
        extra: styles.extra,
      }}
      title="403"
      subTitle={msg('MSG08')}
      extra={<Link to="/">Go to the start page</Link>}
    />
  );
}

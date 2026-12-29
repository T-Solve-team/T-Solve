import { Result } from 'antd';
import { Link } from 'react-router';
import { errorPageStyles as styles } from '@/shared/ui';

/**
 * Unknown path. The SRS has no MSG code for "page not found", so this text is not from the catalog —
 * open point for the SRS owner (replace with the MSG code once one exists).
 */
export function NotFoundPage() {
  return (
    <Result
      status="info"
      icon={null}
      classNames={{
        root: styles.root,
        title: styles.code,
        subTitle: styles.message,
        extra: styles.extra,
      }}
      title="404"
      subTitle="This page does not exist."
      extra={<Link to="/">Go to the start page</Link>}
    />
  );
}

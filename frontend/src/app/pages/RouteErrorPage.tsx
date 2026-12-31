import { ExclamationCircleOutlined } from '@ant-design/icons';
import { Button, Result } from 'antd';
import { msg } from '@/shared/messages';
import { errorPageStyles as styles } from '@/shared/ui';

/** Reload the requested URL on retry so a stale lazy import picks up the current deployment. */
export function RouteErrorPage() {
  return (
    <Result
      status="info"
      icon={<ExclamationCircleOutlined />}
      classNames={{
        root: styles.root,
        icon: `${styles.icon} ${styles.error}`,
        title: styles.sentence,
        extra: styles.extra,
      }}
      title={msg('MSG06')}
      extra={
        <Button type="primary" onClick={() => window.location.reload()}>
          Try again
        </Button>
      }
    />
  );
}

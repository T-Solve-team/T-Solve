import { ExclamationCircleOutlined } from '@ant-design/icons';
import { Result } from 'antd';
import { msg } from '@/shared/messages';
import { errorPageStyles as styles } from '@/shared/ui';

/** Unexpected error while rendering a route: MSG06 (guideline 06 §6). */
export function RouteErrorPage() {
  return (
    <Result
      status="info"
      icon={<ExclamationCircleOutlined />}
      classNames={{
        root: styles.root,
        icon: `${styles.icon} ${styles.error}`,
        title: styles.sentence,
      }}
      title={msg('MSG06')}
    />
  );
}

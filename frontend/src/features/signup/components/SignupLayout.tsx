import { Flex, Typography } from 'antd';
import { Outlet } from 'react-router';
import { SectionCard } from '@/shared/ui';
import { TEXTS } from '../lib/texts';
import styles from './SignupLayout.module.css';

/** The public sign-up page on the base domain: one card, one step at a time. */
export function SignupLayout() {
  return (
    <Flex justify="center" className={styles.page}>
      <div className={styles.card}>
        <SectionCard>
          <Flex vertical gap="large">
            <Typography.Title level={1}>{TEXTS.title}</Typography.Title>
            <Outlet />
          </Flex>
        </SectionCard>
      </div>
    </Flex>
  );
}

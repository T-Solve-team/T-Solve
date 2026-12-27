import { InboxOutlined } from '@ant-design/icons';
import { Flex, Typography } from 'antd';
import type { ReactNode } from 'react';
import { msg, type MsgCode, type MsgParams } from '@/shared/messages';
import styles from './States.module.css';

type EmptyStateProps = {
  /** The screen's empty message (SRS); MSG04 "No results found." when the SRS names none. */
  code?: MsgCode;
  params?: MsgParams;
  /** Says what is empty when no message code fits ("No files attached."); replaces `code`. */
  text?: string;
  /** The next step, usually one or two buttons ("Clear filters"). */
  action?: ReactNode;
};

/** Figma "Web/Empty & Loading" Kind=Empty. */
export function EmptyState({ code = 'MSG04', params, text, action }: EmptyStateProps) {
  return (
    <Flex vertical align="center" justify="center" gap={12} className={styles.state}>
      <InboxOutlined className={styles.emptyIcon} aria-hidden />
      <Typography.Text type="secondary" className={styles.message}>
        {text ?? msg(code, params)}
      </Typography.Text>
      {action}
    </Flex>
  );
}

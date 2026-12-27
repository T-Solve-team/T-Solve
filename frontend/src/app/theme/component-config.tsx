import { LoadingOutlined } from '@ant-design/icons';
import type { ConfigProviderProps } from 'antd';
import styles from './components.module.css';

/** The part of the "Service manual" style that antd takes as props, not as tokens (guideline 07 §2). */
export const componentConfig = {
  spin: { indicator: <LoadingOutlined spin /> },
  tabs: { classNames: { item: styles.tab } },
  segmented: { className: styles.segmented },
} satisfies ConfigProviderProps;

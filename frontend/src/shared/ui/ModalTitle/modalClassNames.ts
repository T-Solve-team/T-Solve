import styles from './ModalTitle.module.css';

const frame = { container: styles.container, footer: styles.footer };

/** Internal to shared/ui: the look of every popup, for antd's `classNames`. */
export const modalClassNames = { ...frame, header: styles.header, body: styles.body };

/** ConfirmDialog: its title is the question itself and it has no body. */
export const questionClassNames = { ...frame, header: styles.question };

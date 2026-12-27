import { ExclamationCircleFilled } from '@ant-design/icons';
import type { ReactNode } from 'react';
import styles from './ModalTitle.module.css';

/** Figma "Web/Modal Header" kinds: Form (title only), Confirm (warning icon), Danger (error icon). */
export type ModalKind = 'form' | 'confirm' | 'danger';

type ModalTitleProps = {
  kind: ModalKind;
  /** The title is a whole sentence (the message of ConfirmDialog): reading text, not the heading font. */
  isQuestion?: boolean;
  children: ReactNode;
};

/** Internal to shared/ui: the title row of ConfirmDialog, FormModal and DetailModal. */
export function ModalTitle({ kind, isQuestion = false, children }: ModalTitleProps) {
  return (
    <span className={styles.title}>
      {kind !== 'form' && (
        <ExclamationCircleFilled
          className={kind === 'danger' ? styles.danger : styles.warning}
          aria-hidden
        />
      )}
      {isQuestion ? children : <span className={styles.name}>{children}</span>}
    </span>
  );
}

import { Button, Modal } from 'antd';
import type { ReactNode } from 'react';
import { modalClassNames, ModalTitle } from '../ModalTitle';
import { useRestoreFocus } from '../useRestoreFocus';

type DetailModalProps = {
  isOpen: boolean;
  /** The SRS popup name, e.g. "Import Ticket Preview". */
  title: string;
  /** Figma frame width; antd's default is 520 (guideline 07, decision FE-35: the screen wins). */
  width?: number;
  onClose: () => void;
  /** Footer buttons in place of the single Close button, e.g. Close and Edit of a view-then-edit popup. */
  footer?: ReactNode;
  children: ReactNode;
};

/**
 * A read-only popup (D15): Figma "Web/Modal Header" (Form kind) + content + one Close button.
 * For a popup that submits something, use FormModal.
 */
export function DetailModal({ isOpen, title, width, onClose, footer, children }: DetailModalProps) {
  useRestoreFocus(isOpen);
  return (
    <Modal
      open={isOpen}
      centered
      classNames={modalClassNames}
      title={<ModalTitle kind="form">{title}</ModalTitle>}
      width={width}
      onCancel={onClose}
      footer={footer ?? <Button onClick={onClose}>Close</Button>}
      destroyOnHidden
    >
      {children}
    </Modal>
  );
}

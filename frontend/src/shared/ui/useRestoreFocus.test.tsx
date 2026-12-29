import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Form } from 'antd';
import { useState, type ReactNode } from 'react';
import { renderWithProviders } from '@/test/render';
import { ConfirmDialog } from './ConfirmDialog';
import { DetailModal } from './DetailModal';
import { FormModal } from './FormModal';

/** A screen that mounts the popup only while it is open, as the app's screens do. */
function Screen({ popup }: { popup: (close: () => void) => ReactNode }) {
  const [isOpen, setIsOpen] = useState(false);
  return (
    <>
      <button type="button" onClick={() => setIsOpen(true)}>
        Open
      </button>
      {isOpen && popup(() => setIsOpen(false))}
    </>
  );
}

function Fields({ close }: { close: () => void }) {
  const [form] = Form.useForm();
  return (
    <FormModal isOpen title="Form" form={form} okText="Save" onSubmit={close} onCancel={close}>
      Fields
    </FormModal>
  );
}

describe('kit popups that are dropped while open', () => {
  it.each([
    [
      'ConfirmDialog',
      'Cancel',
      (close: () => void) => (
        <ConfirmDialog isOpen code="MSG19" okText="Delete" onConfirm={close} onCancel={close} />
      ),
    ],
    [
      'DetailModal',
      'Close',
      (close: () => void) => (
        <DetailModal isOpen title="Detail" onClose={close}>
          Text
        </DetailModal>
      ),
    ],
    ['FormModal', 'Cancel', (close: () => void) => <Fields close={close} />],
  ])('gives the focus back to the button that opened %s (BUG-800)', async (_name, way, popup) => {
    const user = userEvent.setup();
    renderWithProviders(<Screen popup={popup} />);
    const opener = screen.getByRole('button', { name: 'Open' });
    await user.click(opener);
    const dialog = await screen.findByRole('dialog');
    // DetailModal has two "Close": the header icon and the footer button (the last).
    const button = screen.getAllByRole('button', { name: way }).at(-1) as HTMLElement;
    button.focus();
    expect(dialog).toContainElement(document.activeElement as HTMLElement);
    await user.keyboard('{Enter}');
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    await waitFor(() => expect(opener).toHaveFocus());
  });
});

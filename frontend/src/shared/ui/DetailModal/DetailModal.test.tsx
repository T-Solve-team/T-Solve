import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { renderWithProviders } from '@/test/render';
import { DetailModal } from './DetailModal';

describe('DetailModal', () => {
  it('shows the title, content and one Close button without OK or Cancel, and calls onClose from Close and Esc', async () => {
    const user = userEvent.setup();
    const onClose = vi.fn();
    renderWithProviders(
      <DetailModal isOpen title="Import Ticket Preview" onClose={onClose}>
        <p>Row content</p>
      </DetailModal>,
    );

    const dialog = await screen.findByRole('dialog', { name: 'Import Ticket Preview' });
    expect(within(dialog).getByText('Row content')).toBeInTheDocument();
    // The footer button; the header's close icon has the name "Close" but no text.
    expect(within(dialog).getByText('Close').closest('button')).toBeInTheDocument();
    expect(within(dialog).queryByRole('button', { name: 'OK' })).not.toBeInTheDocument();
    expect(within(dialog).queryByRole('button', { name: 'Cancel' })).not.toBeInTheDocument();

    await user.click(screen.getByText('Close'));
    expect(onClose).toHaveBeenCalledOnce();

    await user.keyboard('{Escape}');
    expect(onClose).toHaveBeenCalledTimes(2);
  });
});

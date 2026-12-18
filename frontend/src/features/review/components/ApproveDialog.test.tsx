import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ApproveDialog } from './ApproveDialog';

describe('ApproveDialog', () => {
  it('AC-016.5 opens unchecked, submits the chosen whole-company value and resets on reopen (E24)', async () => {
    const user = userEvent.setup();
    const onConfirm = vi.fn();
    const onCancel = vi.fn();

    const { rerender } = render(
      <ApproveDialog
        isOpen
        count={2}
        allProjectScoped={false}
        onConfirm={onConfirm}
        onCancel={onCancel}
      />,
    );

    const checkbox = await screen.findByRole('checkbox', { name: 'Use for the whole company' });
    expect(checkbox).toBeEnabled();
    expect(checkbox).not.toBeChecked();

    await user.click(checkbox);
    expect(checkbox).toBeChecked();

    await user.click(screen.getByRole('button', { name: 'OK' }));
    await waitFor(() => expect(onConfirm).toHaveBeenCalledWith(true));

    rerender(
      <ApproveDialog
        isOpen={false}
        count={2}
        allProjectScoped={false}
        onConfirm={onConfirm}
        onCancel={onCancel}
      />,
    );
    rerender(
      <ApproveDialog
        isOpen
        count={2}
        allProjectScoped={false}
        onConfirm={onConfirm}
        onCancel={onCancel}
      />,
    );

    const reopened = await screen.findByRole('checkbox', { name: 'Use for the whole company' });
    expect(reopened).not.toBeChecked();

    await user.click(screen.getByRole('button', { name: 'OK' }));
    await waitFor(() => expect(onConfirm).toHaveBeenLastCalledWith(false));
  });

  it('AC-016.5 disables the checkbox with the Jira restriction explanation when all selected Tickets have scope PROJECT', async () => {
    const user = userEvent.setup();
    const onConfirm = vi.fn();

    render(
      <ApproveDialog isOpen count={1} allProjectScoped onConfirm={onConfirm} onCancel={vi.fn()} />,
    );

    const checkbox = await screen.findByRole('checkbox', { name: 'Use for the whole company' });
    expect(checkbox).toBeDisabled();
    expect(checkbox).not.toBeChecked();
    expect(screen.getByText('Restricted in Jira: this Project only')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'OK' }));
    await waitFor(() => expect(onConfirm).toHaveBeenCalledWith(false));
  });
});

import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ApproveDialog } from './ApproveDialog';

describe('ApproveDialog', () => {
  it('AC-016.5 opens unchecked, submits the chosen whole-company value, resets on reopen (E24), locks a PROJECT-only choice and ignores a submit while disabled', async () => {
    const user = userEvent.setup();
    const onConfirm = vi.fn();
    const view = (props: { isOpen: boolean; allProjectScoped: boolean; isDisabled?: boolean }) => (
      <ApproveDialog count={2} onConfirm={onConfirm} onCancel={vi.fn()} {...props} />
    );

    const { rerender } = render(view({ isOpen: true, allProjectScoped: false }));
    const checkbox = await screen.findByRole('checkbox', { name: 'Use for the whole company' });
    expect(checkbox).toBeEnabled();
    expect(checkbox).not.toBeChecked();
    await user.click(checkbox);
    expect(checkbox).toBeChecked();
    await user.click(screen.getByRole('button', { name: /^Approve / }));
    await waitFor(() => expect(onConfirm).toHaveBeenCalledWith(true));

    rerender(view({ isOpen: false, allProjectScoped: false }));
    rerender(view({ isOpen: true, allProjectScoped: false }));
    expect(
      await screen.findByRole('checkbox', { name: 'Use for the whole company' }),
    ).not.toBeChecked();
    await user.click(screen.getByRole('button', { name: /^Approve / }));
    await waitFor(() => expect(onConfirm).toHaveBeenLastCalledWith(false));

    // every selected Ticket has scope PROJECT: the checkbox is disabled with the Jira restriction explanation
    rerender(view({ isOpen: false, allProjectScoped: true }));
    rerender(view({ isOpen: true, allProjectScoped: true }));
    const locked = await screen.findByRole('checkbox', { name: 'Use for the whole company' });
    expect(locked).toBeDisabled();
    expect(locked).not.toBeChecked();
    expect(screen.getByText('Restricted in Jira: this Project only')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: /^Approve / }));
    await waitFor(() => expect(onConfirm).toHaveBeenCalledTimes(3));
    expect(onConfirm).toHaveBeenLastCalledWith(false);

    // a submit that bypasses the disabled OK button (e.g. Enter) is ignored
    rerender(view({ isOpen: true, allProjectScoped: true, isDisabled: true }));
    const form = screen.getByRole('dialog').querySelector('form');
    if (!form) throw new Error('Missing form');
    fireEvent.submit(form);
    await new Promise((resolve) => setTimeout(resolve, 50));
    expect(onConfirm).toHaveBeenCalledTimes(3);
  });
});

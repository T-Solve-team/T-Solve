import { screen, within } from '@testing-library/react';
import { ApiError } from '@/shared/api';
import { msg } from '@/shared/messages';
import { renderWithProviders } from '@/test/render';
import { ErrorState } from './ErrorState';

describe('ErrorState', () => {
  it('AC-006.12 keeps the fallback message when a named section has no error code (BUG-823)', () => {
    renderWithProviders(<ErrorState sectionName="Conversation" />);

    const alert = within(screen.getByRole('alert'));
    expect(
      alert.getByText(msg('MSG_NEW_LOAD_1', { section_name: 'Conversation' })),
    ).toBeInTheDocument();
    expect(alert.getByText(msg('MSG06'))).toBeInTheDocument();
  });

  it('AC-006.12 shows only the returned message for an unnamed screen state (BUG-823)', () => {
    renderWithProviders(<ErrorState error={new ApiError({ status: 403, code: 'MSG08' })} />);

    expect(screen.getByRole('alert').textContent).toBe(msg('MSG08'));
  });
});

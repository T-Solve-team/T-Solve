import { screen } from '@testing-library/react';
import { renderWithProviders } from '@/test/render';
import { ScreenPlaceholder } from './ScreenPlaceholder';

describe('ScreenPlaceholder', () => {
  it('renders the SRS screen number and name placeholder message', () => {
    renderWithProviders(<ScreenPlaceholder number="7.1" name="Review Queue" />);
    expect(screen.getByText(/7\.1 Review Queue — not built yet\./)).toBeInTheDocument();
  });
});

import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { TicketSolution } from './TicketSolution';

const SOLUTION = {
  symptoms: null,
  rootCause: 'Bad token',
  resolutionSteps: 'Restart',
  workaround: null,
  scopeOfApplicability: null,
} as const;

describe('TicketSolution', () => {
  it('AC-001.11 AC-019.6 shows only the sections that have text, and the Needs update tag and warning above them only when NEEDS_UPDATE', () => {
    const { rerender } = render(<TicketSolution solution={{ ...SOLUTION, status: 'PUBLISHED' }} />);

    expect(screen.getByText('Root cause')).toBeInTheDocument();
    expect(screen.getByText('Resolution steps')).toBeInTheDocument();
    expect(screen.queryByText('Symptoms')).not.toBeInTheDocument();
    expect(screen.queryByText('Scope of applicability')).not.toBeInTheDocument();
    expect(screen.queryByText('Needs update')).not.toBeInTheDocument();
    expect(screen.queryByText('This Solution may be outdated or wrong')).not.toBeInTheDocument();

    rerender(<TicketSolution solution={{ ...SOLUTION, status: 'NEEDS_UPDATE' }} />);

    const tag = screen.getByText('Needs update');
    const warning = screen.getByText('This Solution may be outdated or wrong');
    const rootCause = screen.getByText('Root cause');
    expect(tag).toBeInTheDocument();
    expect(warning).toBeInTheDocument();
    expect(
      warning.compareDocumentPosition(rootCause) & Node.DOCUMENT_POSITION_FOLLOWING,
    ).toBeTruthy();
  });
});

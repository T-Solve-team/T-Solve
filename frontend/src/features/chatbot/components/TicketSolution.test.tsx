import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { TicketSolution } from './TicketSolution';

describe('TicketSolution', () => {
  it('AC-001.11 shows only the sections that have text', () => {
    render(
      <TicketSolution
        solution={{
          symptoms: null,
          rootCause: 'Bad token',
          resolutionSteps: 'Restart',
          workaround: null,
          scopeOfApplicability: null,
          status: 'PUBLISHED',
        }}
      />,
    );

    expect(screen.getByText('Root cause')).toBeInTheDocument();
    expect(screen.getByText('Resolution steps')).toBeInTheDocument();
    expect(screen.queryByText('Symptoms')).not.toBeInTheDocument();
    expect(screen.queryByText('Scope of applicability')).not.toBeInTheDocument();
  });

  it('AC-019.6 shows the Needs update tag and warning above the sections when status is NEEDS_UPDATE', () => {
    render(
      <TicketSolution
        solution={{
          symptoms: null,
          rootCause: 'Bad token',
          resolutionSteps: 'Restart',
          workaround: null,
          scopeOfApplicability: null,
          status: 'NEEDS_UPDATE',
        }}
      />,
    );

    const tag = screen.getByText('Needs update');
    const warning = screen.getByText('This Solution may be outdated or wrong');
    const rootCause = screen.getByText('Root cause');
    expect(tag).toBeInTheDocument();
    expect(warning).toBeInTheDocument();
    expect(
      warning.compareDocumentPosition(rootCause) & Node.DOCUMENT_POSITION_FOLLOWING,
    ).toBeTruthy();
  });

  it('AC-019.6 shows neither tag nor warning when status is PUBLISHED', () => {
    render(
      <TicketSolution
        solution={{
          symptoms: null,
          rootCause: 'Bad token',
          resolutionSteps: 'Restart',
          workaround: null,
          scopeOfApplicability: null,
          status: 'PUBLISHED',
        }}
      />,
    );

    expect(screen.queryByText('Needs update')).not.toBeInTheDocument();
    expect(screen.queryByText('This Solution may be outdated or wrong')).not.toBeInTheDocument();
  });
});

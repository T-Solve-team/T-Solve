import { render, screen } from '@testing-library/react';
import { SolutionScopeTag } from './SolutionScopeTag';

describe('SolutionScopeTag', () => {
  it('AC-011.6 renders each Solution scope with its label', () => {
    render(
      <>
        <SolutionScopeTag scope="DEPARTMENT" />
        <SolutionScopeTag scope="COMPANY" />
        <SolutionScopeTag scope="PROJECT" />
      </>,
    );
    for (const label of ['Department', 'Whole company', 'This Project only']) {
      expect(screen.getByText(label)).toBeInTheDocument();
    }
  });
});

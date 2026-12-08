import { render, screen } from '@testing-library/react';
import type { SolutionScope } from '@/shared/api';
import { SolutionScopeTag } from './SolutionScopeTag';

describe('SolutionScopeTag', () => {
  it.each<[SolutionScope, string]>([
    ['DEPARTMENT', 'Department'],
    ['COMPANY', 'Whole company'],
    ['PROJECT', 'This Project only'],
  ])('AC-011.6 renders %s as "%s"', (scope, label) => {
    render(<SolutionScopeTag scope={scope} />);
    expect(screen.getByText(label)).toBeInTheDocument();
  });
});

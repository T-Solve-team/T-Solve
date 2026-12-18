import { readIssueAssistFilters, updateIssueAssistFilters } from './issue-assist-filters';

describe('Issue Assist URL filters', () => {
  it('AC-009.9 reads the selected calendar days and translates one-based URL paging', () => {
    const filters = readIssueAssistFilters(
      new URLSearchParams(
        'outcome=REOPENED&classification=SIMPLE&from=2026-12-01&to=2026-12-10&page=3',
      ),
    );
    expect(filters).toEqual({
      page: 3,
      range: { valid: true, from: '2026-12-01', to: '2026-12-10' },
      apiParams: {
        outcome: 'REOPENED',
        classification: 'SIMPLE',
        from: '2026-12-01',
        to: '2026-12-10',
        page: 2,
        size: 20,
      },
    });
  });

  it('AC-009.9 ignores unknown enum values and rejects an invalid date pair', () => {
    const filters = readIssueAssistFilters(
      new URLSearchParams(
        'outcome=UNKNOWN&classification=UNKNOWN&from=2026-02-30&to=2026-03-04&page=Infinity',
      ),
    );
    expect(filters.range.valid).toBe(false);
    expect(filters.apiParams).toEqual({ page: 0, size: 20 });
  });

  it('AC-009.9 clears both dates and resets the page while preserving the other filters', () => {
    const original = new URLSearchParams(
      'classification=SIMPLE&page=2&from=2026-12-01&to=2026-12-10',
    );
    const next = updateIssueAssistFilters(original, { from: null, to: null });
    expect(next.toString()).toBe('classification=SIMPLE');
    expect(original.get('page')).toBe('2');
  });
});

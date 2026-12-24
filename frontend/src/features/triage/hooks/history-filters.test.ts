import { historyDateRange } from './history-filters';

describe('suggestion history dates', () => {
  it('AC-001.2/AC-001.3/AC-001.5 leaves no dates unrestricted, keeps the picked days, and rejects an invalid pair', () => {
    expect(historyDateRange(null, null)).toEqual({ valid: true });
    expect(historyDateRange('2026-11-01', '2026-11-01')).toEqual({
      valid: true,
      from: '2026-11-01',
      to: '2026-11-01',
    });
    for (const [from, to] of [
      ['2026-02-30', '2026-03-01'],
      ['2026-11-02', '2026-11-01'],
      ['2026-11-01', null],
      [null, '2026-11-01'],
      ['nonsense', '2026-11-01'],
      ['2026-1-01', '2026-11-01'],
    ] as const) {
      expect(historyDateRange(from, to), `${from} / ${to}`).toEqual({ valid: false });
    }
  });
});

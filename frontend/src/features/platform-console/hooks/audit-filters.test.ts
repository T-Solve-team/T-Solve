import { actionLabel, auditRange } from './audit-filters';

describe('Operator Audit filters', () => {
  it('AC-010.4 sends Vietnam days as the first included and first excluded instants', () => {
    expect(auditRange(null, null)).toEqual({ valid: true });
    expect(auditRange('2026-12-01', '2026-12-01', '2026-12-15')).toEqual({
      valid: true,
      from: '2026-11-30T17:00:00.000Z',
      to: '2026-12-01T17:00:00.000Z',
    });
  });

  it.each([
    ['2026-12-10', '2026-12-09'],
    ['2026-12-01', null],
    ['2026-02-30', '2026-03-01'],
    ['nonsense', '2026-12-01'],
    ['2026-12-14', '2026-12-16'],
  ])('AC-010.7 refuses the range %s, %s', (from, to) => {
    expect(auditRange(from, to, '2026-12-15')).toEqual({ valid: false });
  });

  it('AC-010.11 labels ops-script commands and shows an unknown action as recorded', () => {
    expect(actionLabel('suspend')).toBe('Script: suspend');
    expect(actionLabel('migrate')).toBe('migrate');
  });
});

import { formatTotal } from './formatTotal';

describe('formatTotal', () => {
  it("formatTotal reads 'Total 1 item' for one row (BUG-469) and plural for zero or more", () => {
    expect(formatTotal(1)).toBe('Total 1 item');
    expect(formatTotal(0)).toBe('Total 0 items');
    expect(formatTotal(2)).toBe('Total 2 items');
  });
});

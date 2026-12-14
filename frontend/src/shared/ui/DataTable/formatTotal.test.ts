import { formatTotal } from './formatTotal';

describe('formatTotal', () => {
  it("formatTotal reads 'Total 1 item' for one row (BUG-469)", () => {
    expect(formatTotal(1)).toBe('Total 1 item');
  });

  it("reads 'Total 0 items' for zero rows", () => {
    expect(formatTotal(0)).toBe('Total 0 items');
  });

  it("reads 'Total 2 items' for multiple rows", () => {
    expect(formatTotal(2)).toBe('Total 2 items');
  });
});

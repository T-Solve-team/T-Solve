/** Pagination total label: singular for one row, plural otherwise (BUG-469). */
export function formatTotal(count: number): string {
  return count === 1 ? 'Total 1 item' : `Total ${count} items`;
}

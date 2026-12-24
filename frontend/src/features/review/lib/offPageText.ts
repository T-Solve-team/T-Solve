/** Warns that a decision also covers tickets the user does not see (AC-002.6). */
export function offPageText(count: number): string {
  return count === 1
    ? '1 of them is on another page of the queue.'
    : `${count} of them are on other pages of the queue.`;
}

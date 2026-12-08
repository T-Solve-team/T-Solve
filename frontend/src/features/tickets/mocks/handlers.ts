import type { HttpHandler } from 'msw';

/**
 * MSW mock handlers of the "tickets" feature (guideline 10 §5). The Solutions list and filter-options mocks
 * live in features/search/mocks/ (KAN-503); Ticket Detail falls through to review/mocks/ and generated handlers.
 */
export const handlers: HttpHandler[] = [];

/** Restores this feature's mock data to its starting state — called after every test (src/test/setup.ts). */
export function resetMockData(): void {
  // No mutable state in this feature's mocks.
}

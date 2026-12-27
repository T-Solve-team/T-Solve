import { seedMyTicketFilters, seedMyTickets, seedMyTicketTransitions } from './data';

export const myTicketsStore = {
  linked: true,
  issues: seedMyTickets(),
  filters: seedMyTicketFilters(),
  transitions: seedMyTicketTransitions(),
};

export function resetMyTicketsState(): void {
  myTicketsStore.linked = true;
  myTicketsStore.issues = seedMyTickets();
  myTicketsStore.filters = seedMyTicketFilters();
  myTicketsStore.transitions = seedMyTicketTransitions();
}

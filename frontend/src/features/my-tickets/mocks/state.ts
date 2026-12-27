import { seedMyTickets, seedMyTicketTransitions } from './data';

export const myTicketsStore = {
  linked: true,
  issues: seedMyTickets(),
  transitions: seedMyTicketTransitions(),
};

export function resetMyTicketsState(): void {
  myTicketsStore.linked = true;
  myTicketsStore.issues = seedMyTickets();
  myTicketsStore.transitions = seedMyTicketTransitions();
}

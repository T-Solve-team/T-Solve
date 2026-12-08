import { menuFor, MENUS, selectedMenuPath } from './menu-config';

const labels = (entries: readonly { label: string }[]) => entries.map((entry) => entry.label);

describe('MENUS', () => {
  it('AC-004.1 has the menu of each role in the order of the UI decisions (brief §3)', () => {
    expect(labels(MENUS.EMPLOYEE)).toEqual(['Knowledge Chatbot', 'Wiki']);
    expect(labels(MENUS.TICKET_RESOLVER)).toEqual(['Search', 'Ticket List']);
    expect(labels(MENUS.PROJECT_MANAGER)).toEqual([
      'Review',
      'Search',
      'Ticket List',
      'Import Tickets',
      'Import History',
      'Knowledge Dashboard',
      'Jira Integration',
    ]);
    expect(labels(MENUS.KNOWLEDGE_MANAGER)).toEqual(['Wiki', 'Knowledge Chatbot']);
    expect(labels(MENUS.ADMIN)).toEqual([
      'User List',
      'Workspace Settings',
      'Knowledge Dashboard',
      'Audit Log',
    ]);
  });
});

describe('menuFor', () => {
  it('AC-004.2 lists Admin, Project Manager, Knowledge Manager, Ticket Resolver, Employee items, each once', () => {
    expect(labels(menuFor(['EMPLOYEE', 'PROJECT_MANAGER', 'KNOWLEDGE_MANAGER']))).toEqual([
      'Review',
      'Search',
      'Ticket List',
      'Import Tickets',
      'Import History',
      'Knowledge Dashboard',
      'Jira Integration',
      'Wiki',
      'Knowledge Chatbot',
    ]);
    expect(labels(menuFor(['EMPLOYEE', 'ADMIN', 'TICKET_RESOLVER']))).toEqual([
      'User List',
      'Workspace Settings',
      'Knowledge Dashboard',
      'Audit Log',
      'Search',
      'Ticket List',
      'Knowledge Chatbot',
      'Wiki',
    ]);
  });

  it('AC-004.5 shows no Triage History item for any role while it is hidden (KAN-491)', () => {
    const everyRole = [
      'ADMIN',
      'PROJECT_MANAGER',
      'KNOWLEDGE_MANAGER',
      'TICKET_RESOLVER',
      'EMPLOYEE',
    ] as const;
    expect(labels(menuFor(everyRole))).not.toContain('Triage History');
  });

  it('AC-004.1 shows Jira Integration to a Project Manager only (KAN-491)', () => {
    expect(labels(menuFor(['ADMIN', 'EMPLOYEE']))).not.toContain('Jira Integration');
    expect(labels(menuFor(['PROJECT_MANAGER']))).toContain('Jira Integration');
  });

  it('AC-004.2 gives an Employee-only user the Employee menu', () => {
    expect(labels(menuFor(['EMPLOYEE']))).toEqual(['Knowledge Chatbot', 'Wiki']);
  });
});

describe('selectedMenuPath', () => {
  const pm = MENUS.PROJECT_MANAGER;

  it('AC-004.3 highlights the list for a detail screen', () => {
    expect(selectedMenuPath(pm, '/tickets/42')).toBe('/tickets');
  });

  it('AC-004.3 prefers the longest matching path', () => {
    expect(selectedMenuPath(pm, '/import/history')).toBe('/import/history');
    expect(selectedMenuPath(pm, '/import/preview')).toBe('/import');
  });

  it('AC-004.4 highlights nothing for screens outside the menu', () => {
    expect(selectedMenuPath(pm, '/profile')).toBeNull();
  });

  it('AC-019.2 highlights Review for /review and the legacy review paths', () => {
    expect(selectedMenuPath(pm, '/review')).toBe('/review');
    expect(selectedMenuPath(pm, '/review-queue')).toBe('/review');
    expect(selectedMenuPath(pm, '/expired-tickets')).toBe('/review');
    expect(selectedMenuPath(pm, '/review-history')).toBe('/review');
    expect(selectedMenuPath(MENUS.TICKET_RESOLVER, '/review-queue')).toBeNull();
  });
});

import { landingPath, type Role } from '@/shared/auth';

describe('landingPath', () => {
  it('AC-003.1 sends each role combination to its highest-priority landing page', () => {
    const cases: readonly (readonly [Role[], string])[] = [
      [['EMPLOYEE', 'ADMIN'], '/users'],
      [['EMPLOYEE', 'PROJECT_MANAGER'], '/review?tab=queue'],
      [['EMPLOYEE', 'KNOWLEDGE_MANAGER'], '/wiki'],
      [['EMPLOYEE', 'TICKET_RESOLVER'], '/solutions'],
      [['EMPLOYEE'], '/chatbot'],
      [['EMPLOYEE', 'PROJECT_MANAGER', 'KNOWLEDGE_MANAGER'], '/review?tab=queue'],
      [['EMPLOYEE', 'ADMIN', 'TICKET_RESOLVER'], '/users'],
      [['EMPLOYEE', 'TICKET_RESOLVER', 'KNOWLEDGE_MANAGER'], '/wiki'],
    ];

    for (const [roles, path] of cases) {
      expect(landingPath(roles), JSON.stringify(roles)).toBe(path);
    }
  });
});

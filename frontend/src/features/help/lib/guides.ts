import type { Role } from '@/shared/auth';

const FILES = import.meta.glob<string>('../guides/*.md', {
  query: '?raw',
  import: 'default',
  eager: true,
});

type Guide = { id: string; label: string; role: Role };

/** Strongest role first: the first guide a user may see is the one that opens. */
const ROLE_GUIDES: readonly Guide[] = [
  { id: 'admin', label: 'Admin', role: 'ADMIN' },
  { id: 'project-manager', label: 'Project Manager', role: 'PROJECT_MANAGER' },
  { id: 'knowledge-manager', label: 'Knowledge Manager', role: 'KNOWLEDGE_MANAGER' },
  { id: 'resolver', label: 'Ticket Resolver', role: 'TICKET_RESOLVER' },
  { id: 'employee', label: 'Employee', role: 'EMPLOYEE' },
];

/** The guides of the user's roles, and the open one when a link led to the guide of another role. */
export function guidesFor(
  roles: readonly Role[],
  openId?: string,
): { id: string; label: string }[] {
  return [
    ...ROLE_GUIDES.filter(({ id, role }) => roles.includes(role) || id === openId),
    { id: 'getting-started', label: 'Getting started' },
  ];
}

export function guideText(id: string): string | undefined {
  return FILES[`../guides/${id}.md`];
}

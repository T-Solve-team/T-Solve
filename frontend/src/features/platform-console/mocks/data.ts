import type { OperatorAuditEntry } from '@/shared/api';

export const ACME_WORKSPACE = '3f6c2a10-0d6a-4b5e-9f1e-6b2a8c1d0a01';
export const GLOBEX_WORKSPACE = '3f6c2a10-0d6a-4b5e-9f1e-6b2a8c1d0a02';
export const INITECH_SIGNUP = '7a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c01';

function id(n: number): string {
  return `00000000-0000-4000-8000-${String(n).padStart(12, '0')}`;
}

/** 25 Console entries on Acme, newest on 14/12/2026 16:30 Vietnam time, one hour apart. */
const ACME: OperatorAuditEntry[] = Array.from({ length: 25 }, (_, i) => ({
  id: id(i + 1),
  at: new Date(Date.parse('2026-12-14T09:30:00Z') - i * 60 * 60 * 1000).toISOString(),
  actor: i % 2 === 0 ? 'lan.operator@tsolve.io.vn' : 'minh.operator@tsolve.io.vn',
  action: i % 2 === 0 ? 'WORKSPACE_SUSPENDED' : 'WORKSPACE_REACTIVATED',
  targetType: 'WORKSPACE',
  targetId: ACME_WORKSPACE,
  companyName: 'Acme Corp',
  siteName: 'acme',
  signupEmailMasked: null,
  reasonCode: i % 2 === 0 ? 'LOAD' : null,
  note: i % 2 === 0 ? 'Import job slowed other Workspaces' : null,
  shareReason: i % 2 === 0 ? i % 4 === 0 : null,
  result: 'DONE',
  detail: null,
}));

/** Older entries: an ops-script suspend of Globex and two Sign-up decisions. */
const OTHERS: OperatorAuditEntry[] = [
  {
    id: id(101),
    at: '2026-12-10T03:00:00Z',
    actor: 'ops-script:hieu',
    action: 'suspend',
    targetType: 'WORKSPACE',
    targetId: GLOBEX_WORKSPACE,
    companyName: 'Globex',
    siteName: 'globex',
    signupEmailMasked: null,
    reasonCode: null,
    note: null,
    shareReason: null,
    result: 'done',
    detail: null,
  },
  {
    id: id(102),
    at: '2026-12-09T03:00:00Z',
    actor: 'lan.operator@tsolve.io.vn',
    action: 'SIGNUP_REJECTED',
    targetType: 'SIGNUP',
    targetId: INITECH_SIGNUP,
    companyName: 'Initech',
    siteName: 'initech',
    signupEmailMasked: 'p***@initech.com',
    reasonCode: null,
    note: 'Not on Google Workspace',
    shareReason: null,
    result: 'DONE',
    detail: null,
  },
  {
    id: id(103),
    at: '2026-12-08T03:00:00Z',
    actor: 'minh.operator@tsolve.io.vn',
    action: 'SIGNUP_APPROVE_FAILED',
    targetType: 'SIGNUP',
    targetId: INITECH_SIGNUP,
    companyName: 'Initech',
    siteName: 'initech',
    signupEmailMasked: 'p***@initech.com',
    reasonCode: null,
    note: null,
    shareReason: null,
    result: 'FAILED',
    detail: 'create-database',
  },
];

/** Newest first, as the backend stores and lists them. */
export const OPERATOR_AUDIT: readonly OperatorAuditEntry[] = [...ACME, ...OTHERS];

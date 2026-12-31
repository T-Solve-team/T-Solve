import type { OperatorAuditEntry, SignupReview, WorkspaceLoadRow } from '@/shared/api';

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

const LOAD_BASE = {
  users: 40,
  activeUsers24h: 25,
  jobsWaiting: 3,
  jobsFailed24h: 0,
  aiCallsToday: 120,
  aiCallsFailedToday: 0,
  setupStage: 'SET_UP',
  createdAt: '2026-12-01T09:00:00Z',
  lastSignInAt: '2026-12-14T09:00:00Z',
  activeUsers7d: 18,
  storageBytes: 1610612736,
  lastSyncAt: '2026-12-14T09:00:00Z',
  lastSyncResult: 'SUCCEEDED',
  grafanaUrl: null,
  adminSignedIn: true,
} as const;

/** Workspaces of the load table, in the backend's default order: Failing, Heavy, Unknown, Jira not connected, then
 * the rest (AC-007.5). */
export const WORKSPACE_LOAD: readonly WorkspaceLoadRow[] = [
  {
    ...LOAD_BASE,
    workspaceId: ACME_WORKSPACE,
    companyName: 'Acme Corp',
    siteName: 'acme',
    googleDomain: 'acme.com',
    status: 'ACTIVE',
    version: 3,
    requestsPerMinute: 120,
    errorRate: 0.082,
    jobsFailed24h: 2,
    aiCallsFailedToday: 3,
    lastSyncResult: 'FAILED',
    grafanaUrl: 'https://grafana.tsolve.io.vn/d/tenant-load?var-workspace=acme',
    flags: [
      {
        kind: 'FAILING',
        reasons: [
          { code: 'ERROR_RATE', value: 0.082, limit: 0.05 },
          { code: 'JOB_FAILED', value: 2, limit: 0 },
          { code: 'SYNC_FAILED', value: 0, limit: 0 },
          { code: 'SYNC_STALE', value: 30, limit: 24 },
        ],
      },
    ],
  },
  {
    ...LOAD_BASE,
    workspaceId: GLOBEX_WORKSPACE,
    companyName: 'Globex',
    siteName: 'globex',
    googleDomain: 'globex.com',
    status: 'ACTIVE',
    version: 1,
    requestsPerMinute: 410,
    errorRate: 0.01,
    jobsWaiting: 150,
    flags: [
      {
        kind: 'HEAVY',
        reasons: [
          { code: 'REQUESTS_PER_MINUTE', value: 410, limit: 300 },
          { code: 'JOBS_WAITING', value: 150, limit: 100 },
        ],
      },
    ],
  },
  {
    ...LOAD_BASE,
    workspaceId: '3f6c2a10-0d6a-4b5e-9f1e-6b2a8c1d0a05',
    companyName: 'Soylent',
    siteName: 'soylent',
    googleDomain: 'soylent.com',
    status: 'ACTIVE',
    version: 1,
    requestsPerMinute: 80.26315789473684,
    errorRate: 0,
    jobsWaiting: null,
    jobsFailed24h: null,
    setupStage: null,
    flags: [{ kind: 'UNKNOWN', reasons: [{ code: 'FIGURES_MISSING', value: 0, limit: 0 }] }],
  },
  {
    ...LOAD_BASE,
    workspaceId: '3f6c2a10-0d6a-4b5e-9f1e-6b2a8c1d0a06',
    companyName: 'Wonka',
    siteName: 'wonka',
    googleDomain: 'wonka.com',
    status: 'ACTIVE',
    version: 1,
    requestsPerMinute: 30,
    errorRate: 0,
    setupStage: 'ADMIN_SIGNED_IN',
    createdAt: '2026-12-10T09:30:00Z',
    lastSyncAt: null,
    lastSyncResult: null,
    flags: [
      {
        kind: 'JIRA_NOT_CONNECTED',
        reasons: [{ code: 'JIRA_NOT_CONNECTED', value: 0, limit: 0 }],
      },
    ],
  },
  {
    ...LOAD_BASE,
    workspaceId: '3f6c2a10-0d6a-4b5e-9f1e-6b2a8c1d0a03',
    companyName: 'Initech',
    siteName: 'initech',
    googleDomain: 'initech.com',
    status: 'ACTIVE',
    version: 1,
    adminSignedIn: false,
    setupStage: 'APPROVED',
    createdAt: '2026-12-13T09:00:00Z',
    lastSignInAt: null,
    activeUsers7d: 0,
    requestsPerMinute: 60,
    errorRate: 0,
    lastSyncAt: null,
    lastSyncResult: null,
    flags: [],
  },
  {
    ...LOAD_BASE,
    workspaceId: '3f6c2a10-0d6a-4b5e-9f1e-6b2a8c1d0a04',
    companyName: 'Umbrella',
    siteName: 'umbrella',
    googleDomain: 'umbrella.com',
    status: 'SUSPENDED',
    version: 2,
    requestsPerMinute: 0,
    errorRate: 0,
    setupStage: 'JIRA_CONNECTED',
    createdAt: '2026-12-03T09:00:00Z',
    lastSyncResult: 'FAILED',
    flags: [],
  },
];

export const SIGNUP_IDS = {
  hooli: '9b1c2d3e-0000-4000-8000-000000000001',
  initech: '9b1c2d3e-0000-4000-8000-000000000002',
  pied: '9b1c2d3e-0000-4000-8000-000000000003',
  taken: '9b1c2d3e-0000-4000-8000-000000000004',
  done: '9b1c2d3e-0000-4000-8000-000000000005',
  gone: '9b1c2d3e-0000-4000-8000-000000000006',
  stuck: '9b1c2d3e-0000-4000-8000-000000000007',
  failed: '9b1c2d3e-0000-4000-8000-000000000008',
} as const;

const signup = (
  id: string,
  companyName: string,
  siteName: string,
  createdAt: string,
  extra: Partial<SignupReview> = {},
): SignupReview => ({
  signupId: id,
  companyName,
  siteName,
  googleDomain: `${siteName}.com`,
  email: `admin@${siteName}.com`,
  createdAt,
  status: 'PENDING_APPROVAL',
  version: 1,
  mxNotGoogle: false,
  actedBy: null,
  actedAt: null,
  rejectReason: null,
  needsAction: null,
  failureStep: null,
  currentStep: null,
  ...extra,
});

/** The Sign-ups the review mock starts with: four to review, two being approved, two decided. */
export function seedSignups(): SignupReview[] {
  return [
    signup(SIGNUP_IDS.hooli, 'Hooli', 'hooli', '2026-12-14T03:00:00Z'),
    signup(SIGNUP_IDS.initech, 'Initech', 'initech', '2026-12-14T04:00:00Z', { mxNotGoogle: true }),
    signup(SIGNUP_IDS.pied, 'Pied Piper', 'piedpiper', '2026-12-14T05:00:00Z', {
      status: 'PROVISIONING',
      actedBy: 'minh.operator@tsolve.io.vn',
      actedAt: '2026-12-15T02:00:00Z',
      currentStep: 2,
    }),
    signup(SIGNUP_IDS.taken, 'Acme Again', 'acme', '2026-12-14T06:00:00Z'),
    signup(SIGNUP_IDS.done, 'Vandelay', 'vandelay', '2026-12-10T03:00:00Z', {
      status: 'APPROVED',
      actedBy: 'lan.operator@tsolve.io.vn',
      actedAt: '2026-12-11T03:00:00Z',
    }),
    signup(SIGNUP_IDS.gone, 'Gmail Shop', 'gmailshop', '2026-12-09T03:00:00Z', {
      status: 'REJECTED',
      actedBy: 'lan.operator@tsolve.io.vn',
      actedAt: '2026-12-09T05:00:00Z',
      rejectReason: 'Not a company domain.',
    }),
    signup(SIGNUP_IDS.stuck, 'Stark Industries', 'stark', '2026-12-14T08:00:00Z', {
      status: 'PROVISIONING',
      actedBy: 'minh.operator@tsolve.io.vn',
      actedAt: '2026-12-14T09:30:00Z',
      needsAction: 'CREATION_STUCK',
    }),
    signup(SIGNUP_IDS.failed, 'Massive Dynamic', 'massivedynamic', '2026-12-14T07:00:00Z', {
      needsAction: 'APPROVAL_FAILED',
      failureStep: '3',
    }),
  ];
}

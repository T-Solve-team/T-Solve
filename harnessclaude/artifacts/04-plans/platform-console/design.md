---
module: platform-console
date: 2026-12-06
---

# Design: platform-console

Spec: `artifacts/03-modules/platform-console/spec.md` (decisions C1–C14) · Decision record:
`artifacts/03-modules/platform-console/grilling-decisions.md` · ADR-0006.

## Architecture Overview

Two faces, one backend package `vn.tsolve.console`, both bound to **no Workspace**:

```
 tsolve.io.vn (base domain, public)                 admin.tsolve.io.vn (Operator session)
 features/signup  ──►  /api/v1/signups/**           features/platform-console ──► /api/v1/console/**
                         │                                                          │
                SignupController                              ConsoleWorkspaceController
                SignupCodeService / SignupService             SignupReviewController · OperatorAuditController
                 │        │         │                                 │            │
              MxLookup   RateLimiter(Redis)              WorkspaceLoadService  SignupReviewService
                 │                                             │       │                │
                 └── catalog DB: workspace_signup,        Prometheus  WorkspaceCatalog  WorkspaceProvisioning
                     signup_email_code, operator_audit_entry  (HTTP)  (platform)        (platform)
                                                                         │
                                            identity ports (users count, Admin emails),
                                            worker email outbox (no Workspace)
```

- **Sign-up side (STORY-001–003):** stateless REST, no cookie, no session; served only when `HostClassifier` says
  "base domain" (platform change). Its own `SecurityFilterChain` for `/api/v1/signups/**`: permit all, CSRF off
  (no cookie is read), host check first.
- **Console side (STORY-004–011):** the identity Operator session on `admin.`; every `/api/v1/console/**` path is in
  identity's Console list (AC-001.29) and needs the CSRF token on state changes.
- **Catalog only.** This module's tables live in the catalog database (catalog changelog). It never opens a
  Workspace database itself: users count and Admin emails go through the owning
  module's port inside `TenantContext.runIn` (platform STORY-002).

### Approve flow (STORY-004) — claim, saga, settle

1. `claim`: one transaction, `UPDATE workspace_signup SET status='PROVISIONING', version=version+1, acted_by, acted_at
   WHERE id=? AND status='PENDING_APPROVAL' AND version=?` → 0 rows = 409 (AC-004.4).
2. Outside any transaction: `WorkspaceProvisioning.create(...)` — platform's saga with its own undo (AC-013.6).
3. `settle`: one transaction, PROVISIONING → APPROVED (+ workspace id) or → PENDING_APPROVAL, and the Operator Audit
   entry in the same transaction (AC-010.1).
4. `ProvisioningTimeoutJob` (every minute): PROVISIONING older than the timeout → reconcile against the catalog:
   Workspace with first Admin recorded → APPROVED; without one → stays PROVISIONING, ERROR log; none →
   PENDING_APPROVAL (AC-004.7).

Reject, suspend and reactivate are single transactions with the same optimistic version check.

### Sign-up flow (STORY-001–002)

```
POST /codes ─(free-mail, rate limits)─► code row (hash) + link token (hash) ─► outbox email
POST /codes/verify | GET /links/<t> | GET /attempts/<id> ─► verified ─► verification token (JWT-less: random
                                                                        256-bit, hash stored on the code row)
GET /site-names/<n> (token, 30/min/token) ─► POST / (token) ─► workspace_signup PENDING_APPROVAL (+ hold)
```

## Data Model

Catalog changeset `C003-console-signup-audit.sql` (number to be agreed with `platform`, which also adds catalog
changesets in WP-11).

```sql
workspace_signup (
  id uuid PK, version int NOT NULL DEFAULT 0,
  status varchar NOT NULL CHECK (status IN ('PENDING_APPROVAL','PROVISIONING','APPROVED','REJECTED','REPLACED')),
  company_name varchar(200) NOT NULL, site_name varchar(63) NOT NULL, google_domain varchar(253) NOT NULL,
  email varchar(320) NOT NULL,
  mx_not_google boolean NOT NULL,
  submitted_at timestamptz NOT NULL, acted_by varchar(320), acted_at timestamptz,
  reject_reason varchar(500), failure_step varchar(100), workspace_id uuid
);
CREATE UNIQUE INDEX ux_signup_open_site   ON workspace_signup (lower(site_name))     WHERE status IN ('PENDING_APPROVAL','PROVISIONING');
CREATE UNIQUE INDEX ux_signup_open_domain ON workspace_signup (lower(google_domain)) WHERE status IN ('PENDING_APPROVAL','PROVISIONING');

signup_email_code (
  attempt_id uuid PK,                     -- 128-bit secret held by the browser (AC-001.11)
  email varchar(320) NOT NULL, code_hash varchar NOT NULL, link_token_hash varchar NOT NULL,
  verification_token_hash varchar, wrong_tries int NOT NULL DEFAULT 0,
  created_at timestamptz NOT NULL, expires_at timestamptz NOT NULL,
  state varchar NOT NULL CHECK (state IN ('SENT','VERIFIED','CONSUMED','LOCKED','REPLACED','EXPIRED')),
  verified_until timestamptz, mx_not_google boolean
);

operator_audit_entry (                    -- append-only: app user has INSERT, SELECT only (AC-010.2)
  id bigserial PK, at timestamptz NOT NULL, operator_email varchar(320) NOT NULL,
  action varchar(40) NOT NULL, target_type varchar(20) NOT NULL, target_id uuid NOT NULL,
  company_name varchar(200), site_name varchar(63), signup_email_masked varchar(320),
  reason_code varchar(40), note varchar(500), share_reason boolean, result varchar(20) NOT NULL, detail varchar(500)
);
```

The "no Workspace with the same site name / domain" half of AC-002.8 is checked against `WorkspaceCatalog` in the
submit transaction and again by platform's own unique constraints at `create` (AC-004.6); the partial unique
indexes cover Sign-up against Sign-up.

Rate-limit counters (AC-001.5, AC-001.18, AC-002.4) live in Redis (already in the stack): sliding-window sorted sets
keyed `signup:rl:<kind>:<key>` with TTL = window.

## Key Decisions

| Decision | Choice | Alternatives Considered | Rationale |
|----------|--------|------------------------|-----------|
| Concurrency on Operator actions | Optimistic: `version` column + conditional UPDATE, 409 | Pessimistic `SELECT … FOR UPDATE` | Conflicts are rare; no lock held during the long `create` (C9) |
| Approve across systems | Claim → platform saga → settle, plus timeout reconcile | One transaction | `create` spans DB, Keycloak, catalog, email — cannot be one transaction (C14) |
| Code and token storage | SHA-256 hashes only, constant-time compare | Plain values | NFR 4: a DB leak gives no usable code or token |
| Verification token | Random 256-bit opaque token, hash on the code row, 30 min | Signed JWT | Revocable (single use on submit), nothing to sign or rotate |
| Rate limiting | Redis sliding window | In-memory bucket; Caddy only | Works across web replicas; values tunable in `.env` (NFR 5) |
| Bot check | None: per-email and per-IP limits plus the emailed code | Cloudflare Turnstile | Cut by C16: the customer gains nothing from it at this scale |
| MX lookup | JDK JNDI DNS provider (`com.sun.jndi.dns`), 3 s timeout | dnsjava | No new Maven dependency |
| Load figures | Prometheus HTTP API `/api/v1/query` via `RestClient`, one query per column for all Workspaces at once, 5 s timeout | Own metrics store | Same source as Grafana (brief 90); N Workspaces cost one query per column, not N |
| Users per Workspace | identity port inside `runIn`, cached 60 s per Workspace | Query on every refresh | Table refreshes every 30 s; avoids opening every Workspace DB each time |
| Flags and sort | Computed in the backend, reasons returned with values and thresholds | Frontend | One place for thresholds (`.env`); the UI only renders (AC-007.3, AC-007.4) |
| Sign-up emails | `worker` outbox with no Workspace (contract change) | Direct SMTP | One email path; retries and logs already handled by `worker` |
| Frontend split | `features/signup` (base domain), `features/platform-console` (`admin.`) | One feature | Different host trees and guards (FE-44) |

## File Structure

```
backend/src/main/java/vn/tsolve/console/
  config/      ConsoleProperties, SignupSecurityConfig, ConsoleRestClients
  controller/  SignupController, ConsoleOverviewController, ConsoleWorkspaceController,
               SignupReviewController, OperatorAuditController
  service/     SignupCodeService, SignupService, SignupReviewService, WorkspaceLoadService,
               WorkspaceActionService, OperatorAuditService, ConsoleOverviewService
  service/impl/ …ServiceImpl, MxLookup, SignupRateLimiter, SiteNameSuggester,
               ProvisioningTimeoutJob, SignupCodeCleanupJob, SignupEmails
  repository/  WorkspaceSignupRepository, SignupEmailCodeRepository, OperatorAuditEntryRepository
  entity/      WorkspaceSignup, SignupStatus, SignupEmailCode, CodeState, OperatorAuditEntry, AuditAction
  dto/         request/response records of the two REST tables of the spec
  mapper/      MapStruct mappers
  exception/   ConflictException (409 with actor), …
backend/src/main/resources/db/changelog/catalog/C003-console-signup-audit.sql (+ catalog-master.xml include)
backend/src/test/java/vn/tsolve/console/  (mirrors main; *IT on the catalog test database)
frontend/openapi/tsolve-api.yaml           (+ the endpoints of the spec)
frontend/src/features/signup/              routes.ts, pages/ (Email, Code, Company, Done, LinkResult), components/, hooks/, mocks/
frontend/src/features/platform-console/    routes.ts, pages/ (Overview, Workspaces, Signups, Audit), components/, hooks/, mocks/
.env.example                               (+ the configuration names of the spec)
```

## External Dependencies
- Prometheus HTTP API: load figures (provided by `platform`).
- Redis: rate-limit counters (already used for sessions).
- No new Maven or npm dependency (JDK DNS; Spring `RestClient`).

## Edge Cases & Risks

Risk review (inline, 06/12): module touches a public unauthenticated API, personal data and multi-tenant provisioning
→ **CAUTION**. Mitigations are the rows marked Critical/High below, each with a test task.

| # | Story | Dimension | Scenario | Severity | Expected behavior | Test task |
|---|-------|-----------|----------|----------|-------------------|-----------|
| E1 | 004 | Concurrency | Two Operators approve the same Sign-up at once | Critical | One claim wins, the other 409, one `create` call | 13 |
| E2 | 004 | Failure | App crashes after `create` succeeded, before settle | Critical | Timeout job finds the Workspace with its first Admin, marks APPROVED (AC-004.7) | 13, 18 |
| E3 | 002 | Concurrency | Two submits of the same site name at once | Critical | Partial unique index lets one in, the other 409 `MSG125` | 10 |
| E4 | 001 | Security | Brute force of a 6-digit code | Critical | Locked after 5 wrong tries; constant-time compare | 9 |
| E5 | 001 | Security | Account enumeration via code request | High | Identical 202 for every domain (AC-001.2) | 9 |
| E6 | 001 | Abuse | Bot floods code requests to spam inboxes | High | Per-email and per-IP limits (AC-001.5) | 9 |
| E7 | 002 | Abuse | Verified user scripts site-name enumeration | Medium | 30 checks / min / token (AC-002.4) | 10 |
| E8 | 001 | Privacy | Email, code or token in logs or error bodies | High | Log filter test asserts none appear (NFR 4) | 9, 10 |
| E9 | 010 | Integrity | Someone updates or deletes an audit row | High | DB grants deny it; IT proves UPDATE/DELETE fail | 2 |
| E10 | 007 | Dependency | Prometheus down or slow | High | Catalog columns still shown, "—" + banner, actions usable | 4, 5 |
| E11 | 008 | Failure | Suspend succeeds, email or tenant audit write fails | Medium | Suspend stays, warning shown (AC-008.7) | 6 |
| E12 | 008 | Concurrency | Suspend clicked twice by two Operators | Medium | Second gets 409 | 6 |
| E13 | 002 | Time | Verification token expires during the company step | Medium | 401, values kept, back to email step | 10, 12 |
| E14 | 001 | Multi-device | Link opened on phone while laptop polls | Medium | Both continue; first submit wins, second replaces or 409 | 9, 12 |
| E16 | 011 | Security | Workspace session or anonymous call to `/api/v1/console/**` | Critical | 401/403, endpoint not run | 1 |
| E17 | 011 | Host | `/api/v1/signups/**` called on a Workspace site or `admin.` | High | Not served (404) | 1 |
| E18 | 007 | Scale | 200 Workspaces, users count per refresh | Medium | 60 s cache; one Prometheus query per column | 4 |
| E19 | 004 | Failure | Process dies, or the creation is still running, after the catalog row is written and before the first Admin is recorded | Critical | Sign-up stays PROVISIONING, ERROR with ids each run; never APPROVED (AC-004.7) | 18 |
| E20 | 004 | Timing | `create` succeeds after the check restored the Sign-up and it was decided again | High | Sign-up unchanged, ERROR with Sign-up and Workspace id, 409; if the check itself approved it with that Workspace, 200 (AC-004.10) | 18 |

## Decided in planning (builder check, 06/12)
- Verification token sent as header `X-Signup-Token`; kept in `sessionStorage`, never a cookie.
- One Operator Audit action enum shared by write and filter.
- Scope trim C16 (06/12): Turnstile, the masking job, CSV export and the Workspace Audit Log entry are out.
- `ConflictException` → 409 problem body with `status`, `actedBy`, `actedAt`.
- Grafana URL: `GRAFANA_TENANT_DASHBOARD_URL` with the literal `{siteName}` replaced by the site name (spec AC-007.9,
  platform WP-11; was `CONSOLE_GRAFANA_TENANT_URL` with `${workspaceId}`). Unset or without `{siteName}`: no link,
  one WARN at start-up (AC-007.10).
- `features/signup` added to `module.md` paths.

## Decided in implementation (KAN-530, 15/12)
- **Catalog access is JDBC, not JPA.** The catalog has its own pool, transaction manager (`registryTransactionManager`)
  and `registryJdbcClient`, none of them autowire candidates (platform `RegistryDataSourceConfig`); the JPA
  `EntityManager` is routed to the Workspace databases. So the `repository/` classes are `JdbcClient` repositories
  (as `RegistryRepository`), the "entities" are plain records, and writes run through a `TransactionTemplate` on the
  catalog transaction manager. The console beans load only where the catalog is configured (`REGISTRY_DB_URL`).
- **Changeset number:** `C004-console-signup-audit.sql` (platform took C003 for the company name).
- **Append-only (AC-010.2):** the catalog's owner and application user are one role, so a `REVOKE` alone would not
  hold; a trigger refuses UPDATE, DELETE and TRUNCATE for every role (the `audit_log_entry` pattern of 018), and
  `UPDATE`, `DELETE`, `TRUNCATE` are also revoked from `PUBLIC`.
- **`operator_audit_entry` for script actions (AC-010.8):** `operator_email` becomes `actor` (an email for a Console
  action, `ops-script:<os user>` for a script one); `action` is free text up to 40 characters (the Console's six
  actions, or an ops command name), `target_type`/`target_id` are nullable (a script action on an unknown site has no
  Workspace id), and `result` widens to 200 characters (`REFUSED: <rule>`, `FAILED: <step>`).
- **Operator check on endpoints:** an Operator session carries no Role; every Console endpoint has
  `@PreAuthorize(ConsoleAccess.OPERATOR)` (`principal instanceof OperatorPrincipal`), so a Workspace session on its
  own site is refused 403 even before identity's Console list. The list (identity `SessionConfig.consolePaths`) gains
  each Console path as its endpoint lands.
- **OpenAPI per task:** each task adds its own endpoints to the contract; bodies of later tasks are not guessed now.

## Decided in implementation (KAN-586, Task 9, 19/12)
- **Verification token (AC-001.6, AC-001.11, E14):** `base64url(HMAC-SHA256(SIGNUP_TOKEN_SECRET, attemptId + ":" +
  verifiedUntil))`, so the link device and the polling device get the same token while the row stores only its
  SHA-256 hash (`verification_token_hash`, NFR 4). `SIGNUP_TOKEN_SECRET` is a required secret (no default in
  production; tests set one). Task 10 checks a presented token by hashing it and finding the row; its submit consumes it.
- **Outbox:** this task adds `EmailOutboxService.queuePlatform` (worker AC-004.13); the code email uses a plain
  stand-in English template, which Task 11 replaces.
- **Defaults:** unknown attempt id on `GET /attempts/<id>` answers 200 `{verified:false}`; a correct code on a domain
  with an existing Workspace consumes the code and issues no token; the cleanup job runs hourly.

## Decided for KAN-601 (Q14–Q17, Hiếu 22/12)
- **First Admin recorded** = `tenant_workspace.first_admin_account_id` is set. `reconcile` reads it through
  `WorkspaceActionRepository.find(workspaceId)`; no change to `platform`'s `WorkspaceCatalog` port.
- **No new state for an unfinished Workspace:** the row stays PROVISIONING, so every run logs it again until
  operations clean up (remove the Workspace, and the next run restores the Sign-up).
- **502 body of a field refusal (AC-004.6):** `params.step` and `params.taken` as before, plus `params.field` and
  either `params.code` (`MSG125`, `MSG126`, `MSG138`, `MSG139`, `MSG155`) or `params.rule` (the refusal's sentence,
  which never holds the refused value). Reserved and invalid site names carry no code in `platform`, so the Console
  backend picks `MSG139` / `MSG126` with `SiteNameRule`.
- **`MSG155` text** (SRS System Messages, not yet in the web catalog): "This email cannot be added because it is
  already used in another T-Solve workspace."
- **Go-live gate:** Task 18 is merged before the `console` service goes live on staging.

## KAN-614: honest health, Sign-ups that need action, company setup (25/12)

Spec: Changelog row of 2026-12-25. Out (KAN-615): server disk and memory, all-companies dashboard, alert rules,
"Last backup" panel, and the Grafana "Last Jira synchronisation result" panel. No Ticket, Wiki or chat content
(GBR-38). No new table, endpoint or dependency.

### Data flow

```
identity JiraConnectionReader ─► platform WorkspaceGaugeCollector ─► tsolve_jira_connected ─► Prometheus
                                                                                                 │
identity WorkspaceAccountReader (sign-ins) · platform WorkspaceSummary.createdAt ─► WorkspaceLoadServiceImpl
catalog workspace_signup (acted_at, failure_step) ─► SignupReviewServiceImpl, ConsoleOverviewServiceImpl
```

Three PRs, each screen first on mocks and the contract: (1) Tasks 19, identity 67, platform 38, Task 20;
(2) Tasks 21–23; (3) Task 24, identity 68, platform 39, Task 25. PR 3 needs the signal of PR 1; PR 2 needs neither.

### Key decisions

| Decision | Choice | Alternatives | Rationale |
|---|---|---|---|
| "Jira connected" (Q1) | A valid token now, or a users synchronisation has worked at least once | Store the first token time; a saved site address | No new storage; a company whose connection broke stays "Failing". Known limit: one that never synchronised can flip to "not connected" while its token is expired |
| How the Console learns it | A per-Workspace gauge | A new identity port | KAN-615's alert for BUG-596 reuses it |
| Grafana panel (Q2) | KAN-615 changes it | Change it in PR 1 | Monitoring changes and the server restart are there; BUG-595 stays "In progress" |
| Minimum traffic (Q3) | 20 requests in 5 minutes | 50; 100 | Smallest number at which one error is not above 5% |
| "Unknown" (Q4) | No problem found, and load unavailable or failed jobs, waiting jobs or the signal missing | Only when no figure at all | "No problem" must not hide a missing figure |
| Sign-ups needing action (Q5) | Fifth count, marked rows first in the Open tab | New tab; suffix on "waiting" | No new view in the API |

### Decided in planning (25/12)
- `WorkspaceFlag.kind` gains `UNKNOWN` and `JIRA_NOT_CONNECTED`; reason codes `LOAD_UNAVAILABLE`, `FIGURES_MISSING`,
  `JIRA_NOT_CONNECTED` (value and limit 0). Hover texts: "Load figures are unavailable", "Some figures of this company
  are missing", "This company has not connected Jira". Flag order: Failing, Heavy, Unknown, Jira not connected.
- Requests in the last 5 minutes = `round(requestsPerMinute * 5)`, compared with `>=`.
- A not-connected row has `lastSyncAt` and `lastSyncResult` null; the screen shows "—" without a rule of its own.
- "—" under Health for a Suspended row is decided by the screen from `status`; the `NONE` filter excludes it.
- The signal is read with `max by (workspace) (tsolve_jira_connected)`; no series = not known.
- `SignupReview` gains `needsAction` (`CREATION_STUCK`, `APPROVAL_FAILED` or null) and `failureStep`; "stuck since"
  is `actedAt`. Marked rows are ordered first in SQL, so paging keeps the order.
- Grafana address for the menu = scheme and host (with port) of `GRAFANA_TENANT_DASHBOARD_URL`, given by the backend
  in `ConsoleOverview.platformStatusUrl` and `alertsUrl`; null when AC-007.10 applies or the URL has no host.
- Setup stage: `setupStage` = `APPROVED`, `ADMIN_SIGNED_IN`, `JIRA_CONNECTED`, `SET_UP` or null ("Unknown"), with
  `createdAt`; days are whole days since it. Sorting follows that order, "Unknown" last.
- "Unknown" stage: the admin-signed-in read failed (the stage must not use the fail-closed `true` of the resend
  button), `createdAt` is missing, Prometheus is unavailable, or the Jira signal is missing. With the signal present,
  no success series means the first synchronisation has not worked yet.
- `aiCallsToday` becomes the successful calls (`status="success"`), new `aiCallsFailedToday` (`status="failure"`);
  one without the other counts as 0. Known limit: `increase()` misses a series' first value, so the first failed call
  after a restart can read 0 (a fix belongs in `ai`).
- New columns Grafana and Setup stand right after Health; "Active users 24 h" stays.
- Counts and table each query Prometheus, so the 30-second refresh of both doubles those queries.

### Edge cases added

| # | Story | Dimension | Scenario | Severity | Expected behavior | Test task |
|---|-------|-----------|----------|----------|-------------------|-----------|
| E21 | 007 | Dependency | Prometheus down | High | "Unknown", never "No problem" (BUG-594) | 20 |
| E22 | 007 | Data | One company's jobs or signal series missing | High | "Unknown" unless it has a known problem | 20 |
| E23 | 007 | Boundary | Error rate above 5% with 19 and with 20 requests | High | Not Failing at 19, Failing at 20 | 20 |
| E24 | 007 | Business logic | Not-connected company with a failed synchronisation, then also a failed job | High | "Jira not connected" only; then both (BUG-595) | 20 |
| E25 | 004 | Timing | PROVISIONING just before and after the timeout | Medium | Marked only after it | 22 |
| E26 | 006 | Dependency | A refresh of the counts fails | Medium | Last numbers stay | 23 |
| E27 | 011 | Config | Grafana URL unset or without a host | Medium | No menu link | 22, 23 |
| E28 | 007 | Privacy | Sign-in data of a company reaches the Console | Critical | A time and a count only, no name, email or id | 25, identity 68 |
| E29 | 007 | Dependency | The admin-signed-in read fails | High | Stage "Unknown", not "Set up"; resend stays hidden | 25 |

## KAN-725: progress and errors of a new company site (STORY-013, 2026-12-31)

### Flow
```
Approve (synchronous, unchanged)
 -> SignupReviewService: claim Sign-up, insert provisioning_attempt (id = reference id)
 -> WorkspaceProvisioning.create(..., progress)          platform reports start/end per step
      each report -> own REQUIRES_NEW registry transaction, errors swallowed (AC-013.4)
 -> end attempt
Browser: polls GET /signups (currentStep) every 3 s; GET /signups/<id>/progress fills the panel
         an open panel reads it again every poll interval while the latest attempt is RUNNING (AC-013.13)
```

Creation that finishes after the timeout check ended the attempt as Failed (`TIMEOUT`): a late success that approves the
Sign-up changes the attempt to Succeeded and clears the reason; a late failure, or a success after a new decision
(AC-004.10), keeps Failed with `TIMEOUT`. Step reports and the clean-up flag are saved in every case.

### Data model (catalog, one changeset per task)
- `provisioning_attempt`: `attempt_id` PK (= reference id), `workspace_signup_id` FK, `operator`, `started_at`,
  `ended_at`, `result` (RUNNING, SUCCEEDED, FAILED), `reason_code`, `cleanup_needed`,
  `refused_field`, `refused_code`, `refused_rule` (field refusal only; code and rule as in the 502 of AC-004.6, so one
  of the two is set; the rule never holds the refused value). The Console writes them from the `WorkspaceRuleException`.
- `provisioning_attempt_step`: (`attempt_id`, `step` 0-7) PK, `started_at`, `ended_at`, `result` (RUNNING, DONE, FAILED).
  "Current step" (`currentStep`) is set only when the latest attempt is itself RUNNING and it has a RUNNING step (the
  latest such step); otherwise null.

### Contract (frontend/openapi/tsolve-api.yaml)
As the spec's Interface Contracts. `SignupProgress {attempts: Attempt[], siteUrl: string | null}`;
`Attempt {referenceId, operator, startedAt, endedAt, result, failedStep, reasonCode, refusedField, refusedCode, refusedRule, cleanupNeeded, logUrl,
steps: {step, result, startedAt, endedAt, logUrl}[]}`. Step names, sentences and next actions live in the frontend
(`hooks/signup-review.ts`); the backend sends numbers and reason codes only.

PR 2 (log links): `SignupAttempt.logsExpired` (boolean); `SignupProgress.logRetentionDays` (integer, minimum 1, from
`CONSOLE_LOG_RETENTION_DAYS`, default 15; a value below 1 stops the start); `logUrl` is nullable on attempt and step.

### Log links (AC-013.11, AC-013.12)
- Attempt link: from `startedAt` - 5 s to `now`. Step link: from the step's start - 5 s to its end + 5 s (`now` for a
  step without an end).
- An attempt's age counts from `startedAt`; it is old when strictly more than N x 24 h (N =
  `CONSOLE_LOG_RETENTION_DAYS`).
- The "kept N days" sentence of an old attempt shows also when there is no Grafana address.
- The dashboard opens on `now-15d` and lists the lines oldest first.

### Key decisions
- Progress receiver: chosen an argument of `create` (`ProvisioningProgress`, default no-op; the old method stays for ops
  and seed). Alternatives: Spring events (no reference id to the caller, harder to test); reading the catalog from the
  Console (cannot see steps 1-3). A receiver is one interface and no new bean.
- Log view: chosen a provisioned dashboard `tsolve-provisioning-log` with a logs panel
  (`{service="console"} |= "ref=$ref "`). Alternative: a Grafana Explore link, rejected because Operators get the
  Viewer role (`grafana-oauth.sh`), which cannot use Explore. Link: `ConsoleProperties.grafanaPage(...)`, so no new URL
  setting.
- Log content: only our own lines carry `ref=`; it is not put in the MDC, so framework and library lines, which may name
  hosts or emails, are never part of the filtered view.

### Decided in planning (please check at spec review)
- The reference id is the attempt's UUID.
- Loki keeps 15 days (`monitoring/loki.yml`), so older attempts show no link (AC-013.12).
- Reason rules: `WorkspaceRuleException` -> `REFUSED`; steps 1-3 database error -> `DATABASE_CREATE`; steps 4 to 6 a
  failed catalog or database write, also when our database is down (`DataAccessException` or `TransactionException`)
  -> `DATABASE_WRITE`, checked before the Keycloak rule; step 5 I/O or connect/timeout in the cause chain ->
  `KEYCLOAK_NO_ANSWER`; else `UNEXPECTED`. Classified inside `platform`, before the message and cause are stripped.

### To confirm on staging (before the feature is called done)
1. An Operator (not the Grafana admin) opens the "Workspace creation log" link and sees the lines.
2. The lines behind one real link, success and forced failure, hold no secret or personal data.
3. CD recreates `grafana` so that the new dashboard mount appears.

### Later, not in KAN-725
- The site check of each Active Workspace and "Check now".
- The state of the invitation email (and the `worker` read port for it), delivery or bounce tracking.
- The Google redirect URI to-do, and holding the invitation until it is done.

### Edge Cases & Risks

Dimensions analyzed: state transitions, environment, error cascades, authorization, compliance, business logic. Skipped:
input extremes (no new free-text input), user types (Operators only, row 3), timing (double approval is AC-004.4),
scale, data integrity and integration (no new job, shared record or outside call).

| # | Story | Dimension | Scenario | Severity | Expected behavior | Test task |
|---|-------|-----------|----------|----------|-------------------|-----------|
| 1 | STORY-013 | Error cascades | Progress insert fails mid-creation | Critical | Creation unaffected (AC-013.4, platform AC-013.35) | 41, 27 |
| 2 | STORY-013 | Compliance | Exception text with email or JDBC URL reaches log line or panel | Critical | Class name and reason code only (AC-013.7, platform AC-013.36) | 41 |
| 3 | STORY-013 | Authorization | Non-Operator reads the progress | Critical | 401/403 (AC-011.1) | 28 |
| 4 | STORY-013 | State transitions | Console restarts during creation | High | Attempt stays unfinished, then settled by AC-013.9 | 27 |
| 5 | STORY-013 | Environment | Phone width, screen reader | Low | Panel is a Drawer; state is text, not colour only | 26 |
| 6 | STORY-013 | Business logic | Undo fails, Operator approves again | Medium | Allowed; the panel keeps the earlier attempt with its clean-up note | 26 |

Open questions for the spec owner: none.

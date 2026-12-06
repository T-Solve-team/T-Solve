---
module: platform-console
date: 2026-12-06
total_tasks: 14
owner: Dev
---

# Tasks: platform-console — iteration 1

Spec: `artifacts/03-modules/platform-console/spec.md` · Design: `artifacts/04-plans/platform-console/design.md`.
Backend base `backend/src/main/java/vn/tsolve/console/` (below: `console/`), tests in
`backend/src/test/java/vn/tsolve/console/`. Every test method name cites its AC id (e.g.
`secondApproveGets409_AC_004_4`). Backend tasks end with `mvn spotless:apply` and the task's tests green (full
`mvn verify` on the PR's CI); frontend tasks end with `format:check`, `lint`, `typecheck`, `test`, `build` and no
diff from `npm run generate:api`.

**Blocked by other modules** (contract in spec "Required from other modules"): Tasks 3–7 need `platform` WP-11
(Workspace-labelled metrics, `WorkspaceCatalog` counts, `create` with company name, invitation port); Task 6 needs
`identity` (Admin emails) and `dashboard-audit` (`AuditService` for a given Workspace); Tasks 9–11 need `worker`
(outbox without a Workspace) and `platform` (base-domain host); Task 12 needs `fe-foundation` (base-domain route
tree). Until a port exists, the task codes against the port interface with a test fake and leaves the wiring
note in its session log.

Order: monitoring and Operator actions first (Tasks 1–8), then sign-up (Tasks 9–14) — user decision Q11.

## Task 1: Module skeleton, catalog schema and Console access

**Story:** STORY-011
**Feature:** console-foundation
**Description:** Catalog changeset with the three tables, partial unique indexes and the append-only grants
(design Data Model). `ConsoleProperties` with every configuration name of the spec and its default; `.env.example`.
Security: `/api/v1/console/**` only on `admin.` for an Operator session with CSRF on state changes (proposed
identity Console-list change); `SignupSecurityConfig` for `/api/v1/signups/**` only on the base domain, stateless.
OpenAPI: all endpoints of the spec (bodies and errors), `npm run generate:api`. Tests: E16, E17, AC-011.1,
AC-011.2, AC-011.4, AC-011.5.
**Files:**
- Create: `backend/src/main/resources/db/changelog/catalog/C003-console-signup-audit.sql`, `console/config/ConsoleProperties.java`, `console/config/SignupSecurityConfig.java`, `console/entity/*`, `console/repository/*`
- Modify: `backend/src/main/resources/db/changelog/catalog/catalog-master.xml`, `.env.example`, `frontend/openapi/tsolve-api.yaml`
- Test: `console/ConsoleAccessIT.java`, `console/repository/ConsoleSchemaIT.java`
**Dependencies:** none
**Estimated size:** medium

---

## Task 2: Operator Audit — write, read, CSV

**Story:** STORY-010
**Feature:** operator-audit
**Description:** `OperatorAuditService.record(...)` used inside each action's transaction; list with filters and
paging; streamed CSV with the row cap. Prove UPDATE and DELETE are refused by the database (E9) and that refused
actions write nothing (AC-010.3).
**Files:**
- Create: `console/service/OperatorAuditService.java`, `console/service/impl/OperatorAuditServiceImpl.java`, `console/controller/OperatorAuditController.java`, `console/dto/AuditEntryResponse.java`, `console/mapper/OperatorAuditMapper.java`
- Test: `console/OperatorAuditIT.java`, `console/service/impl/OperatorAuditServiceImplTest.java`
**Dependencies:** Task 1
**Estimated size:** medium

---

## Task 3: Overview counts

**Story:** STORY-006
**Feature:** console-overview
**Description:** `GET /api/v1/console/overview`: Active, Suspended, Failing (from Task 4's flags; "—" when
Prometheus is down) and Sign-ups in PENDING_APPROVAL.
**Files:**
- Create: `console/service/ConsoleOverviewService.java`, `console/service/impl/ConsoleOverviewServiceImpl.java`, `console/controller/ConsoleOverviewController.java`
- Test: `console/ConsoleOverviewIT.java`
**Dependencies:** Task 1, Task 4
**Estimated size:** small

---

## Task 4: Workspace load API

**Story:** STORY-007
**Feature:** workspace-load-api
**Description:** Prometheus client (one query per column for all Workspaces, 5 s timeout), users count through the
identity port with a 60 s cache, flags with reasons, default sort, filters and search; `loadAvailable=false` with
catalog columns when Prometheus fails (E10, E18). Grafana URL per row.
**Files:**
- Create: `console/config/ConsoleRestClients.java`, `console/service/WorkspaceLoadService.java`, `console/service/impl/WorkspaceLoadServiceImpl.java`, `console/service/impl/PrometheusLoadReader.java`, `console/controller/ConsoleWorkspaceController.java`, `console/dto/WorkspaceLoadRow.java`
- Test: `console/service/impl/WorkspaceLoadServiceImplTest.java` (fake Prometheus via MockRestServiceServer), `console/WorkspaceLoadIT.java`
**Dependencies:** Task 1
**Estimated size:** medium

---

## Task 5: Overview and Workspaces screens

**Story:** STORY-007
**Feature:** workspace-load-screen
**Description:** Console layout and routes on `admin.`; Overview cards (STORY-006) linking to filtered lists;
Workspaces table: company · site · domain together, flags with tooltip reasons, sort, filters, search, 30 s refresh
paused when the tab is hidden, "Updated at", Refresh, banner when load is unavailable, Grafana link. MSW handlers.
**Files:**
- Modify: `frontend/src/features/platform-console/routes.ts`, `frontend/src/features/platform-console/mocks/handlers.ts`
- Create: `frontend/src/features/platform-console/pages/OverviewPage.tsx`, `pages/WorkspacesPage.tsx`, `components/WorkspaceTable.tsx`, `components/HealthFlag.tsx`, `hooks/useWorkspaceLoad.ts`
- Test: `pages/OverviewPage.test.tsx`, `pages/WorkspacesPage.test.tsx`
**Dependencies:** Task 3, Task 4
**Estimated size:** medium

---

## Task 6: Suspend and reactivate

**Story:** STORY-008
**Feature:** workspace-suspend
**Description:** Validate preset reason / note; optimistic version (E12); call `WorkspaceProvisioning.suspend` /
`reactivate`; audit in the same transaction; after commit, email every Active Admin (shared or withheld reason)
and write the Workspace Audit Log entry inside `runIn`; failures of those two keep the action and return the
warning (E11, AC-008.7).
**Files:**
- Create: `console/service/WorkspaceActionService.java`, `console/service/impl/WorkspaceActionServiceImpl.java`, `console/dto/WorkspaceActionRequest.java`
- Modify: `console/controller/ConsoleWorkspaceController.java`
- Test: `console/WorkspaceActionIT.java`, `console/service/impl/WorkspaceActionServiceImplTest.java`
**Dependencies:** Task 2, Task 4
**Estimated size:** medium

---

## Task 7: Resend the first-Admin invitation, and the action dialogs

**Story:** STORY-009, STORY-008
**Feature:** workspace-actions-screen
**Description:** Backend `POST /workspaces/<id>/invitation` (409 `MSG140` once an Admin signed in, audit
`INVITATION_RESENT`). Screens: Suspend / Reactivate dialogs (`MSG129`/`MSG131`, preset reasons, note, "Share the
reason" box), toasts `MSG130`/`MSG132`, 409 message with who and when, "Resend invitation" only while no Admin
signed in.
**Files:**
- Modify: `console/service/impl/WorkspaceActionServiceImpl.java`, `console/controller/ConsoleWorkspaceController.java`
- Create: `frontend/src/features/platform-console/components/WorkspaceActionDialog.tsx`, `components/ResendInvitationButton.tsx`
- Test: `console/InvitationResendIT.java`, `components/WorkspaceActionDialog.test.tsx`
**Dependencies:** Task 5, Task 6
**Estimated size:** medium

---

## Task 8: Operator Audit screen

**Story:** STORY-010
**Feature:** operator-audit-screen
**Description:** Audit page: newest first, 50 per page, filters (action, Operator, Workspace / Sign-up, time range),
prefilter from a Workspace row, Export CSV with the cap message.
**Files:**
- Create: `frontend/src/features/platform-console/pages/AuditPage.tsx`, `hooks/useOperatorAudit.ts`
- Test: `pages/AuditPage.test.tsx`
**Dependencies:** Task 2, Task 5
**Estimated size:** small

---

## Task 9: Sign-up — email code, link, Turnstile, MX

**Story:** STORY-001
**Feature:** signup-email-code
**Description:** `POST /codes` (free-mail refusal, Turnstile with 3 s timeout and degraded limit, per-email and
per-IP sliding-window limits in Redis, identical answer for every domain), hashed code and link token, outbox
email; `POST /codes/verify`, `GET /links/<t>`, `GET /attempts/<id>` with every refusal reason; existing-Workspace
answer after a correct code; MX lookup flag; cleanup job. Tests E4, E5, E6, E8, E14.
**Files:**
- Create: `console/controller/SignupController.java`, `console/service/SignupCodeService.java`, `console/service/impl/SignupCodeServiceImpl.java`, `console/service/impl/TurnstileVerifier.java`, `console/service/impl/MxLookup.java`, `console/service/impl/SignupRateLimiter.java`, `console/service/impl/SignupCodeCleanupJob.java`
- Test: `console/SignupCodeIT.java`, `console/service/impl/SignupCodeServiceImplTest.java`, `console/service/impl/SignupRateLimiterIT.java`, `console/SignupLogPrivacyTest.java`
**Dependencies:** Task 1
**Estimated size:** medium

---

## Task 10: Sign-up — site name, submit, hold, masking

**Story:** STORY-002
**Feature:** signup-submit
**Description:** `GET /site-names/<n>` with token and 30 / min / token limit, rule and reserved checks, catalog and
open-Sign-up check, suggestions; `POST /` with hold, replacement of the same email's pending Sign-up, PROVISIONING
refusal, races (E3), expired token (E13); nightly masking job and its catch-up (E15). Suggest-from-name helper
shared with the frontend rules (AC-002.1) as test vectors.
**Files:**
- Create: `console/service/SignupService.java`, `console/service/impl/SignupServiceImpl.java`, `console/service/impl/SiteNameSuggester.java`, `console/service/impl/SignupMaskingJob.java`
- Modify: `console/controller/SignupController.java`
- Test: `console/SignupSubmitIT.java`, `console/SignupHoldRaceIT.java`, `console/service/impl/SiteNameSuggesterTest.java`, `console/SignupMaskingIT.java`
**Dependencies:** Task 9
**Estimated size:** medium

---

## Task 11: Sign-up emails

**Story:** STORY-003
**Feature:** signup-emails
**Description:** `SignupEmails`: code, received, rejected (with refill link) in English through the outbox after
commit, no Workspace bound; no email on approval or failed provisioning; queue failure logged without address.
**Files:**
- Create: `console/service/impl/SignupEmails.java`
- Test: `console/service/impl/SignupEmailsTest.java`, `console/SignupEmailOutboxIT.java`
**Dependencies:** Task 9
**Estimated size:** small

---

## Task 12: Sign-up screens on the base domain

**Story:** STORY-001, STORY-002
**Feature:** signup-screens
**Description:** `features/signup`: `/` → `/signup`; email step (free-mail check on blur, Turnstile widget, masked
email), code step (six boxes, paste, auto-verify, resend countdown, polling every 3 s, all refusal texts), link
result page per reason, existing-Workspace page with "Open Workspace", company step (name, suggested site name
until edited, live check after 300 ms with preview and suggestions, "cannot be changed" note, 30-minute note,
MX warning), done page; values kept on 401 and 409. MSW handlers.
**Files:**
- Create: `frontend/src/features/signup/routes.ts`, `pages/*`, `components/CodeInput.tsx`, `components/SiteNameField.tsx`, `hooks/*`, `lib/suggestSiteName.ts`, `mocks/handlers.ts`, `index.ts`
- Test: `pages/*.test.tsx`, `lib/suggestSiteName.test.ts`
**Dependencies:** Task 9, Task 10
**Estimated size:** medium

---

## Task 13: Review Sign-ups — approve, reject, timeout

**Story:** STORY-004, STORY-005
**Feature:** signup-review-api
**Description:** List (open first, history tab); approve = claim → `create` → settle; 409 with actor (E1); failure
back to PENDING_APPROVAL with step; taken-name failure with prefilled reject reason; reject with reason and email;
`ProvisioningTimeoutJob` with catalog reconcile (E2).
**Files:**
- Create: `console/service/SignupReviewService.java`, `console/service/impl/SignupReviewServiceImpl.java`, `console/service/impl/ProvisioningTimeoutJob.java`, `console/controller/SignupReviewController.java`, `console/exception/ConflictException.java`
- Test: `console/SignupApproveIT.java`, `console/SignupApproveRaceIT.java`, `console/SignupRejectIT.java`, `console/ProvisioningTimeoutJobIT.java`
**Dependencies:** Task 2, Task 10, Task 11
**Estimated size:** medium

---

## Task 14: Sign-ups review screen

**Story:** STORY-004, STORY-005
**Feature:** signup-review-screen
**Description:** Sign-ups page: open list and history tab, company · site · domain · email together, "MX is not
Google" and "Being approved by …" labels, Approve (toast `MSG128`, failure message with step, prefilled Reject on
taken name), Reject dialog with reason, buttons disabled while PROVISIONING, 409 message; for a Sign-up not on
Google Workspace the warning next to Approve and the prefilled Reject reason (AC-004.9).
**Files:**
- Create: `frontend/src/features/platform-console/pages/SignupsPage.tsx`, `components/RejectSignupDialog.tsx`, `hooks/useSignups.ts`
- Modify: `frontend/src/features/platform-console/routes.ts`, `mocks/handlers.ts`
- Test: `pages/SignupsPage.test.tsx`
**Dependencies:** Task 5, Task 13
**Estimated size:** medium

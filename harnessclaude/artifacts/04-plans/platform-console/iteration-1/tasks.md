---
module: platform-console
date: 2026-12-06
total_tasks: 30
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
`identity` (Admin emails); Tasks 9–11 need `worker`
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

## Task 2: Operator Audit — write and read

**Story:** STORY-010
**Feature:** operator-audit
**Description:** `OperatorAuditService.record(...)` used inside each action's transaction; list with filters and
paging and the 400 on a bad filter. Prove UPDATE and DELETE are refused by the database (E9) and that refused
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
(identity port inside `runIn`); a queue failure keeps the action and returns the warning (E11, AC-008.7).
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
**Description:** Audit page: newest first, 20 per page (spec 15/12), filters (action, Operator, Workspace / Sign-up, time range),
prefilter from a Workspace row, the field error of a bad time range.
**Files:**
- Create: `frontend/src/features/platform-console/pages/AuditPage.tsx`, `hooks/useOperatorAudit.ts`
- Test: `pages/AuditPage.test.tsx`
**Dependencies:** Task 2, Task 5
**Estimated size:** small

---

## Task 9: Sign-up — email code, link, MX

**Story:** STORY-001
**Feature:** signup-email-code
**Description:** `POST /codes` (free-mail refusal, per-email and per-IP sliding-window limits in Redis, identical
answer for every domain), hashed code and link token, outbox
email; `POST /codes/verify`, `GET /links/<t>`, `GET /attempts/<id>` with every refusal reason; existing-Workspace
answer after a correct code; `GET /email-checks` (free-mail and MX flags, 30 / min / IP) and the MX flag stored on
the attempt (AC-001.14, AC-001.19); cleanup job. Tests E4, E5, E6, E8, E14.
**Files:**
- Create: `console/controller/SignupController.java`, `console/service/SignupCodeService.java`, `console/service/impl/SignupCodeServiceImpl.java`, `console/service/impl/MxLookup.java`, `console/service/impl/SignupRateLimiter.java`, `console/service/impl/SignupCodeCleanupJob.java`
- Test: `console/SignupCodeIT.java`, `console/service/impl/SignupCodeServiceImplTest.java`, `console/service/impl/SignupRateLimiterIT.java`, `console/SignupLogPrivacyTest.java`
**Dependencies:** Task 1
**Estimated size:** medium

---

## Task 10a: Sign-up — site-name check

**Story:** STORY-002
**Feature:** signup-site-check
**Description:** `GET /site-names/<n>` with `X-Signup-Token` and the 30 / min / token limit (window keyed by the token's
hash), rule and reserved checks, catalog and open-Sign-up check, up to 3 free suggestions (`<n>-vn`, `<n><year>`,
`<n without hyphens>`; year from the injected `Clock` in `Asia/Ho_Chi_Minh`; forms that break the rule, are reserved,
are taken or equal the name are left out). The rule and the reserved list move into a public
`vn.tsolve.platform.service.SiteNameRule` used by platform `WorkspaceRules` and by console. Tests 1, 2, 3, 13 and the
real-window test. Jira KAN-590.
**Files:**
- Create: `console/service/SignupService.java`, `console/service/impl/SignupServiceImpl.java`, `console/service/impl/SiteNameSuggester.java`, `console/service/impl/SignupSiteNameCheck.java`, `platform/service/SiteNameRule.java`
- Modify: `console/controller/SignupController.java`, `console/service/impl/SignupRateLimiter.java`, `console/config/SignupCodeConfig.java`, `console/exception/SignupProblem.java`, `platform/service/impl/WorkspaceRules.java`, `console/repository/WorkspaceSignupRepository.java`, `console/repository/SignupEmailCodeRepository.java` (the two repositories and the problem factories are also used by Task 10b; they are listed here, the earlier task)
- Test: `console/SignupSiteCheckIT.java`, `console/service/impl/SiteNameSuggesterTest.java`, `console/service/impl/SignupRateLimiterIT.java` (add `siteCheckAllowsThirtyPerTokenPerMinute_AC_002_4`, no new container)
**Dependencies:** Task 9
**Estimated size:** medium

---

## Task 10b: Sign-up — submit and hold

**Story:** STORY-002
**Feature:** signup-submit
**Description:** `POST /` with `X-Signup-Token` and `{companyName, siteName}`: company name trimmed and counted in code
points, upper-case site name refused with MSG126, hold, replacement of the same email's pending Sign-up (serialised per
email with `pg_advisory_xact_lock(hashtextextended(lower(email),0))`), PROVISIONING refusal before the domain check,
unique-index violations mapped to 409, races (E3), expired token (E13). Queues a plain stand-in "received" email through
`outbox.queuePlatform` after commit; Task 11 swaps in its template with a one-line change in `SignupServiceImpl`.
Tests 4-12 and the same-email race test.
**Files:**
- Create: `console/service/impl/SignupSubmit.java`, `console/service/impl/SignupReceived.java`
- Modify: `console/service/SignupService.java`, `console/service/impl/SignupServiceImpl.java`, `console/controller/SignupController.java` (all created or listed in Task 10a)
- Test: `console/SignupSubmitIT.java`, `console/SignupHoldRaceIT.java`
**Dependencies:** Task 10a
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
**Description:** `features/signup`: `/` → `/signup`; email step (email check on blur: free-mail refusal, Google Workspace warning with "Continue anyway" / "Change
the email"; masked email), code step (six boxes, paste, auto-verify, resend countdown, polling every 3 s, all refusal texts), link
result page per reason, existing-Workspace page with "Open Workspace", company step (name, suggested site name
until edited, live check after 300 ms with preview and suggestions, "cannot be changed" note, 30-minute note,
no MX warning here), done page; values kept on 401 and 409. MSW handlers.
**Files:**
- Create: `frontend/src/features/signup/routes.ts`, `pages/*`, `components/CodeInput.tsx`, `components/SiteNameField.tsx`, `hooks/*`, `lib/suggestSiteName.ts`, `mocks/handlers.ts`, `index.ts`
- Test: `pages/*.test.tsx`, `lib/suggestSiteName.test.ts`
**Dependencies:** Task 9, Task 10a, Task 10b
**Estimated size:** medium

---

## Task 13: Review Sign-ups — approve, reject, timeout

**Story:** STORY-004, STORY-005
**Feature:** signup-review-api
**Description:** List (open first, history tab); approve = claim → `create` → settle; 409 with actor (E1); failure
back to PENDING_APPROVAL with step; taken-name failure with prefilled reject reason; reject with reason and email;
`ProvisioningTimeoutJob` with catalog reconcile (E2). Platform Task 36 owns the Console port check.
**Files:**
- Create: `console/service/SignupReviewService.java`, `console/service/impl/SignupReviewServiceImpl.java`, `console/service/impl/ProvisioningTimeoutJob.java`, `console/controller/SignupReviewController.java`, `console/exception/ConflictException.java`
- Test: `console/SignupApproveIT.java`, `console/SignupApproveRaceIT.java`, `console/SignupRejectIT.java`, `console/ProvisioningTimeoutJobIT.java`
**Dependencies:** Task 2, Task 10a, Task 10b, Task 11, platform Task 36
**Estimated size:** medium
**Done when:** Approve claims the pending Sign-up at the expected version and calls `create` outside the claim
transaction (AC-004.2). On failure, restore PENDING_APPROVAL and keep the hold. Record `SIGNUP_APPROVE_FAILED`
and return 502 with the same step from `WorkspaceCreationFailedException.step()` (AC-004.5). Identify a taken site
name or Google domain so the Console can prefill the Reject reason (AC-004.6). On timeout, if both site and
domain match, approve with the Workspace id and record `SIGNUP_APPROVED`. Otherwise restore PENDING_APPROVAL
and record `SIGNUP_APPROVE_FAILED` with step `timeout` (AC-004.7). See `platform-console/spec.md:146,149-151`.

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

---

## Task 15: `OperatorAuditTrail` for platform, and the Grafana link setting (platform WP-11, KAN-530)

**Story:** STORY-010, STORY-007
**Feature:** operator-audit-trail
**Description:** Declare the port `vn.tsolve.platform.service.OperatorAuditTrail` exactly as the platform spec
gives it (this task owns the file; platform Task 29 uses it and no longer creates it). Implement it in
`console/service/impl/CatalogOperatorAuditTrail`: blank argument → `IllegalArgumentException`, nothing stored;
otherwise one `operator_audit_entry` row in its own catalog transaction with the actor, action and result as
given, the site name, and the Workspace id and company name looked up through `WorkspaceCatalog.findBySiteName`
(none when the catalog has no such site). The bean exists wherever the catalog does, so in the `ops` profile and in
the web profile that serves the Console. `ConsoleProperties.grafanaTenantDashboardUrl` reads
`GRAFANA_TENANT_DASHBOARD_URL`; a value that is missing or holds no `{siteName}` logs one WARN at start-up naming
the variable and yields no link (`ConsoleProperties.grafanaDashboardFor(siteName)` → empty).
**Files:**
- Create: `backend/src/main/java/vn/tsolve/platform/service/OperatorAuditTrail.java`, `console/service/impl/CatalogOperatorAuditTrail.java`
- Modify: `console/config/ConsoleProperties.java`, `console/config/ConsoleConfig.java`, `.env.example`
- Test: `console/service/impl/CatalogOperatorAuditTrailTest.java`, `console/OperatorAuditTrailIT.java`, `console/config/ConsolePropertiesTest.java`
**Dependencies:** Task 2
**Estimated size:** small

---

## Task 16: Landing page on the base domain (KAN-589)

**Story:** STORY-012, STORY-011
**Feature:** landing-page
**Description:** Port the approved preview (`tsolve-landing/index.html`, design in `04-plans/platform-console/landing-design.md`) to React inside the `signup` feature (`frontend/src/features/signup`), which owns the base domain, so the landing page and the sign-up steps share the base-domain tokens, fonts and header without a cross-feature import (guideline 01 §4). `/` on the base domain renders `LandingPage` instead of `<Navigate to="/signup">` (AC-011.3). Running header with the chapter links and "Create your workspace"; thumb-index chapter tabs from 1180px; the hero with the headline, the one-line lead, the email form and the "Available now: Jira Cloud" line (AC-012.1, AC-012.5); four chapters in the order of AC-012.4 with their line-art SVG figures and "Demo data" / "Illustration" captions (AC-012.6); the closing band with a second email form (AC-012.7). The email forms check the format only (AC-012.3), then `signupSession.setEmail(lower-cased, trimmed)` and navigate to `/signup` (AC-012.2). Styles in CSS modules with the base-domain tokens; Archivo (width axis) self-hosted under `frontend/src/features/signup/components/fonts/`. One authored motion (Fig. 1 plates settle), off under prefers-reduced-motion.
**Files:**
- Create (in `frontend/src/features/signup/`): `pages/LandingPage.tsx`, `pages/LandingPage.module.css`, `components/BaseDomainHeader.tsx`, `components/baseDomain.module.css`, `components/StartForm.tsx`, `components/figures/*.tsx`, `components/fonts/archivo-wdth-latin.woff2`
- Modify: `frontend/src/features/signup/routes.ts`, `index.ts` (`landingRoutes`), `frontend/src/app/router/routes.tsx` (base-domain index route), its route test
- Test: `pages/LandingPage.test.tsx` (AC-012.1–AC-012.7, AC-011.3)
**Dependencies:** none
**Estimated size:** medium

## Task 17: Sign-up steps in the base-domain style (KAN-589)

**Story:** STORY-001, STORY-002 (no criterion changed; decision C17)
**Feature:** signup-restyle
**Description:** Restyle `SignupLayout` and the step pages in the "Service manual" style of `landing-design.md`: a running header ("Service manual · Registration", link back to the landing page), a plate aside with "Start your team's manual", the four steps with a Now / Done word (never colour alone) and the Workspace-address figure; the form column top-aligned, condensed headings, ink-bordered fields and the deep-blue action. Behaviour, texts quoted by the spec, API calls and validation stay as they are; existing tests keep passing.
**Files:**
- Modify: `frontend/src/features/signup/components/SignupLayout.tsx`, `SignupLayout.module.css`, `pages/*.tsx` (class names only where needed)
- Test: existing `pages/*.test.tsx`
**Dependencies:** Task 16 (shared base-domain tokens and fonts)
**Estimated size:** medium

---

## Task 18: Sign-up review — unfinished Workspaces, field refusals and 409 texts (KAN-601 decisions, BUG-542)

**Story:** STORY-004
**Feature:** signup-review-fixes
**Description:** Code of the 23/12 spec change; merged before the `console` service goes live on staging (design
"Decided for KAN-601"). `reconcile` approves only a Workspace with its first Admin recorded; a field refusal of
`create` answers with the field and its message and the screen offers Reject without "Try again"; the 409 texts for
REPLACED and PENDING_APPROVAL; the contract lists what the server answers (review finding 6) and the mock stops
sending `create-catalog`. The late-success ERROR log is already in the code and only needs its test. Set the BUG-542
row in `docs/bug-log.md` to Fixed.
**Files:**
- Modify: `console/service/impl/SignupReviewServiceImpl.java`, `console/exception/SignupProblem.java`, `frontend/openapi/tsolve-api.yaml` (then `npm run generate:api`), `frontend/src/features/platform-console/hooks/signup-review.ts`, `pages/SignupsPage.tsx`, `mocks/handlers.ts`, `frontend/src/shared/messages/catalog.ts` (`MSG155`)
- Test: `console/ProvisioningTimeoutJobIT.java`
  - `workspaceWithoutFirstAdminStaysProvisioningAndLogsIds_AC_004_7_E19`
  - `workspaceWithFirstAdminIsApproved_AC_004_7_E2` (replaces the green `matchingWorkspaceApprovesOnce_AC_004_7_E2`, which seeds a Workspace without a first Admin)
- Test: `console/SignupApproveIT.java`
  - `emailOfAnotherWorkspaceNamesMsg155_AC_004_6`
  - `reservedAndInvalidSiteNamesNameTheirMessage_AC_004_6`
  - `takenSiteNameAndDomainNameTheirMessage_AC_004_6`
  - `refusalWithoutMessageIdSendsItsSentence_AC_004_6`
- Test: `console/SignupApproveRaceIT.java`
  - `lateSuccessAfterNewDecisionChangesNothingAndLogsIds_AC_004_10_E20`
  - change `lateSuccessKeepsWorkspaceWhetherJobFoundItOrRestoredPending_AC_004_7_E2`: its `visible=true` case needs a Workspace with its first Admin
- Test: `pages/SignupsPage.test.tsx`
  - change "AC-004.4 AC-004.5 AC-004.6 tells who acted first, ...": its `taken` mocks get `params.field` and a code, the field message shows and Reject is offered without "Try again"; its `migrate` mock keeps "Try again" (AC-004.5)
  - change "... (BUG-541)": its `taken` mock gets `params.field` and a code, so no "Try again" is expected there
  - "says a replaced Sign-up was replaced (AC-004.4, BUG-542)"
  - "says a pending Sign-up is pending again (AC-004.4, BUG-542)"
- Test fixtures: `console/SignupReviewTestSupport.java` (helper for a Workspace with its first Admin; no new `@Import`, `ConsoleCatalogConfig` already gives `WorkspaceActionRepository`), `console/service/impl/SignupReviewServiceImplTest.java` (constructor gets `WorkspaceActionRepository`)
**Dependencies:** Task 13, Task 14
**Estimated size:** medium

---

KAN-614 (Tasks 19–25; design "KAN-614"). PR 1: Task 19, identity Task 67, platform Task 38, Task 20.
PR 2: Tasks 21–23. PR 3: Task 24, identity Task 68, platform Task 39, Task 25.

## Task 19: Honest health on the screen — contract and mocks (PR 1)

**Story:** STORY-007
**Feature:** honest-health-screen
**Acceptance criteria:** AC-007.3, AC-007.4, AC-007.6, AC-007.8
**Description:** Contract first: flag kinds, reason codes and `health` values of the design. The screen shows
"Unknown" and "Jira not connected" with their hover texts, offers them in the Health filter and shows "—" under Health
for a Suspended row. Mocks hold one company of each kind.
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml` (then `npm run generate:api`), `features/platform-console/hooks/workspace-load.ts`, `components/HealthFlag.tsx`, `components/WorkspaceTable.tsx`, `mocks/data.ts`, `mocks/handlers.ts`
- Test: `pages/WorkspacesPage.test.tsx`, `hooks/workspace-load.test.ts`
  - "AC-007.4 explains Unknown and Jira not connected on hover"
  - "AC-007.4 says why figures are missing"
  - "AC-007.3 shows a dash under Health for a suspended Workspace"
  - "AC-007.6 filters by Unknown and Jira not connected"
  - "AC-007.6 keeps the new health values in the address"
  - "AC-007.8 reads Unknown when the load figures are unavailable"
  - "AC-007.12 shows Failing and Jira not connected together"
**Dependencies:** none
**Visible result:** on the mocks, the table shows the two new states and filters by them.
**Estimated size:** medium

## Task 20: Health flags, minimum traffic, filter and order — backend (PR 1)

**Story:** STORY-007
**Feature:** honest-health-api
**Acceptance criteria:** AC-007.1 (ticket tracker name and "—"), AC-007.2, AC-007.3, AC-007.5, AC-007.6, AC-007.8, AC-007.11, AC-007.12
**Description:** Read `tsolve_jira_connected`, apply the flag rules, minimum traffic, filter and default order of the
spec and design, and add the setting `CONSOLE_FAILING_MIN_REQUESTS` (20). Set BUG-594 to Fixed and BUG-595 to "In
progress" (the Grafana panel is KAN-615) in `docs/bug-log.md`.
**Files:**
- Modify: `console/service/impl/PrometheusLoadReader.java`, `console/service/impl/WorkspaceLoadServiceImpl.java`, `console/dto/WorkspaceFlag.java`, `console/config/ConsoleProperties.java`, `console/controller/ConsoleWorkspaceController.java`, `backend/src/main/resources/application.yml`, `.env.example`, `infra/compose.staging.yml`, `docs/bug-log.md`
- Test: `console/service/impl/WorkspaceLoadServiceImplTest.java`, `PrometheusLoadReaderTest.java` (existing or new)
  - `unavailableLoadReadsUnknownNotNoProblem_BUG_594_AC_007_8`
  - `missingJobsOrSignalReadsUnknown_AC_007_11`
  - `knownProblemIsShownInsteadOfUnknown_AC_007_11`
  - `noTrafficAndNoFirstSyncAreNotUnknown_AC_007_11`
  - `notConnectedIsNotFailingAndHidesTheSync_BUG_595_AC_007_12`
  - `notConnectedWithFailedJobIsBoth_AC_007_12`
  - `errorRateCountsFromTwentyRequests_AC_007_3`
  - `suspendedGetsNoFlagAndIsNotNoProblem_AC_007_6`
  - `filtersByTheNewHealthValues_AC_007_6`
  - `ordersFailingHeavyUnknownNotConnectedThenRest_AC_007_5`
  - `readsTheConnectionSignalPerWorkspace_AC_007_2`
**Dependencies:** Task 19; identity Task 67 and platform Task 38 (the gauge)
**Visible result:** on the local stack a company without Jira reads "Jira not connected"; with Prometheus stopped every Active row reads "Unknown".
**Estimated size:** medium

## Task 21: Sign-ups that need action on the screen — contract and mocks (PR 1)

**Story:** STORY-004
**Feature:** signups-need-action-screen
**Acceptance criteria:** AC-004.1, AC-004.11, AC-004.12, AC-006.1
**Description:** Contract for the whole PR: `SignupReview.needsAction` and `failureStep`, `ConsoleOverview.signupsNeedAction`,
`platformStatusUrl`, `alertsUrl`. The fifth count and the two marks, on mocks.
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml` (then `npm run generate:api`), `features/platform-console/components/OverviewCounts.tsx`, `pages/SignupsPage.tsx`, `hooks/signup-review.ts`, `mocks/data.ts`, `mocks/handlers.ts`
- Test: `components/OverviewCounts.test.tsx`, `pages/SignupsPage.test.tsx`
  - "AC-006.1 counts the Sign-ups that need action"
  - "AC-006.1 opens the open Sign-ups from that count"
  - "AC-004.1 lists the marked Sign-ups first"
  - "AC-004.11 marks a stuck creation with its time and keeps the buttons disabled"
  - "AC-004.12 names the failed step"
**Dependencies:** none
**Visible result:** on the mocks, the fifth count and the marked rows.
**Estimated size:** medium

## Task 22: Marks, count and Grafana addresses — backend (PR 1)

**Story:** STORY-004
**Feature:** signups-need-action-api
**Acceptance criteria:** AC-004.1, AC-004.11, AC-004.12, AC-006.1, AC-011.10, AC-011.11
**Description:** Compute the marks from `acted_at`, `failure_step` and `SIGNUP_PROVISIONING_TIMEOUT_MINUTES`, order the
open list, count them, and give the two Grafana addresses in the overview. Set BUG-597 to Fixed in `docs/bug-log.md`.
On the screen, the mark of the failing step "0" reads "Last approval failed (checks before creation)" (AC-004.12);
the backend and contract keep returning "0".
**Files:**
- Modify: `console/dto/SignupReview.java`, `console/dto/ConsoleOverview.java`, `console/repository/WorkspaceSignupRepository.java`, `console/service/impl/SignupReviewServiceImpl.java`, `console/service/impl/ConsoleOverviewServiceImpl.java`, `console/config/ConsoleProperties.java`, `docs/bug-log.md`
- Test: `console/SignupReviewIT.java` (existing or new), `console/ConsoleOverviewIT.java` (existing or new), `console/config/ConsolePropertiesTest.java`
  - `marksCreationStuckOnlyAfterTheTimeout_AC_004_11_E25`
  - `marksAPendingSignupWhoseApprovalFailed_AC_004_12`
  - `listsMarkedSignupsFirstThenOldest_AC_004_1`
  - `rejectedOrApprovedSignupsCarryNoMark_AC_004_12`
  - `countsStuckAndFailedSignups_BUG_597_AC_006_1`
  - `aFailedSignupIsAlsoStillWaiting_AC_006_1`
  - `givesPlatformStatusAndAlertsOnTheGrafanaHost_AC_011_10`
  - `givesNoAddressWithoutAUsableGrafanaUrl_AC_011_11_E27`
- Modify (frontend): `features/platform-console/pages/SignupsPage.tsx`
- Test (frontend): `features/platform-console/pages/SignupsPage.test.tsx`
  - "AC-004.12 names step 0 as the checks before creation"
**Dependencies:** Task 21
**Visible result:** a stuck Sign-up on the local stack is counted and marked.
**Estimated size:** medium

## Task 23: Counts refresh with the table, Grafana column and menu links (PR 1)

**Story:** STORY-007
**Feature:** console-refresh-links
**Acceptance criteria:** AC-006.3, AC-007.7, AC-007.9, AC-011.10, AC-011.11
**Description:** The counts use the table's interval, hidden-tab pause and Refresh button and keep their last numbers on
a failed refresh; the Grafana column moves next to Health; the menu gets "Platform status" and "Alerts".
**Files:**
- Modify: `features/platform-console/hooks/useWorkspaceLoad.ts`, `components/OverviewCounts.tsx`, `pages/WorkspacesPage.tsx`, `components/WorkspaceTable.tsx`, `components/ConsoleLayout.tsx`
- Test: `components/OverviewCounts.test.tsx`, `pages/WorkspacesPage.test.tsx`, `components/ConsoleLayout.test.tsx` (new)
  - "AC-007.7 refreshes the counts with the table"
  - "AC-007.7 the Refresh button refreshes both"
  - "AC-007.7 does not refresh while the tab is hidden"
  - "AC-006.3 keeps the last numbers when a refresh fails"
  - "AC-007.9 puts the Grafana link next to Health"
  - "AC-011.10 opens Platform status and Alerts in a new tab"
  - "AC-011.11 shows neither link without an address"
**Dependencies:** Task 21, Task 22
**Visible result:** counts move with the table; two new menu links.
**Estimated size:** small

## Task 24: Company setup, sign-ins and AI calls on the screen — contract and mocks (PR 3)

**Story:** STORY-007
**Feature:** company-setup-screen
**Acceptance criteria:** AC-007.1, AC-007.13, AC-007.14
**Description:** Contract: `WorkspaceLoadRow` gains `setupStage`, `createdAt`, `lastSignInAt`, `activeUsers7d`,
`aiCallsFailedToday`, and the new sort columns. Columns on mocks, Setup right after Grafana.
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml` (then `npm run generate:api`), `features/platform-console/components/WorkspaceTable.tsx`, `hooks/workspace-load.ts`, `mocks/data.ts`, `mocks/handlers.ts`
- Test: `pages/WorkspacesPage.test.tsx`, `hooks/workspace-load.test.ts`
  - "AC-007.13 shows the latest step with the days since creation"
  - "AC-007.13 reads Set up without days"
  - "AC-007.13 sorts by setup stage"
  - "AC-007.14 reads Unknown for a stage that could not be read"
  - "AC-007.1 shows the last sign-in and the 7-day number"
  - "AC-007.1 shows successful and failed AI calls"
  - "AC-007.1 shows a dash when there is no sign-in or figure"
**Dependencies:** Task 23
**Visible result:** on the mocks, the Setup, sign-in and AI columns.
**Estimated size:** medium

## Task 25: Setup stage, sign-ins and AI calls — backend (PR 3)

**Story:** STORY-007
**Feature:** company-setup-api
**Acceptance criteria:** AC-007.1, AC-007.2, AC-007.13, AC-007.14, AC-007.15, AC-011.4
**Description:** Build the stage from `createdAt`, the admin-signed-in read, the Jira signal and the users
synchronisation success series; read the sign-in activity (cached like the users count) and split AI calls by result.
**Files:**
- Modify: `console/service/impl/WorkspaceLoadServiceImpl.java`, `console/service/impl/PrometheusLoadReader.java`, `console/dto/WorkspaceLoadRow.java`, `console/service/WorkspaceLoadService.java` (sort columns)
- Test: `console/service/impl/WorkspaceLoadServiceImplTest.java`, `PrometheusLoadReaderTest.java`
  - `stageIsTheLatestStepDone_AC_007_13`
  - `aFullySetUpWorkspaceIsSetUp_AC_007_13`
  - `failedAdminReadMakesTheStageUnknown_AC_007_14_E29`
  - `unavailableLoadMakesTheStageUnknown_AC_007_14`
  - `missingSignalMakesTheStageUnknown_AC_007_14`
  - `lastSyncSuccessCountsOnlyThePeopleSync_AC_007_13`
  - `rowCarriesLastSignInAndSevenDayCount_AC_007_1`
  - `unreadableActivityLeavesTheTableStanding_AC_007_15`
  - `splitsAiCallsBySuccessAndFailure_AC_007_2`
  - `rowHoldsNoNameOrEmailOfAUser_AC_011_4_E28`
**Dependencies:** Task 24; identity Task 68, platform Task 39; PR 1
**Visible result:** on the local stack each company shows its setup stage, sign-ins and AI calls.
**Estimated size:** medium

---

# KAN-725: progress and errors of a new company site

Order (feedback first): console 26, platform 41, console 27, 28, platform 42, console 29.

PR split (vertical slices; a slice over ~400 lines says why in its PR):
1. Step names, live progress and readable errors (26, platform 41, 27, 28).
2. Open logs (platform 42, 29).

---

## Task 26: Step names, current step and result panel — contract and mocks (PR 1)

**Story:** STORY-013, STORY-004
**Feature:** progress-screen
**Acceptance criteria:** AC-013.1, AC-013.2, AC-013.5–AC-013.8, AC-013.10, AC-013.13, AC-004.5, AC-004.6, AC-004.12
**Description:** Contract: `currentStep`, `progressPollSeconds`, `params.cleanupNeeded`, `GET /signups/{id}/progress` (each attempt with `refusedField`, `refusedCode`, `refusedRule`). Sign-ups screen: step names, clean-up text, step under "Being approved by", polling, a progress Drawer.
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml` (then `npm run generate:api`)
- Modify: `frontend/src/features/platform-console/pages/SignupsPage.tsx`, `frontend/src/features/platform-console/hooks/signup-review.ts`, `frontend/src/features/platform-console/mocks/data.ts`, `frontend/src/features/platform-console/mocks/handlers.ts`
- Create: `frontend/src/features/platform-console/components/SignupProgressDrawer.tsx`
- Test: `frontend/src/features/platform-console/pages/SignupsPage.test.tsx`
- Planned tests:
  - "AC-013.1 shows the running step"
  - "AC-013.2 reads again while a creation runs"
  - "AC-013.2 stops reading when none runs"
  - "AC-013.5 opens the result after approve"
  - "AC-013.6 shows earlier attempts from History"
  - "AC-013.7 shows step, sentence, next action and reference"
  - "AC-013.8 asks for clean-up instead of Nothing was kept"
  - "AC-013.10 keeps Succeeded when the invitation step failed"
  - "AC-013.13 reads the open panel again until the attempt ends or it is closed"
  - "AC-004.6 shows the refusal message of an earlier attempt"
  - "AC-004.5 names the failed step"
  - "AC-004.12 names the step in the mark"
**Dependencies:** none
**Visible result:** on the mocks, the running step, readable failures and the result panel.
**Estimated size:** medium

---

## Task 27: Record every attempt and its steps (PR 1)

**Story:** STORY-013, STORY-004
**Feature:** attempt-record-api
**Acceptance criteria:** AC-013.3, AC-013.4, AC-013.8, AC-013.9, AC-004.5, AC-004.6
**Description:** Attempt and step tables; a `ProvisioningProgress` that writes each report in its own transaction; approve and the timeout check start and end the attempt; a field refusal stores its field and code (or rule sentence) on the attempt; 502 carries `cleanupNeeded`.
**Files:**
- Create: `backend/src/main/resources/db/changelog/catalog/C007-console-provisioning-attempt.sql`, `backend/src/main/java/vn/tsolve/console/repository/ProvisioningAttemptRepository.java`, `backend/src/main/java/vn/tsolve/console/service/impl/AttemptRecorder.java`
- Modify: `backend/src/main/resources/db/changelog/catalog/catalog-master.xml`, `backend/src/main/java/vn/tsolve/console/service/impl/SignupReviewServiceImpl.java`, `backend/src/main/java/vn/tsolve/console/exception/SignupProblem.java`
- Test: `backend/src/test/java/vn/tsolve/console/AttemptRecordingIT.java`
- Planned tests:
  - "recordsEachStepWithItsTimes_AC_013_3"
  - "keepsEveryAttemptOfASignup_AC_013_3"
  - "failedWriteLeavesCreationUnchanged_AC_013_4"
  - "failedCreationEndsTheAttemptWithStepAndReason_AC_013_3"
  - "failedUndoIsRecorded_AC_013_8"
  - "refusedAttemptKeepsFieldAndCode_AC_004_6"
  - "answer502CarriesCleanupNeeded_AC_004_5"
  - "timeoutCheckEndsAsSucceeded_AC_013_9"
  - "timeoutCheckEndsAsFailed_AC_013_9"
  - "stuckSignupStaysUnfinished_AC_013_9"
**Dependencies:** platform Task 41
**Visible result:** on the local stack, attempt and step rows in the catalog while a Sign-up is approved.
**Estimated size:** medium

---

## Task 28: Serve progress and the current step (PR 1)

**Story:** STORY-013
**Feature:** attempt-read-api
**Acceptance criteria:** AC-013.1, AC-013.2, AC-013.6, AC-004.6
**Description:** `GET /signups/{id}/progress`, `currentStep` on the list (set only when the latest attempt is itself RUNNING and it has a RUNNING step, the latest such step; otherwise null), `progressPollSeconds` on the overview.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/console/dto/SignupProgress.java`
- Modify: `backend/src/main/java/vn/tsolve/console/controller/SignupReviewController.java`, `backend/src/main/java/vn/tsolve/console/repository/WorkspaceSignupRepository.java`, `backend/src/main/java/vn/tsolve/console/dto/SignupReview.java`, `backend/src/main/java/vn/tsolve/console/dto/ConsoleOverview.java`, `backend/src/main/java/vn/tsolve/console/config/ConsoleProperties.java`, `backend/src/main/resources/application.yml`, `.env.example`
- Test: `backend/src/test/java/vn/tsolve/console/SignupProgressIT.java`
- Planned tests:
  - "listCarriesTheRunningStep_AC_013_1"
  - "overviewCarriesThePollSeconds_AC_013_2"
  - "progressListsAttemptsNewestFirst_AC_013_6"
  - "progressIsEmptyForAnOldSignup_AC_013_6"
  - "progressCarriesTheRefusal_AC_004_6"
  - "unknownSignupIs404_AC_013_6"
  - "onlyAnOperatorReadsProgress_AC_011_1"
**Dependencies:** Task 27
**Visible result:** on the local stack, the Sign-ups screen shows the real step and result.
**Estimated size:** medium

---

## Task 29: "Open logs" links (PR 2)

**Story:** STORY-013
**Feature:** creation-log-link
**Acceptance criteria:** AC-013.11, AC-013.12
**Description:** Backend fills `logUrl` per attempt and step from the Grafana address; the panel shows the link or the retention text. Contract: `SignupAttempt.logsExpired` (boolean), `SignupProgress.logRetentionDays` (integer, minimum 1, setting `CONSOLE_LOG_RETENTION_DAYS`, default 15, below 1 stops the start), `logUrl` nullable on attempt and step. Attempt link: start - 5 s to `now`; step link: start - 5 s to end + 5 s (`now` without an end). An attempt is old when strictly more than N x 24 h have passed since `startedAt`; the "kept N days" sentence shows also without a Grafana address. The ITs are in `backend/src/test/java/vn/tsolve/console/`.
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/console/dto/SignupProgress.java`, `backend/src/main/java/vn/tsolve/console/config/ConsoleProperties.java`, `backend/src/main/java/vn/tsolve/console/controller/SignupReviewController.java`, `backend/src/main/resources/application.yml`, `.env.example`, `frontend/openapi/tsolve-api.yaml` (then `npm run generate:api`), `frontend/src/features/platform-console/components/SignupProgressDrawer.tsx`, `frontend/src/features/platform-console/mocks/data.ts`, `frontend/src/features/platform-console/mocks/handlers.ts`
- Test: `backend/src/test/java/vn/tsolve/console/SignupProgressIT.java`, `frontend/src/features/platform-console/pages/SignupsPage.test.tsx`
- Planned tests:
  - "attemptAndStepCarryTheLogUrl_AC_013_11"
  - "noUrlWithoutGrafana_AC_013_12"
  - "noUrlForAnOldAttempt_AC_013_12"
  - "AC-013.11 opens logs in a new tab"
  - "AC-013.12 says how long log lines are kept"
**Dependencies:** Task 28, platform Task 42
**Visible result:** on staging, an attempt opens its own log lines in Grafana.
**Estimated size:** small

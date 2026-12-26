---
module: identity
date: 2026-10-25
---

# Design: identity — current frontend delivery

Master: artifacts/04-plans/identity/design.md
Spec: artifacts/03-modules/identity/spec.md

The opening sections document the original frontend delivery. See [KAN-539](#jira-identity-synchronisation--kan-539)
for the Jira synchronisation and its backend and frontend slices.

## Architecture Overview

Deliver KAN-107–110 sequentially using the existing Admin routes, shared UI kit, generated API hooks and MSW data. This file groups the requested frontend work under the workspace's current iteration; Jira's S2 labels and dates are unchanged.

## Data Model

Use the master plan's user list, detail, mutation, lookup and handover contract areas. Keep actual endpoint/schema additions with the story that consumes them. No production backend changes.

## Key Decisions

Use the approved MSW approach and existing project stack. One issue branch and user-approved feature commit per task, followed by its harness commit. The hook approval command must be run by the user before code can start.

## File Structure

See the master's feature-local outline and the exact paths in tasks.md. Do not pre-create unused components.

## External Dependencies

No new dependencies.

## Edge Cases & Risks

The master plan's numbered risk table applies in full. Tasks 1–4 explicitly map its High-severity cases to verification. Risk verdict: CAUTION, with atomic mock mutations, rejected-operation tests, generated contracts and clearly scoped backend limitations as mitigations.

## Task 3 integration note
User approved the minimal central mock-session adapter for KAN-109/110, requiring FE Lead review. Follow the master's approved bridge note; retain unchanged session fixtures and keep the adapter implementation feature-local. No other shared/app edit is authorized by this note.

## KAN-111 preparation — draft

Master: artifacts/04-plans/identity/design.md, "KAN-111 preparation — 2026-10-29".
Spec: artifacts/03-modules/identity/spec.md, STORY-008 / AC-008.1–008.9.

The user selected preparing the scope/spec now and waiting for KAN-109/110 to merge into main before code. This is preparation in the current plan folder, not a change to Jira sprint dates. Reuse the included Project handover and its existing popup/mutation contracts; no standalone screen or endpoint. Reconcile the merged code against the master's risk table, implement only gaps, and retain existing Space behavior. Approval of the new spec and merged KAN-109 permit the first caller slice (user continuation request, 2026-10-30); the KAN-110 caller and final completion wait for KAN-110 on main. Full frontend verification, browser inspection and a user commit checkpoint apply; KAN-112 remains separate.

## KAN-112 — Task 22: Space handover

Master: artifacts/04-plans/identity/design.md, "KAN-112 — Space handover — 2026-10-31".
Spec: artifacts/03-modules/identity/spec.md, STORY-009 / AC-009.1–AC-009.9.

User approved the master design and placement in iteration 1 on 2026-10-31 after approving the spec. Reuse UC-06/07 caller flows, the shared handover popup, existing generated models and atomic mutable MSW helpers. Expand the existing OpenAPI proposal's descriptions; no new endpoint, model, dependency or backend implementation. Exercise master risk rows S1–S8: eligibility and stale choices, exactly the affected Space set, multi-Space/mixed-Project atomicity, cancellation/failure/retry, loading/refetch/pending controls and retained history. Task 22 owns implementation, browser evidence, trace and the required frontend checks. Runtime changes require a demonstrated gap; commit and push remain separate user checkpoints.

## STORY-003 My Profile — KAN-160 (2026-10-31)

Master: artifacts/04-plans/identity/design.md, "STORY-003: My Profile — KAN-160 plan, 2026-10-31".
Spec: artifacts/03-modules/identity/spec.md, STORY-003 / AC-003.1–003.14 and AC-002.7.

Tasks 15–18: the web app on MSW mocks (D1), stacked on `chore/KAN-231-identity-plan` (PR #94). Two new endpoints
under tag `profile` (`getMyViewableSpaces`, `getMySolutions`), each in its screen's PR; feature-local mocks read the
dev user with `getDevUser()`. No shared edit: in My Solutions only the Ticket ID of a `canOpen` row is a link
(`cells.link`, R1 A). Edge-case rows 53–81 of the master apply. The backend
(AC-003.4–.10, .17–.19) is Tasks 19a, 19b and 19c (KAN-301 plan, 2026-11-14).

## HLA change — Tasks 9b, 10, 11, 12, 14 (2026-11-03)

Master: artifacts/04-plans/identity/design.md, "HLA change, 2026-11-03" and "Data model (Q8, HLA Q2–Q4)".
Spec: artifacts/03-modules/identity/spec.md, Changelog row 2026-11-03.

Aligns identity's backend plan with the multi-tenant HLA (KAN-231 step 2, Hiếu: Q1–Q4 = A). The Platform Console on
`admin.` stays (Task 11). Sign-in states and hand-off codes move to the Platform / Tenant Registry database in Task 14;
Tasks 8–9 keep their tables until then. Sessions live in Redis (Task 10; local stack and tests use a Redis container).
One database per company: the account tables have no `workspace_id` and email uniqueness across the platform goes
through the registry (Tasks 9b and 14). Task 9 is unchanged. New edge-case rows 90–93 apply to Tasks 9b, 10 and 14.

## Keycloak re-plan — Tasks 23–31 (2026-11-05, KAN-275)

Master: artifacts/04-plans/identity/design.md, "Keycloak re-plan: STORY-001 sign-in and STORY-002 logout".
Spec: artifacts/03-modules/identity/spec.md, Changelog row 2026-11-05 (AC-001.52–.73, AC-002.8). ADR: `docs/adr/0003-keycloak-sign-in.md`.

Replaces the sign-in mechanism of Tasks 8, 9, 9b, 10, 11 and 12 with Keycloak 26.x (K1–K14): Spring Security's OAuth2
client against the realm `tsolve`, one Organization and one Google IdP per Workspace, the authorization request in
Redis, the callback on the Workspace site creating the Redis session. Tasks 8, 9 and 9b stay Done and their code is
removed by Task 24; Task 10's uncommitted tree is salvaged into Task 26; Tasks 11 and 12 become Tasks 29 and 30;
Task 14 keeps the platform adapters and the `FirstAdminCreator` but no longer moves sign-in tables. Feedback first:
Task 23 lets Hiếu sign in locally through Keycloak. Edge-case rows 103–124 apply. No open question.


## Task 23 split and the QA answers — KAN-276 (2026-11-05)

Master: artifacts/04-plans/identity/design.md, "Keycloak re-plan", rows 103–105, 110, 111, 114, 115, 122.
Spec: artifacts/03-modules/identity/spec.md. No acceptance criterion changes: every answer below fits AC-001.1, .52–.55 as written.

QA step 1 of Task 23 asked eight questions; the user answered on 5/11. Each is chosen / alternatives / rationale:

| QA | Chosen | Alternatives | Rationale and where it binds |
|----|--------|--------------|------------------------------|
| 1 | B: a prerequisite PR, Task 23a (Redis starter, compose service and config, `identity/dev` lookup, `slug` and `organizationId` on `WorkspaceRef`) | A: Task 23 adds them (11–12 files); C: wait for Task 26a | Keeps Task 23 at 8 production files. Tasks: 23a, 23. Task 25b no longer adds the two `WorkspaceRef` fields or creates `DevWorkspaceLookup`; it keeps the AC-001.48 refusal. |
| 2 | A: the success handler forwards in the same request to the dev-profile `DevClaimsController`; outside `dev` a success answers 302 `/login?error=MSG06` with one WARN until Task 26a | B: claims in Redis behind a single-use key; C: 501 outside `dev` | Nothing stored, nothing in a URL (row 122 stays closed). Task 23. |
| 3 | A: `admin.` sign-in start keeps the old path in Task 23, the callback on `admin.` answers 404 until Task 29 | B: 404 on `admin.` start now | The AC-001.28 test stays green; AC-001.28 is Task 29. |
| 4 | A: "both discovery documents" are the realms `tsolve` and `tsolve-ops`; Task 23 checks `tsolve`, Task 29 adds `tsolve-ops` | B: one realm read at two URLs | Row 111. |
| 5 | B: Keycloak unreachable at start gives a WARN naming the issuer; a mismatch on a reachable document fails start-up; no later re-check | A: fail start-up; C: B plus a background re-check | Row 110: signed-in sessions continue while Keycloak is down, so an API restart must not depend on it. |
| 6 | A: `TSOLVE_SIGNING_KEY` and `GOOGLE_*` stay required, `KEYCLOAK_WEB_CLIENT_SECRET` is added; Task 24 removes the old ones | B: old values optional now | The old classes live until Task 24. |
| 7 | A: WireMock `fake-google` with response templating and a JWT-signing extension (the nonce is encoded into the code, the token stub signs per request); the dev and CI IdPs are type `oidc` pointing at it | B: one pre-signed long-lived token; C: another mock server | Keycloak's `google` type has fixed Google URLs. The nonce check stays on in dev and CI (rows 103, 122). Real Google `hostedDomain` is not testable here (runbook, Task 28). |
| 8 | A: the redirect URI's origin comes from the request, with `server.forward-headers-strategy=framework` behind Caddy | B: `WorkspaceRef.siteHost` plus a configured scheme | The host has already resolved to a Workspace; Keycloak's exact match is the guard (AC-001.54); local ports keep working. |

Non-scope notes (kept out of Task 23): an optional real-Google IdP turned on by `.env` (`GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`) for a manual smoke test belongs to the Keycloak provisioning task (Task 28) and the runbook; a real Google Workspace or Cloud Identity domain is a prerequisite of the staging smoke test and of production readiness (`hd` exists only for Workspace domains), not of Task 23; Microsoft Entra ID is NOT in scope and needs a separate Change Mode decision.

Test size: the QA plan has 84 test methods for the old Task 23 against a rule of about 12 per task. Decided 6/11: Task 23 is split into three slices, each with a "Test scope" line, QA step 1 re-run on each: Task 23 (realm, compose, start-up check, 22 tests), Task 23b (sign-in start and the Redis authorization request, 28), Task 23c (callback and the round trip, 34). The boundary moved from the QA proposal: the Redis repository went to the start slice and the end-to-end test, with `AuthSecurityConfig`, to the callback slice; QA answers 2–8 bind the slice named in `tasks.md`.

## User List backend — KAN-107, Task 32 (2026-11-07)

Covers AC-004.9 to AC-004.18. Decisions of the user (Dương, 07/11): Q1–Q4 = recommendation (spec Changelog).

- **Caller.** The endpoints depend only on what `main` already has: `@PreAuthorize("hasRole(ADMIN)")` with the
  `TSolveUser` in the security context, and `TenantScope.currentWorkspaceId()` for the bound Workspace, like the Review
  controllers. No session filter, no `identity/session` package, no `WorkspaceSessionBinding`, no `TenantContext`
  (PR #119's files stay dropped, KAN-275 Q15). Unauthenticated and non-Admin answers come from `SecurityConfig` and
  `GlobalExceptionHandler` as today (401 MSG07, 403 MSG08).
- **Interim mock (AC-004.17).** `vn.tsolve.identity.mock`, all `@Profile("identity-mock")`: `MockSignedInCallerFilter`
  (a servlet filter registered in the web chain before authorization; only when the context holds no authentication,
  so the owners' `WebSessionFilter` wins once it exists) reads `tsolve.identity.mock.account-email` and
  `tsolve.identity.mock.workspace-id`, binds the Workspace with `TenantScope.runIn` around the rest of the chain,
  re-reads the Account and its Roles, and sets a `TSolveUser`; a missing or Deactivated Account leaves the request
  signed out. `MockUserListSeeder` (AC-004.18) inserts the missing demo rows at start-up inside `runIn`. Javadoc on
  each: "replace when KAN-275 workspace-session (Tasks 26a/26b) lands". Never in tests' default context or `prod`.
- **Schema.** Changeset `019-identity-user-role-department.sql` (author `identity`): `user_role` (`id UUID PK
  DEFAULT gen_random_uuid()`, `user_id UUID NOT NULL → app_user(id) ON DELETE CASCADE`, `role VARCHAR(30)` CHECK in
  `TICKET_RESOLVER, PROJECT_MANAGER, KNOWLEDGE_MANAGER, ADMIN`, `assigned_at TIMESTAMPTZ NOT NULL`, UNIQUE
  `(user_id, role)`), and `app_user.department_id BIGINT NULL → department(department_id)` with an index. Baseline
  names; key types follow `main` (UUID `app_user.id`, BIGINT `department_id` with the UUID `public_id` exposed).
  Task 26b reuses this table instead of adding its own.
- **Read.** `UserListService` / `UserListServiceImpl` (read-only transaction) → `UserListRepository`, a native SQL
  query (count + page) on `app_user` left-joined to `department`, roles aggregated from `user_role`; filters bound as
  parameters, `q` escaped for `LIKE`; sort whitelist with `lower(...)` and `NULLS FIRST`/`LAST` and `id` tie-break.
  Departments: `department` where `status = 'ACTIVE'` ordered by `lower(name)`. The service asserts a bound Workspace
  first (`TenantScope.currentWorkspaceId()` throws → 500 MSG06). Lenient paging like the MSW mock: an unknown sort
  falls back to the default, `size` is capped at 100.
- **Tests.** Unit: query parsing (q length/escape, sort whitelist, paging). `@WebMvcTest`-style: 401/403/400.
  IT with `TwoTenantDatabases`: rows in `tenant_b` never appear for ACME; filters, sort, paging; departments list;
  mock filter with the profile on (signed in) and off (401); seeder idempotent.

## Add user backend — KAN-108, Task 33 (2026-11-07)

Covers AC-005.9 to AC-005.17; decisions Q1–Q3 of 07/11 (spec Changelog). Builds on Task 32 (same caller, same
`identity-mock` profile).

- **Schema.** Changeset `020-identity-space-manager.sql` (author `identity`): `space` (`space_id BIGSERIAL PK`,
  `public_id UUID NOT NULL UNIQUE DEFAULT gen_random_uuid()`, `department_id BIGINT NOT NULL UNIQUE → department`,
  `name VARCHAR(100) NOT NULL`, `status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE'` CHECK `ACTIVE, HIDDEN`) and
  `space_manager` (`space_id BIGINT PRIMARY KEY → space` — the key makes one Knowledge Manager per Space —
  `user_id UUID NOT NULL → app_user(id) ON DELETE CASCADE`, `assigned_at TIMESTAMPTZ NOT NULL`, index on `user_id`).
  Key style follows `department` on main; the wiki module reuses both.
- **Write.** `UserCreationService` / impl, `@Transactional`: validate in the mock's order (email required → length
  on the raw input → format + company domain → duplicate in this Workspace → roles → Department → Spaces → occupied
  Space), claim the email in `WorkspaceEmailRegistry`, insert `app_user`, `user_role`, `space_manager`, record the
  audit event, return the `UserAccount` read back through Task 32's repository mapping. A unique violation on
  `space_manager` (race) maps to 409 MSG117 and a unique violation on `app_user.email` to 409 MSG11. Field errors
  use the existing `fieldErrors` Problem shape the frontend reads.
- **Ports.** `WorkspaceEmailRegistry` (`boolean claim(UUID workspaceId, String email)`; `release` is removed by
  Task 14b, AC-005.16) in `identity.service`. `AcceptAllWorkspaceEmailRegistry` is the interim bean; from Task 14b it
  stays only where tenant routing is off (see "Workspace email adapter and backfill"). Company domain: `WorkspaceLookup.findById(bound).googleDomain()`, then the
  `identity-mock` property `tsolve.identity.mock.company-domain` (default `acme.test`).
- **Seed.** `MockUserListSeeder` also ensures one Active Space per demo Department (and one Knowledge Manager
  assignment for the seeded Knowledge Manager), so creation-options and MSG117 are visible in the demo.
- **Tests.** Unit: validation order and codes. MVC: 401/403/400. IT (`TwoTenantDatabases`): creation lands only in
  `tenant_a`; a duplicate email in `tenant_b` does not block ACME; MSG11/MSG111; MSG117 including two concurrent
  creations for one Space; registry refusal → MSG155 and nothing saved; creation-options; audit row.
## Update roles backend — KAN-110, Task 34 (2026-11-07)

Covers AC-007.8 to AC-007.23; the user's ten decisions of 07/11 (spec Changelog). Builds on Task 32 (caller,
`identity-mock` profile, `user_role`, `app_user.department_id`) and Task 33 (`space`, `space_manager`, changeset 020,
arriving by rebase onto `feat/KAN-108-identity-add-user-api`).

- **Endpoints.** `GET /api/v1/users/{userId}` (`getUserDetail`), `GET /api/v1/users/{userId}/handover-options`
  (`getUserHandoverOptions`), `PUT /api/v1/users/{userId}` (`updateUserRoles`), all `@PreAuthorize` ADMIN. `{userId}`
  is matched as a UUID pattern so `/departments` (Task 32) and `/creation-options` (Task 33) keep their mappings; a
  non-UUID or unknown id is 404 MSG04. Contract and MSW behaviour: `frontend/openapi/tsolve-api.yaml` and
  `frontend/src/features/users/mocks/{roles-handler,handover,state}.ts` (research note
  `kan-110-research.md`, file:line references).
- **Schema.** Changeset `023-identity-one-project-manager.sql` (author `identity`): partial unique index
  `uq_membership_one_manager ON project_membership (project_id) WHERE role_in_project = 'PROJECT_MANAGER'`
  (baseline rule; enforces AC-007.19). No history tables: former managers and memberships are kept in the
  `ROLE_CHANGE` audit details only.
- **Read.** `UserDetail` = Task 32's `UserAccount` row + `isCurrentUser` + `ticketResolverProjectIds` + `projects`
  (`UserProject.name` = `project.jira_project_key`; Projects without a Project Manager row are left out) +
  `managedSpaces`. Handover options: eligible recipients computed by one query per responsibility kind.
- **Write.** `UserRoleUpdateService` / impl in one `@Transactional` method, checks in the AC-007.20 order. Locks:
  `SELECT … FOR UPDATE` on the target `app_user` row; WHEN ADMIN is removed, on every Active Admin's `app_user` row
  (ordered by id to avoid deadlocks) before counting; on the recipients' rows before re-checking eligibility; on the
  requested `space` rows before the MSG117 check. A unique violation on `space_manager` maps to 409 MSG117; a
  violation of the one-Project-Manager index (only reachable by two concurrent handovers of the same Project) rolls
  the whole update back and answers 500 MSG06, logged. Apply: roles, Department
  (stored as sent, also for a non-PM), Spaces, handovers, membership changes (AC-007.19), one audit event.
- **Seed.** `MockUserListSeeder` adds, idempotently, Projects of a demo Department (two `ACTIVE`, one non-Active)
  managed by the seeded Project Manager, a second Project Manager eligible for one Department only (so one Project
  shows MSG59), and `MEMBER` rows for the seeded Ticket Resolver (MSG78).
- **Tests.** Unit: each check, its order, codes, params. MVC: 401/403/404/400 MSG06. IT (`TwoTenantDatabases`):
  detail and handover options; a full update with Project and Space handovers; MSG117, MSG56, MSG113, MSG59,
  MSG118, Hand Over Responsibilities MSG01, MSG78 with and without confirmation; rollback leaves every row unchanged;
  a BETA recipient/Project/Space is never offered or accepted; two Admins removing each other's Admin role at once →
  exactly one succeeds; two updates racing for one Space → one 409 MSG117.

## Account status backend — KAN-109, Task 35 (2026-11-10)

Covers AC-006.9 to AC-006.19; the user's three decisions of 10/11 (spec Changelog: audit as `ROLE_CHANGE`; Roles,
Department and `MEMBER` rows kept; seed a second Knowledge Manager). Builds on Task 34 (KAN-110, PR #170): its
`UserDetailRepository.handoverOptions`, `UserRoleUpdateRepository` locks and transfers, `UserDetailService.getDetail`.

- **Endpoint.** `PUT /api/v1/users/{userId}/status` (`updateUserStatus`) on `UserDetailController`, `@PreAuthorize`
  ADMIN, `{userId}` matched as a UUID; the controller's invalid-id mapping also covers `/{invalid}/status` (404 MSG04).
  Contract and MSW behaviour: `frontend/openapi/tsolve-api.yaml` (`UpdateUserStatusRequest`) and
  `frontend/src/features/users/mocks/{status-handlers,handover,state}.ts`. No contract change.
- **Schema.** None. `app_user.status` exists (changeset 006); the one-Project-Manager index is changeset 023.
- **Write.** `UserStatusUpdateService` / impl, one `@Transactional` method, checks in the AC-006.16 order (404 → MSG06
  shape → MSG56 → MSG112 → MSG59 → MSG118 → MSG01). It takes the same advisory lock as the role update
  (`serializeUpdates`), so status and role updates of one Workspace never interleave (AC-006.13), then the target row,
  the Active Admin rows (only for a deactivation of an Active Admin) and the recipients' rows before reading
  `handoverOptions` again. Apply: `transferProject(user, project, recipient, retainMember = holds TICKET_RESOLVER)`,
  `transferSpace`, then the new `UserRoleUpdateRepository.updateStatus`; nothing else of the Account is touched.
  The one-Project-Manager violation rolls back and answers 500 MSG06 as in Task 34.
- **Reuse.** The handover-list parsing (`Choice`, shape check → MSG06) and matching (→ MSG01 Hand Over
  Responsibilities) move from `UserRoleUpdateServiceImpl` into a package-private `HandoverChoices` helper used by both
  services; Task 34's behaviour and tests stay unchanged.
- **Audit.** One `ROLE_CHANGE` event (target `USER`, the Account) with `statusBefore`, `statusAfter`,
  `projectHandovers`, `spaceHandovers`; none when the status is unchanged and no handover applies.
- **Seed.** `MockUserListSeeder` adds, idempotently, `knowledge-replacement@roles-demo.test` (Active, KNOWLEDGE_MANAGER,
  no Space).
- **Tests.** Unit: each check, its order, codes, params, no-op without audit. MVC: 401/403/404/400 MSG06 and the
  `/status` invalid-id route. IT `UserStatusIT` (`TwoTenantDatabases`): deactivate with Project and Space handovers
  (memberships per AC-006.15, Account and Roles kept, audit row); activate; MSG56, MSG112, MSG59, MSG118, MSG01;
  rollback leaves every row unchanged; a BETA recipient is never accepted; two Admins deactivating each other at once →
  exactly one succeeds; the mock seed row.

## Scope checks — KAN-118, Task 36 (2026-11-10)

Covers AC-011.1 to AC-011.11; the user's four decisions of 10/11 (spec Changelog: a port in `identity` called from
code, the rules per Role, only the helpers before the code freeze, 403 MSG08 also for an unknown id).

- **Port.** `vn.tsolve.identity.service.ScopeAccessService` (`canAccessDepartment`, `canAccessProject`,
  `canAccessSpace`, `requireDepartment`, `requireProject`, `requireSpace`); impl
  `service/impl/ScopeAccessServiceImpl` (`@Service`, `@Transactional(readOnly = true)`), which calls
  `TenantScope.currentWorkspaceId()` first (unbound → `IllegalStateException`, 500 MSG06, AC-011.9) and returns false
  for a null argument without a query (AC-011.8). `require…` throws `identity/exception/ScopeAccessDeniedException`
  (`MessageCodeException`, 403, MSG08, no params) — the same shape as `ticket`'s `ProjectAccessDeniedException`.
- **Reads.** `repository/ScopeAccessRepository` (`NamedParameterJdbcTemplate`, like `UserDetailRepository`): three
  `SELECT EXISTS (…)` queries on the bound database. A common CTE-free fragment `scoped departments` of an Active
  Account:
  - own Department: `app_user.department_id` WHERE a `user_role` row `PROJECT_MANAGER` exists;
  - Departments of its Projects: `project_membership` → `project.department_id`, a `PROJECT_MANAGER` row only with the
    Role PROJECT_MANAGER, a `MEMBER` row only with TICKET_RESOLVER; Project status not filtered (ACTIVE and REMOVED).
  - `canAccessDepartment`: the Department is `ACTIVE` and in the fragment.
  - `canAccessProject`: a counted membership row of that Project, and the Project's Department `ACTIVE`.
  - `canAccessSpace`: the Space is `ACTIVE`, its Department `ACTIVE`, and either a `space_manager` row of the Account
    with the Role KNOWLEDGE_MANAGER, or the Space's Department in the fragment.
  - Every query also requires `app_user.status = 'ACTIVE'` (AC-011.7). ADMIN and EMPLOYEE appear in no predicate
    (AC-011.6). No write, no audit, no log line (AC-011.11).
- **Not changed.** `ticket` `ProjectAccess`, `review` `ReviewWorkspaceAccess`, `triage` `ManagedProjects`, `search`
  `VisibleScope` and their tests (spec Out of Scope). No schema change, no endpoint, no contract change.
- **Tests.** Unit `ScopeAccessServiceImplTest` (Mockito): null arguments → false with no query; `require…` throws
  MSG08 / 403 on false and passes on true; unbound scope propagates. IT `ScopeAccessIT` (`TwoTenantDatabases`, the same
  `@SpringBootTest` properties as `UserDetailIT` so the cached context is reused; ids `new UUID(118, n)`): each rule of
  AC-011.2 to AC-011.7 with a positive and a negative case — a Project Manager refused another Department, a Ticket
  Resolver with Projects in two Departments allowed both and refused a third, a member refused another Project, a
  Knowledge Manager refused a Space it does not manage, Admin-only refused, the Role removed while the row stays,
  deleted Department, Hidden Space, Deactivated Account, REMOVED Project still allowed; an id of tenant B is refused
  in tenant A and the same ids answer from B only when bound to B (AC-011.9); unknown ids → false (AC-011.8).

### Edge cases — STORY-011
- Stale rows after a Role change (AC-007.19 keeps `PROJECT_MANAGER` rows of non-Active Projects): counted only with the
  Role, so a former Project Manager gets nothing from them.
- A Project Manager whose `department_id` is null (data from before AC-007.13): only its Projects count.
- `space.department_id` is unique (one Space per Department); a Space of a deleted Department is refused even if its
  own status is still `ACTIVE`.
- Several Roles: the union of the rules (GBR-28), e.g. a Knowledge Manager who is also a Ticket Resolver.

## Several Knowledge Managers per Space — KAN-362, Tasks 38–39 (2026-11-17)

Spec: identity changelog 2026-11-17 (14 reworded criteria) and wiki changelog 2026-11-17. Decisions (Dương, 17/11):
- **Cap.** chosen: one to three Knowledge Managers per Space; alternatives: no cap / 2 / 5; rationale: enough to share
  a Department's Wiki while keeping clear ownership. MSG117 stays the cap error, text
  "`{space_name}` already has the maximum of 3 Knowledge Managers." (same code and `space_name` parameter).
- **Handover.** chosen: a Space needs a handover only when the outgoing Account is its only Active Knowledge Manager;
  alternatives: always hand over / never hand over; rationale: a co-manager already covers the Space, and a Space is
  never left without an Active Knowledge Manager.
- **Store.** chosen: changeset `047-identity-space-manager-many.sql` drops the `space_id` primary key of
  `space_manager` and adds `PRIMARY KEY (space_id, user_id)` (the baseline's key); `idx_space_manager_user` stays.
  Alternative: a separate join table; rejected, the baseline already has this shape. Rollback restores the single key
  only when no Space has two rows (precondition in the rollback comment).
- **Cap enforcement.** The cap is a count, not a key, so the services lock the requested `space` rows
  (`SELECT … FOR UPDATE`, ordered by `space_id` to avoid deadlocks) before counting `space_manager` rows, in the same
  transaction as the insert. Two creations or updates racing for the last place are serialized by that lock (AC-005.13,
  AC-007.14). The old "unique violation → MSG117" mapping goes away.
- **Affected Spaces.** `UserRoleUpdateRepository` gets `soleManagedSpaces(accountId, candidateSpaceIds)`: the Spaces of
  the Account, locked `FOR UPDATE`, with no other `space_manager` row whose Account is `ACTIVE` and holds
  KNOWLEDGE_MANAGER. Used by handover-options (AC-007.9), the update (AC-007.16) and the status change (AC-006.14), so
  two co-managers removed at once are serialized and the second one sees itself as the last.
- **Writes.** `transferSpace` becomes "insert the recipient's row (`ON CONFLICT DO NOTHING`)" plus the removal below;
  the outgoing Account's rows are removed: on deactivation all of them (AC-006.15), on an update those of the Spaces
  not in `spaceIds` (AC-007.19). `UserRoleUpdateRepository.Space.managerId` becomes `managerIds` (a list) for the
  options and checks.
- **Frontend.** The web app stops deciding from `user.managedSpaces` whether a handover is due: deactivation
  (`UserStatusActions`) and the role update (`useRoleUpdateFlow`) read `handover-options` and open the popup only
  when it has a Project or Space entry; otherwise deactivation shows the MSG57 confirmation (AC-006.2). The MSW mock
  keeps a list of manager ids per Space and mirrors the backend (cap 3, sole-manager rule, row removal). No OpenAPI
  change for identity.
- **Wiki (wiki Task 15).** `WikiSpaceSettings.knowledgeManager` becomes `knowledgeManagers: string[]` (OpenAPI change,
  `generate:api`); `WikiPermissionRepository` aggregates the Active Knowledge Managers' names (`ORDER BY lower(full_name)`),
  so the header query no longer fails with two rows; `SpaceSettingsPage` joins them with ", " or shows "—". Access
  checks (`AccessRepository`, `ScopeAccessRepository`) already use `EXISTS` and need no change; tests prove it with two
  managers.

### Edge cases — KAN-362
- Adding an Account to a Space it already manages (update) does not count against the cap (AC-007.14: "the Account
  does not already manage").
- A Deactivated co-manager does not count as "another Active Knowledge Manager"; going forward a deactivation removes
  its rows, so only data from before this change can hold such rows.
- A co-manager who holds the row but lost KNOWLEDGE_MANAGER does not count either (AC-007.19 removes the rows when the
  role is dropped, since `spaceIds` must then be empty).
- The recipient of a last-manager handover cannot already manage that Space (the outgoing Account is the only one).
- Two Admins removing the two co-managers of one Space at the same time: the row locks make the second request see
  itself as the last and require a handover (409 MSG118 when nobody else is eligible).
- Mock seed (`MockUserListSeeder`, AC-006.19) unchanged: the second Knowledge Manager still manages no Space.

## Jira identity synchronisation — KAN-539

Spec: artifacts/03-modules/identity/spec.md, STORY-012–016, decisions ID1–ID19 and the KAN-529 changelog.
ADR: [0005 — One-way sync from the tracker](../../../../../docs/adr/0005-one-way-sync-from-tracker.md).
Tasks 43–60 implement WP-09 and record the WP-11 handoffs. This section supersedes the earlier manual Project
role, hand-over and Jira-link designs where the current spec changed them.

### Ports and ownership (STORY-015)

- Ship `vn.tsolve.identity.service.ProjectRoles` first. Its four methods take the Project public UUID and, for
  the predicates, the Account UUID. Resolve the Workspace through `TenantScope` before evaluating the arguments.
  Return sets of Active Account IDs from `project_membership` (PROJECT_MANAGER and MEMBER respectively), with
  Manager precedence in the same Project. Null and unknown IDs produce empty/false. An unbound call fails.
  Cover both Managers in `ScopeAccessService` and remove the single-Manager index in a forward tenant migration.
- WP-07 owns the `ProjectResolvers` adapter. It delegates Manager and Resolver reads to identity's `ProjectRoles`
  and serves its stored default only while that Account is a Resolver. Tracker and review use the published ports.
  See `03-modules/identity/spec.md` (ID1) and `03-modules/project-integration/spec.md` (AC-022.3, AC-020.5).
- `ProjectCategoryDepartments.departmentOf(String jiraCategoryId)` returns the mapped Active Department's public
  UUID or empty. `AccountDirectory` resolves a UUID to an optional ID, email, full name and Active flag in the
  bound database, including a Deactivated Account if it exists. Port calls are read-only and emit no audit or ID logs.

### Jira mapping (STORY-012)

- Store the Jira ID/name and destination in the tenant tables `jira_role_mapping`, `jira_group_mapping` and
  `jira_category_mapping`. Use a unique Jira ID within each list and Department references for groups/categories.
  Keep the saved rows available to Admins when their Department becomes inactive. Exclude those rows from the
  effective mapping for sync and category discovery.
- Admin-only `GET/PUT /api/v1/identity/jira-mapping` (`getJiraMapping` / `updateJiraMapping`) return the three
  saved lists ordered by Jira name ignoring case. Protect PUT with CSRF and validate the whole body before replacing
  it atomically. A bad shape, duplicate ID, unsupported role or
  Department outside the bound Workspace's Active set gives 400 MSG01 (Jira mapping). Compare logical lists
  before writing the single ROLE_CHANGE audit with before/after. The running job uses its opening mapping snapshot.
- Admin-only `GET /api/v1/identity/jira-mapping/options` (`getJiraMappingOptions`) reads site project roles, groups and categories with
  the bound Workspace's `JiraServiceAccount`. Exclude `atlassian-addons-project-access`, sort by name ignoring case,
  then by project key. A role found in one team-managed project only carries that project's key, from `simplified` and
  `key` of the `/project/search` answer already read (AC-012.11, BUG-665),
  and include Active Department refs. Keep outbound reads outside transactions. A missing token, Jira error or
  10-second deadline for fetching the Jira options gives 503 MSG06, logging only the Jira status code when available
  (`03-modules/identity/spec.md`, AC-012.3). Authenticate and authorize before any service or Jira access (401 MSG07 /
  403 MSG08).
- Add the User List area's Admin-only `/users/jira-mapping` tab. Follow the OpenAPI-first workflow, feature-local
  generated hooks, TanStack Query and MSW. Provide the three selectors, an unmapped option, Save and MSG05.
  With unavailable options, show the saved mapping read-only, the catalog error and Retry. A failed save keeps
  unsaved selections. Shared routing or catalog work follows FE Lead review.

### Sync run and Account rules (STORY-013–014)

1. Use worker's tenant execution for the Active Workspace recurrence and CSRF-protected Admin
   `POST /api/v1/identity/jira-sync` (`startJiraSync`).
   `IDENTITY_JIRA_SYNC_INTERVAL_MINUTES` defaults to 15 and accepts values of at least 5. Both triggers use the same
   durable queue reservation. A concurrent enqueue returns 202 without creating a second run. Persist queued work
   with recovery for enqueue or worker interruption and claim it once for execution in the bound Workspace.
2. Read a consistent configuration snapshot, then gather all required Jira pages before account writes. Fetch site
   users, mapped groups and actors of mapped roles in Active Projects, including group-actor members. Use the
   Workspace's Jira App token and company domain. Apply the Jira read budget below. An incomplete read changes no
   identity data. Record FAILED independently with the final attempt's HTTP status when available and start the
   next run from the beginning. Use `jira_sync_run` to retain completed outcomes for both metrics.
3. Reconcile Accounts, Jira links and memberships atomically. Include only Active Jira people with visible matching
   company emails, compare email case-insensitively, report each skip and claim new emails via
   `WorkspaceEmailRegistry`. A claim is never released, also when tenant writes roll back
   (AC-005.16, AC-013.5). New Accounts are Active and JIRA. Take over matching T_SOLVE Accounts; keep unmatched T_SOLVE
   Accounts intact. Store the first 100 characters of the Jira display name and apply Task 42's one-to-one link
   in the same transaction. Before creating or updating Accounts, skip every Jira user whose email is shared by two
   or more users in the synchronised set (ignoring case), and every Jira user whose Jira account id is already linked
   to an Account the run does not match by email. Report each as `IDENTITY_CONFLICT` and preserve the existing links
   (AC-013.25). Compare unchanged links without refreshing their timestamps. One distinct mapped
   Active Department sets it, multiple clear it and flag a conflict, and zero clears both.
4. With mapped project roles, replace membership sets of Active Projects only. A mapped Manager outranks a
   mapped Resolver in the same Project. With no mappings preserve the rows. Derive PROJECT_MANAGER and
   TICKET_RESOLVER from resulting rows across Projects and preserve ADMIN and KNOWLEDGE_MANAGER. Serialize
   membership and account changes with the existing peer paths, sharing locks for the sole Active Project
   Manager check (AC-006.14) and last-Admin guard. Keep tenant bindings outside tenant transactions.
5. A missing Active JIRA Account becomes DEACTIVATED with REMOVED_FROM_JIRA. Preserve the last Active Admin and
   record `LAST_ADMIN_REMOVED_FROM_JIRA` in the run result and in one `ROLE_CHANGE` audit event for that Admin
   with actor “Jira sync” (ID10, AC-013.12). A warning-only run therefore records exactly one audit event.
   If the Admin's Account also changes, include the warning in the same event as its before/after values.
   Keep one audit per created or changed Account with actor “Jira sync” and before/after values. The AC-013.20
   no-event case applies to runs with neither Account changes nor the last-Admin warning.
   Reappearance reactivates only Accounts with REMOVED_FROM_JIRA. Existing sign-in and session rechecks apply.
6. Record `account_handover` and its unresolved Spaces when sync deactivates the only Active Knowledge Manager of a
   Space. Under the existing Space locks, close the hand-over once there are no unresolved Spaces. The Admin can
   complete an open hand-over from User Detail via the existing popup and DEACTIVATED status PUT with
   `spaceHandovers`, reusing AC-006.14–.17 and validating recipients again inside the transaction.
7. Expose the Admin-only last-run GET (`getJiraSyncRun`), including start/end, RUNNING/SUCCEEDED/FAILED, four Account
   counts, skipped Jira display names and reasons, and warnings. Before the first start, return the empty response
   defined below. A queued reservation leaves the previous response visible until execution starts
   (`03-modules/identity/spec.md`, AC-013.2, AC-013.19 and “Exposed by this module” → `JiraSyncRun`).
   The mapping tab reads it and has a separate Sync now action.
   Reuse the generated client and invalidate the run query after an accepted POST. Refresh active run status with
   the existing background request convention, including after an accepted POST while the reservation can still be
   queued. Both endpoints enforce 401/403 before returning results or queuing.
8. Add `source`, nullable `deactivationReason`, `departmentConflict` and `handoverOpen` to UserAccount and UserDetail.
   ID12 keeps Add user and the optional manually assigned Department. Newly added and first-Admin Accounts have
   source T_SOLVE. A JIRA Account keeps its Jira name through sign-in. Backend role/status mutations reject changes
   to derived roles and the JIRA Department, retain manual roles and managed Spaces, and refuse manual activation
   for REMOVED_FROM_JIRA with 409 MSG_NEW_IDENTITY_1 after request-shape validation. Keep the sole Active Project
   Manager deactivation refusal (MSG_NEW_IDENTITY_2); sync itself can deactivate that Manager.
   Coordinate the retirement of the manual Jira-link confirmation with WP-01, keeping the existing link lookup
   for consumers. Coordinate removal of the Project member write entry points with WP-07 under decision ID2.
9. User List/Detail show the exact source, conflict, hand-over and removal marks from STORY-014. JIRA email, full
   name, Department and derived roles are labelled “From Jira” and read-only. T_SOLVE Department remains editable.
   Disable Activate for REMOVED_FROM_JIRA with the catalog message. Keep unsaved form state on 400 MSG01.
   Keep the Add user route and show “Added by hand” for T_SOLVE.

### Project Manager hand-over (STORY-016)

Compare Active Project Manager sets inside the committed reconciliation. Stage one `project_handover_pending` entry
per affected Project and previous Manager with the originating run ID. A removed PROJECT_MANAGER row or sync
deactivation qualifies; adding Managers alone does not. Use Managers added in that run, otherwise those remaining.
With no Manager, keep the entry until the first later run that supplies Managers. If the previous Manager is one of
them, delete the entry instead: nothing was handed over (AC-016.7, BUG-667). Save the chosen recipients before
delivery so a retry can replay the same target, recipients and event key.

After commit, publish `ProjectHandedOver` (Project public ID, previous Account ID, recipient Account IDs, time).
The notification-owned synchronous listener calls `NotificationService.notify` with both sides,
PROJECT_HANDED_OVER and target PROJECT (public ID, Jira key as
title, Department name as projectName). Text is “Handed over from <previous> to <recipients>” with full names or
email fallbacks, recipients comma-separated. Keep the entry pending if the listener or notification throws and retry
at the next run with the original `<run id>:<previous Account id>`. Notification deduplicates by recipient, type and
target; coordinate replay-safe Knowledge gap processing with WP-13. Review follows `ProjectRoles` and the Project;
identity moves no review, Solution, decision or Knowledge gap rows.

### Platform handoff — KAN-529

- `FirstAdminCreator.hasSignedIn(workspaceId, accountId)` uses the caller's existing `TenantContext.runIn` binding,
  requires an exact Workspace match and a present Account, and returns whether `first_sign_in_at` is set, independent
  of Workspace or Account status. It is a read-only lookup with no email logging. Platform owns the interface
  and resend flow (platform Task 28).
- Follow the platform collector and `TenantMetrics` conventions. Read all catalog Workspaces under individual
  bindings at startup and every `TENANT_METRICS_INTERVAL_MINUTES` (default 15). Count Accounts by
  `last_sign_in_at` in the preceding 24 hours for `tsolve_active_users_24h{workspace}`, including real zeroes.
  Read the latest SUCCEEDED and FAILED end times independently in Unix seconds for
  `tsolve_jira_sync_last_success_timestamp_seconds` and `tsolve_jira_sync_last_failure_timestamp_seconds`,
  each with `workspace` (site name) and `sync="users"`. A missing outcome has no series. A tenant read failure
  removes just the affected series and logs the site name and gauge name. Expose via `/actuator/prometheus`.
- Platform Task 33 owns the Grafana deployment and realm addition. Identity reviews the confidential `grafana`
  client in `tsolve-ops` and verifies standard flow only, S256, the exact `https://grafana.<base>/login/generic_oauth`
  redirect, `email` and `email_verified` claims, and the AC-001.66 second factor for every user.

### Design decisions

| Decision | Choice | Alternative considered | Reason |
|---|---|---|---|
| Empty last-run fields (Tasks 54–55) | Before the first start, return 200 with `status`, `startedAt` and `finishedAt` null, four zero counts, and empty `skipped` and `warnings` arrays. Keep `finishedAt` null while running. | Nullable counts and arrays | The `JiraSyncRun` contract in `03-modules/identity/spec.md` calls for null fields before the first run and types counts and lists as integers and arrays. The UI can use `status == null` to recognize the empty state. |
| Jira read retries (Task 50) | Give each required Jira HTTP read, including a paginated request, one 10-second budget shared by up to three attempts. Cap early attempts to leave time for the remaining attempts. With no App token, fail immediately. | Restart the 10-second clock on each attempt | This bounds the time spent on each read and permits all three attempts under AC-013.18. The options request uses its own 10-second deadline under AC-012.3. Both criteria are in `03-modules/identity/spec.md`. |
| Missing Jira HTTP status (Tasks 50, 54) | Persist run status `FAILED` and a nullable integer `jiraStatusCode`. Store null when the final failure has no HTTP response, including missing token or timeout. | Store a synthetic HTTP code | AC-013.18 requires a failed run. A nullable column preserves the distinction between a transport failure and a response from Jira. The last-run response follows AC-013.19. |
| Jira directory wiring (Tasks 46, 50) | Identity owns `JiraDirectoryReader` and a narrow credential port with an identity DTO. A workspace adapter implements the credential port using the same bound lookup as `WorkspaceJiraServiceAccount.current()`. Identity's reader follows the existing gateway Bearer and status-only error handling in `tracker/client/JiraClient.java`. | Import the tracker client or workspace implementation into identity | Workspace already depends on identity. Implementing the consumer's port on the provider side keeps imports in one direction and reuses token lookup. Sources are `backend/AGENTS.md` §1 and `backend/src/main/java/vn/tsolve/workspace/service/impl/WorkspaceJiraServiceAccount.java`. |
| Active Project read wiring (Task 50, WP-07) | Identity declares a read port with a small DTO for the Active Project public UUID, Jira ID/key and Department name for hand-over. A dedicated project-owned adapter implements it against its own read repository. Its lookup only queries the bound database and has no callback to identity services. | Call the general `ProjectService` from identity | The project module can consume `ProjectRoles` without identity importing project types or introducing a cyclic service call. See `03-modules/identity/spec.md` (AC-013.3, AC-016.2 and “Required from other modules”), `03-modules/project-integration/spec.md` (“Required from other modules”), and `backend/AGENTS.md` §1. |
| Hand-over notification wiring (Task 53, WP-14) | Notification owns a synchronous `ProjectHandedOver` listener and calls its own `NotificationService.notify`. Use the staged delivery data and propagate the failure to identity's after-commit dispatcher so it keeps the entry pending. | Inject `NotificationService` into identity or deliver asynchronously | Notification already consumes identity's Account directory. The listener gives dependency flow from notification to identity and lets AC-016.4 observe delivery failure. See `03-modules/architecture.md` (“Communication Patterns”) and `03-modules/notification/spec.md` (“Exposed by this module” and “Required from other modules”). |

### Risks and verification

- Test two Workspace bindings, queue races, a worker interrupted after claiming, failed/partial Jira reads, tenant
  rollback after a registry claim, retries after committed delivery failure, two Active Managers and a last Admin.
  Test a stale role edit and a hand-over recipient who loses eligibility between loading and submitting.

## Workspace email adapter and backfill — KAN-247, Task 14b (2026-12-23)

The decisions and Edge Cases & Risks rows 163 to 168 are in `Master: artifacts/04-plans/identity/design.md`, same
heading. Spec: `artifacts/03-modules/identity/spec.md` (AC-005.16, AC-005.18 to AC-005.20, AC-013.5).

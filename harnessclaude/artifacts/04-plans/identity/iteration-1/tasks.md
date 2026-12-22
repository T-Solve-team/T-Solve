---
module: identity
date: 2026-10-25
total_tasks: 31
owner: Dev
---

# Tasks: identity

Spec: artifacts/03-modules/identity/spec.md
Master: artifacts/04-plans/identity/design.md

## Task 1: Workspace User List — KAN-107

**Story:** STORY-004
**Feature:** user-list
**Description:** Replace the User List placeholder with search, role/status/Department filtering, pagination and sorting. Enforce the 100-character search limit with MSG02 and retain overlong input without changing the current query or URL. Preserve URL state, use the registered Admin guard, and handle loading, retry and MSG04. Add only the list and lookup contract needed by this screen; generate its hooks and implement Workspace-scoped MSW data.
**Files:**
- Modify: `frontend/src/features/users/pages/UserListPage.tsx`
- Create as needed: `frontend/src/features/users/components/UserListToolbar.tsx`, `frontend/src/features/users/components/UserListTable.tsx`, `frontend/src/features/users/hooks/useUsers.ts`, `frontend/src/features/users/mocks/data.ts`
- Modify: `frontend/src/features/users/mocks/handlers.ts`, `frontend/openapi/tsolve-api.yaml`
- Generate only: `frontend/src/shared/api/generated/**`
- Test: `frontend/src/features/users/pages/UserListPage.test.tsx`, `frontend/src/features/users/mocks/handlers.test.ts`
**Dependencies:** User-run spec approval, plan validation and normal module status transitions.
**Estimated size:** medium
**Verification:** Tests name AC-004.1–AC-004.8 and cover master risk rows 1–6, 17 and 18. Run all required frontend checks and regeneration drift check. Inspect browser rendering at 1366 × 768. Stop for user approval of `feat(identity): add workspace user list (KAN-107)` before committing and before Task 2.

## Task 2: Add user — KAN-108

**Story:** STORY-005
**Feature:** add-user
**Description:** Implement User Detail creation mode, email validation, required role assignments and creation feedback using generated types and mutable MSW handlers. Preserve form input on failed requests. Include duplicate and Deactivated-account email errors.
**Files:**
- Modify: `frontend/src/features/users/pages/UserDetailPage.tsx`, `frontend/src/features/users/mocks/handlers.ts`, `frontend/src/features/users/mocks/data.ts`, `frontend/openapi/tsolve-api.yaml`
- Create as needed: `frontend/src/features/users/hooks/useUserMutations.ts`
- Generate only: `frontend/src/shared/api/generated/**`
- Test: `frontend/src/features/users/pages/UserDetailPage.test.tsx`, `frontend/src/features/users/mocks/handlers.test.ts`
**Dependencies:** Task 1 verified and committed with user approval; next issue branch follows team conventions.
**Estimated size:** medium
**Verification:** AC-005.1–AC-005.8; master risks 7–10, 17 and 18; all frontend checks and browser inspection. Stop for approval of `feat(identity): add workspace user accounts (KAN-108)` before committing and before Task 3.

## Task 3: Account status and required handover — KAN-109

**Story:** STORY-006
**Feature:** account-status
**Description:** Add existing-user loading and status controls, confirmations, self/last-Admin protection, and required atomic handover for managed Projects and Spaces. Retain history and unchanged state on failure/cancel.
**Files:**
- Modify: `frontend/src/features/users/pages/UserDetailPage.tsx`, `frontend/src/features/users/hooks/useUserMutations.ts`, `frontend/src/features/users/mocks/handlers.ts`, `frontend/src/features/users/mocks/data.ts`, `frontend/openapi/tsolve-api.yaml`
- Create as needed: `frontend/src/features/users/hooks/useUserDetail.ts`, `frontend/src/features/users/components/HandOverResponsibilitiesModal.tsx`
- Generate only: `frontend/src/shared/api/generated/**`
- Test: `frontend/src/features/users/pages/UserDetailPage.test.tsx`, `frontend/src/features/users/mocks/handlers.test.ts`
**Dependencies:** Task 2 verified and committed with user approval; next issue branch follows team conventions.
**Estimated size:** medium
**Verification:** AC-006.1–AC-006.8; master risks 11–14, 17 and 18; all frontend checks and browser inspection. Stop for approval of `feat(identity): manage account status and handover (KAN-109)` before committing and before Task 4.

## Task 4: Edit roles and assignments — KAN-110

**Story:** STORY-007
**Feature:** user-roles
**Description:** Complete editing mode for roles, Department and managed Spaces; reuse handover, protect own Admin role, confirm Ticket Resolver removal, validate assignments atomically and invalidate affected session/list/detail queries.
**Files:**
- Modify: `frontend/src/features/users/pages/UserDetailPage.tsx`, `frontend/src/features/users/hooks/useUserDetail.ts`, `frontend/src/features/users/hooks/useUserMutations.ts`, `frontend/src/features/users/components/HandOverResponsibilitiesModal.tsx`, `frontend/src/features/users/mocks/handlers.ts`, `frontend/src/features/users/mocks/data.ts`, `frontend/openapi/tsolve-api.yaml`
- Generate only: `frontend/src/shared/api/generated/**`
- Test: `frontend/src/features/users/pages/UserDetailPage.test.tsx`, `frontend/src/features/users/mocks/handlers.test.ts`
**Dependencies:** Task 3 verified and committed with user approval; next issue branch follows team conventions.
**Estimated size:** medium
**Verification:** AC-007.1–AC-007.7; master risks 15–18; all frontend checks and browser inspection. Stop for approval of `feat(identity): update user roles and assignments (KAN-110)` before committing. Record production backend enforcement as unverified.

## Task 1R: Address User List review — KAN-107

**Story:** STORY-004
**Feature:** user-list-review
**Description:** Merge main without rewriting published history (user decision), preserve UC-01–03 and give UC-04–07 unique ids, change UserAccount.id to UUID, document 400, extract the toolbar, reset URL search validation, normalize filter values, show refetch pending state, and repair tests and defect records. Refresh PR #60 description and screenshot.
**Files:** `frontend/src/features/users/**`, `frontend/openapi/tsolve-api.yaml`, generated API output, `docs/bug-log.md`, identity harness artifacts.
**Dependencies:** Merged spec approved by user through harness CLI.
**Verification:** AC-004.1–AC-004.8, BUG-015 red/green, full frontend verify and deterministic API regeneration. Commit and push to existing KAN-107 branch as authorized. No merge into main.

## Task 6: Resolve PR #77 integration conflicts — KAN-108

**Story:** STORY-005
**Feature:** add-user-review
**Description:** Merge latest main into the published KAN-108 branch, preserve incoming UUID and site/session updates, reconcile mutable creation fixtures and history, align creation Department/Space references and validation with UUID contracts, and regenerate API output. Preserve both bug histories with unique ids.
**Files:** users feature, OpenAPI and generated output, docs/bug-log.md, identity tracking/reports and merged event stream.
**Verification:** Reproduce incompatible UUID Department validation, then full frontend checks,8/8 STORY-005 trace, browser creation with Department and Space, independent review, pushed PR #77 mergeability and exact-head CI. User authorized merge/push; never merge into main or force-push.

## STORY-001 tasks (KAN-103 / KAN-104 plan, 2026-10-28)

Tasks 7–12 (with 9b) build STORY-001 in feedback-first order (design: "STORY-001: central sign-in and the session per
Workspace site"); Task 14 is the platform follow-up. Every AC-001.1–AC-001.50 is in exactly one task. One PR per task, each on its own branch
`<type>/KAN-<n>-identity-<desc>` from an up-to-date `main`; several branches per Jira key are fine (Q12). Before
each commit: the full verify of the side the task touches (CLAUDE.md project rules).

**HLA change, 2026-11-03 (KAN-231 step 2, Hiếu: Q1–Q4 = A; design "HLA change").** The multi-tenant HLA changes Tasks
9b, 10, 11 (kept), 12 and 14; Tasks 8 and 9 keep their tables and tests until Task 14 moves them. Task 9 is unchanged.
Code conflicts of the step-1 check and their owners: C1 `sign_in_states` in the tenant changelog and C2 its JPA entity
and repository on the default datasource → Task 14 (the move to the registry database); C3 one datasource and one
changelog → `platform` (Task 14 only adapts); C4 `SignInStartController` resolves the host itself and does not check the
Workspace's status → Task 14 (`PlatformWorkspaceLookup` reads the bound Tenant Context; AC-001.10 still refuses a
suspended Workspace at the callback); C5 `AuthSecurityConfig`'s interim chain has no tenant step → be-foundation
`roles-security` and `platform` replace it (Task 10 waits for `roles-security`; Task 14 re-checks that the tenant step
runs before `WebSessionFilter`).

## Task 7: Login screen, sign-in contract and mock sign-in — KAN-229

**Story:** STORY-001
**Feature:** login-screen
**Acceptance criteria:** AC-001.40, AC-001.41, AC-001.42, AC-001.43
**Description:** Replace the Login placeholder with a centred antd card from the shared kit: logo, title, one "Sign in with Google" button and a message area that shows `useSignInMessage()` as text (SRS III.1.1.1 wording; no Figma frame, Q13). The button calls `startSignIn` with the `returnTo` of the Login URL and is pending after the click. In mock mode `startSignIn` opens the dev-only mock sign-in page `/dev/sign-in` (Q5), which offers each dev user and the outcomes cancel → MSG06, MSG09, MSG10, MSG122, MSG141 and suspended, then sets the dev user and opens `returnTo`, or opens `/login?error=…`. Add the four redirect endpoints to the OpenAPI file under tag `session` (Q6) and regenerate.
**What Hiếu can see or try:** `/login` shows the card with one button and no email or password field. `/login?error=MSG122&google_domain=company.example` and the other codes show their texts; `error=MSG07`, `error=MSG120` and `error=xyz` show an empty area. In mock mode the click opens the mock sign-in; each outcome lands on the role's page (or `returnTo`) or back on Login with its message, and "suspended" shows the MSG120 full page. The YAML shows the whole redirect contract.
**Files:**
- Modify: `frontend/src/features/auth/pages/LoginPage.tsx`, `frontend/src/shared/auth/sign-in.ts`, `frontend/src/app/router/routes.tsx` (the `/dev/sign-in` route, dev only), `frontend/openapi/tsolve-api.yaml`
- Create: `frontend/src/app/dev/MockSignInPage.tsx`
- Generate only: `frontend/src/shared/api/generated/**`
- Test: `frontend/src/features/auth/pages/LoginPage.test.tsx`, `frontend/src/app/dev/MockSignInPage.test.tsx`, `frontend/src/shared/auth/sign-in.test.ts`
**Dependencies:** user approval of the reworded spec (AC-001.42); the FE Lead's agreement to the `shared/auth/sign-in.ts` and `app/dev` edits (given 28/10, Q5).
**PR / Jira:** PR 1, branch `feat/KAN-229-identity-login-screen`, Jira KAN-229.
**Estimated size:** small–medium (~250 lines)
**Verification:** Tests name AC-001.40–.43; design risk rows 39 and 40. Targeted: `cd frontend && npm run test -- src/features/auth src/app/dev/MockSignInPage.test.tsx src/shared/auth/sign-in.test.ts`, then `npm run generate:api` with no diff. Browser check at 1366 × 768 in mock mode.

## Task 8: State values, sign-in start, authorize and the minimal login page — KAN-230

> **Superseded 2026-11-05 (KAN-275).** Done and merged; its state values, `authorize`, `login.` page and `sign_in_states` are removed by Task 24 (K12). The sign-in start and the `returnTo` filter stay (Task 23b).

**Story:** STORY-001
**Feature:** sign-in-start
**Acceptance criteria:** AC-001.1, AC-001.2, AC-001.3, AC-001.4, AC-001.5, AC-001.6, AC-001.28, AC-001.39
**Description:** Build the state core in `identity/signin`: the `sign_in_states` table, `SignedToken` (HMAC-SHA256 with `TSOLVE_SIGNING_KEY`), `SignInStateService` (create with exactly one target, `returnTo` filter, nonce and PKCE verifier on the server, 10 minutes, single use), `SignInStartController` for a Workspace site and for `admin.` (no `hd`), `AuthorizeController` on `login.` only (302 to Google with scope, state, nonce, PKCE `S256`, the redirect URI built from `TSOLVE_LOGIN_ORIGIN`, `hd` for a Workspace), `AuthHosts` (404 off `login.`), and `LoginPage` (the minimal HTML page with the exact Report3 text, no link, no script). Add `AuthSecurityConfig` for the four redirect paths, the env values of the design's Configuration table (startup fails without them) and `spring-security-oauth2-jose` in the pom. Written against the `WorkspaceLookup` / `TenantScope` ports with test doubles (Q11); the platform adapters come in this task only if platform Tasks 1, 4 and 5 are already on `main`.
**What Hiếu can see or try:** the tests show every state rule: a Workspace and an `admin.` start each answer 302 to `login.` `authorize`; `authorize` answers 302 to Google with `hd` for the Workspace only; a replayed, expired or edited state answers 400 with the MSG141 page; `authorize` on any other host answers 404. Once the platform adapters are in, `acme.localhost/api/v1/auth/sign-in` on the local stack leads to Google's account chooser for the company domain.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/AuthSecurityConfig.java`, `backend/src/main/java/vn/tsolve/identity/signin/{SignInStateService,SignInState,SignInStateRepository,SignedToken,SignInStartController,AuthorizeController,GoogleOidcClient,AuthHosts,LoginPage,SignInProperties}.java`, `backend/src/main/java/vn/tsolve/identity/signin/port/{WorkspaceLookup,WorkspaceRef,TenantScope}.java`, `backend/src/main/resources/db/changelog/changes/<next>-identity-sign-in-states.sql`
- Modify: `backend/pom.xml`, `backend/src/main/resources/application.yml`, `backend/src/main/resources/db/changelog/db.changelog-master.xml`, `.env.example`; ticket's `backend/src/test/java/vn/tsolve/ticket/service/impl/ImportConfirmIT.java` and `backend/src/test/java/vn/tsolve/ticket/controller/ImportControllerTest.java` (test properties only: the six new required env values and the new security chain; Q5, because the PR cannot be green without it)
- Test: `backend/src/test/java/vn/tsolve/identity/signin/{SignInStateServiceTest,SignedTokenTest,SignInStartControllerTest,AuthorizeControllerTest,LoginPageTest,SignInPropertiesTest}.java`, `backend/src/test/java/vn/tsolve/identity/AuthSecurityConfigTest.java`, `SignInStateRepositoryIT` (Testcontainers, the `ImportConfirmIT` pattern, needs Docker), test doubles in `backend/src/test/java/vn/tsolve/identity/signin/port/`
**Decisions (Hiếu, 2026-10-29):** Q1 `AuthSecurityConfig` also adds a second, lowest-order `SecurityFilterChain` (`anyRequest().authenticated()`, 401, no form login, no HTTP Basic), tested in `AuthSecurityConfigTest`; be-foundation `roles-security` replaces it later. Q2 `GET /api/v1/auth/sign-in` on a host that is no Workspace site and not the Platform Console origin answers 404, status only, no state. Q3 `SignInStateRepositoryIT`: the check constraint rejects `WORKSPACE` without `workspace_id` and `PLATFORM_CONSOLE` with one; `markUsed` returns 1 then 0, and 0 after `expires_at`. Q4 before the QA tests, a developer step adds empty skeletons of the Task 8 classes with the agreed signatures (methods throw `UnsupportedOperationException`, controllers mapped but answer 501). Q5 as in Modify above.
**HLA note (2026-11-03, Q2):** this task is done and unchanged. Its `sign_in_states` table and `SignInStateRepository` move to the Platform / Tenant Registry database and datasource in Task 14 (conflicts C1, C2); the `SignInState` javadoc and the `004` comment ("shared (non-tenant)") then say "Registry DB".
**Dependencies:** Task 7 is not needed. Platform Tasks 1 and 5 (KAN-99) and Task 4 (KAN-98) only through the ports (test doubles until they merge). be-foundation `problem-errors` is not needed: the failures are the HTML page and redirects, and the 404 test asserts only the status.
**PR / Jira:** PR 2, branch `feat/KAN-230-identity-sign-in-start`, Jira KAN-230 (Subtask of KAN-103).
**Estimated size:** medium–large
**Verification:** Tests name AC-001.1–.6, .28 and .39; design risk rows 19, 20, 38, 43 and 44. Targeted: `cd backend && mvn -Dtest='SignInStateServiceTest,SignedTokenTest,SignInStartControllerTest,AuthorizeControllerTest,LoginPageTest,SignInPropertiesTest,AuthSecurityConfigTest' -Dit.test=SignInStateRepositoryIT verify` (the IT needs Docker); full `mvn verify` before the commit.

## Task 9: The callback refuses forged, replayed or cookie-less returns and Google failures — KAN-231

> **Superseded 2026-11-05 (KAN-275).** Done and merged; the callback on `login.`, `SignInCookie` and `IdTokenVerifier` are removed by Task 24; the Workspace-site callback is Task 23c (K7, K12).

**Story:** STORY-001
**Feature:** sign-in-callback
**Acceptance criteria:** AC-001.7, AC-001.8, AC-001.9, AC-001.44, AC-001.45, AC-001.46, AC-001.47, AC-001.48, AC-001.49, AC-001.50
**Description:** First of the two Task 9 PRs (KAN-231 Q11). Login CSRF (design row 45, KAN-231 Q1–Q5): add `authorized_at` and `browser_binding_hash` to `sign_in_states` in a new changeset (Task 8's `004-identity-sign-in-states.sql` is not edited). `AuthorizeController` marks the state as authorized with one conditional update (the `IdentityClock` time passed as a parameter, `expires_at > :now`, never the database `now()`) and sets `__Host-TSOLVE_SIGNIN` (32 random bytes, base64url; HttpOnly, Secure, SameSite=Lax, Path `/`, no Domain, Max-Age 600) with its 302 to Google, which carries `Cache-Control: no-store`; a state already authorized gets the 400 MSG141 page and no cookie (`SignInCookie` makes, hashes and expires the cookie). Build `CallbackController` on `login.`: consume the state, take the target only from it, compare the cookie hash in constant time (MSG141 page without a match), find the state's Workspace through `WorkspaceLookup.findById` (gone → MSG141 page, AC-001.50; no Google domain → MSG141 page, AC-001.49), then Google's `error`, the code exchange (`GoogleOidcClient`, `RestClient`, 5 s / 10 s timeouts) and the ID token (`IdTokenVerifier` on `NimbusJwtDecoder`): any failure → `/login?error=MSG06` on the Workspace site (AC-001.8/.9). Every callback answer expires the cookie (AC-001.47). A Workspace with no Google domain is refused at sign-in start too (302 `/login?error=MSG141`, no state, `WARN` with the Workspace id only; AC-001.48) and at `authorize` (AC-001.49). Add `IdentityClock` (bean in `SignInConfig`) and move `SignInStateService` off the ticket module's `Clock` (KAN-231 Q9). Add the cookie to the `authorize` and `callback` operations of the OpenAPI file and regenerate. Interim answers (design "Sign-in and session rules"): a Platform Console state runs the shared checks (state, cookie, Google), then gets the 400 MSG141 page whatever their result until Task 11 (KAN-231 Q12); a Workspace state that passes the Google step, and a Jira-link state after the shared checks, get the same page until Task 9b and Task 12. Nothing is logged in by this task: no session, no Account, no link, no hand-off code. Tests use the fake issuer (WireMock + test JWKS, Q10); AC-001.7 is a two-Workspace test.
**What Hiếu can see or try:** the tests only (fake issuer), because `NoWorkspaceLookup` still answers 404 on every Workspace site (KAN-231 Q10). They show: the callback without the sign-in cookie, with another browser's cookie, or for a state never authorized → MSG141 page; a second `authorize` for one state → MSG141 page and no cookie; every callback answer expires the cookie; a Google cancel, a failed code exchange, each bad ID token → `/login?error=MSG06` on the Workspace site; a `?workspace=beta` parameter or a spoofed host is ignored; a Workspace with no Google domain → `/login?error=MSG141` at sign-in start and the MSG141 page at `authorize` and the callback; a deleted Workspace → MSG141 page.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/signin/{CallbackController,IdTokenVerifier,SignInCookie,IdentityClock}.java`, `backend/src/main/resources/db/changelog/changes/<next>-identity-sign-in-state-binding.sql`
- Modify: `backend/src/main/java/vn/tsolve/identity/signin/{AuthorizeController,SignInStartController,SignInStateService,SignInState,SignInStateRepository,GoogleOidcClient,SignInConfig}.java`, `backend/pom.xml` (WireMock, test scope), `backend/src/main/resources/db/changelog/db.changelog-master.xml`, `frontend/openapi/tsolve-api.yaml` (the cookie on `authorize` and `callback`)
- Generate only: `frontend/src/shared/api/generated/**`
- Test: `backend/src/test/java/vn/tsolve/identity/signin/{CallbackControllerTest,IdTokenVerifierTest,SignInCookieTest,FakeGoogleIssuer}.java`; extend `AuthorizeControllerTest`, `SignInStartControllerTest`, `SignInStateServiceTest`, `SignInTestBeans` and `SignInStateRepositoryIT` (the authorize-once update: 1 then 0; 0 after `used_at` or `expires_at`; the both-null-or-both-set constraint)
**Decisions (Hiếu, 2026-10-31, KAN-231 plan):** Q1 = A (`authorize` sets the cookie, the callback checks it, authorize-once); Q2 = B (separate random value, only its SHA-256 stored, constant-time compare); Q3 = A (one cookie, Lax, 600 s; two tabs at once → one or both tabs get MSG141 and start again: the later tab signs in only if its callback comes first, because the earlier tab's MSG141 answer expires the cookie; design row 47); Q4 = A (MSG141 page, state consumed); Q5 = A (all three targets); Q8 = A (no Google domain refused at all three steps); Q9 = C (`IdentityClock`); Q10 = A (ports and doubles); Q11 = B (this PR); Q12 = A (Console state → MSG141 page until Task 11); Q14 = A (Workspace gone → MSG141 page). Decided in planning: no `code` and no `error` → MSG06; no `email` claim → MSG06; new changeset for the new columns; the Workspace and Jira-link interim page (builder check, same rule as Q12).
**Dependencies:** Task 8 (merged). The ports and test doubles only; no platform task (KAN-231 Q10). Hiếu's approval of the 2026-10-31 spec change before any code.
**PR / Jira:** PR 3 (first of the two Task 9 PRs), branch `feat/KAN-231-identity-sign-in-callback`, Jira KAN-231.
**Estimated size:** medium–large
**Verification:** Tests name AC-001.7–.9 and AC-001.44–.50; design risk rows 20–23, 26, 34, 42, 45 and 47–52 (row 34: the tests assert the `__Host-TSOLVE_SIGNIN` attributes; the local browser check of the cookie on `http://login.localhost` and its `.env.example` note come with Task 10's local run, since no local sign-in reaches `authorize` while `NoWorkspaceLookup` answers 404). Targeted: `cd backend && mvn -Dtest='CallbackControllerTest,IdTokenVerifierTest,SignInCookieTest,AuthorizeControllerTest,SignInStartControllerTest,SignInStateServiceTest' -Dit.test=SignInStateRepositoryIT verify` (the IT needs Docker); `cd frontend && npm run generate:api` with no diff after the YAML edit; full `mvn verify` before the commit.

## Task 9b: Workspace and Account checks, the Account store and the hand-off code — KAN-235

> **Superseded in part 2026-11-05 (KAN-275).** Done and merged. `app_user`, `Account*`, `LocalTenantScope` and the two-Workspace test stay (adapted by Tasks 25a and 25b: `sub`, new check order). The hand-off code and `hand_off_code` are removed by Task 24 (K12).

**Story:** STORY-001
**Feature:** account-checks
**Acceptance criteria:** AC-001.10, AC-001.11, AC-001.12, AC-001.13, AC-001.14, AC-001.15, AC-001.16
**Description:** Second of the two Task 9 PRs (KAN-231 Q11). Add the `app_user` table (KAN-235 Q1 = A, then Hiếu 04/11: the Database Tables PDF wins on names, so the key is `id`, `full_name` is `VARCHAR(100)`, and the table has the two extra columns `first_sign_in_at` and `last_sign_in_at`, all in `00-baseline/T-Solve_Database_Tables.md`; the Java class stays `Account`; `user_role` and `AccountRole` move to Task 10) (HLA Q4, 2026-11-03: one database per company, so **no** `workspace_id` column; no base entity, no foreign key, no row-level security yet; `app_user.email` stored lower-case and unique inside the database; one email in one Workspace across the platform is the registry's `workspace_email`, called when an Account is added in STORY-005, not here) and `identity/account` (`Account`, `AccountStatus`, `AccountRepository`, e.g. `findByEmail` on the lower-cased column, and `AccountSignInService` for the lookup and the update, reached only inside `TenantScope.runIn`). Task 9b only reads Accounts: it has no `user_role` table and writes no role row (the table comes in Task 10; it stores four Roles, Employee is implicit). Add `LocalTenantScope` (the interim production `TenantScope`, a `ThreadLocal` cleared in a `finally`; `currentWorkspaceId()` throws outside `runIn`, and a nested `runIn` with another Workspace throws `IllegalStateException` without running the inner supplier, KAN-235 Q3 = A; design row 93). In `CallbackController`, replace Task 9's interim MSG141 page for a Workspace state by the rest of the AC-001.14 order: Workspace Active (MSG120), `hd` against the Workspace's Google domain ignoring case (MSG122 with `google_domain`), Account exists in the state's Workspace (MSG09), Account Active (MSG10), each as `/login?error=…` on the Workspace site; the Account lookup and update run inside `TenantScope.runIn(state.workspaceId)`, in that Workspace's database. On success set the full name from `name` (unchanged when the claim is absent, `""` or whitespace-only, else stored trimmed, KAN-235 Q2 = A; a name of more than 100 code points, the `VARCHAR(100)` column of the PDF, leaves the old name unchanged, see the design AC-001.16 note), record the sign-in time and the first sign-in time when there is none, update the Account first, then issue a hand-off code (KAN-235 Q5 = A: if issuing fails the sign-in time stays recorded, no session, 500) (`hand_off_code` table, key `id`, not in the PDF and listed in the companion under "Additions not in the PDF"; interim in today's only changelog and moved to the Registry DB by Task 14, HLA Q2; `HandOffCodeService.issue`; redemption is Task 10) and answer 302 to `/api/v1/auth/complete?code=…` on the Workspace site. Jira-link and Console states keep Task 9's interim page (Tasks 12 and 11). AC-001.15 is a two-Workspace test on two databases (HLA Q4: two databases of one Testcontainers Postgres, routed by a test `TenantScope` double and a test routing `DataSource`, in test sources only): Workspace B's Account email signing in on Workspace A gets MSG09, and B's Account is untouched because A's database does not hold it. No demo Accounts and no edit to platform Task 15's seed; they come with the platform follow-up (design "Ports").
**What Hiếu can see or try:** the tests only (fake issuer), while `NoWorkspaceLookup` answers 404. They show each failure in the AC-001.14 order (suspended → MSG120, wrong or missing `hd` → MSG122 with the domain, unknown email → MSG09, Deactivated → MSG10, and only the first failure reported), the case-insensitive match of email and `hd`, the full name and sign-in times written on success, and a 302 to `complete` with a hand-off code; B's Account is never found from Workspace A (two databases).
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/account/{Account,AccountStatus,AccountRepository,AccountSignInService}.java`, `backend/src/main/java/vn/tsolve/identity/signin/{HandOffCode,HandOffCodeRepository,HandOffCodeService}.java`, `backend/src/main/java/vn/tsolve/identity/signin/port/LocalTenantScope.java`, `backend/src/main/resources/db/changelog/changes/<next>-identity-app-user.sql` (table `app_user` only), `backend/src/main/resources/db/changelog/changes/<next>-identity-hand-off-code.sql`
- Modify: `backend/src/main/java/vn/tsolve/identity/signin/{CallbackController,SignInConfig}.java` (`SignInConfig` declares the `LocalTenantScope` bean), `backend/src/main/resources/db/changelog/db.changelog-master.xml`
- Test: extend `backend/src/test/java/vn/tsolve/identity/signin/CallbackControllerTest.java`; create `backend/src/test/java/vn/tsolve/identity/signin/CallbackAccountIsolationIT.java` (two Workspaces on two databases, AC-001.15, row 24), `backend/src/test/java/vn/tsolve/identity/signin/HandOffCodeServiceTest.java`, `backend/src/test/java/vn/tsolve/identity/signin/port/LocalTenantScopeTest.java`, `backend/src/test/java/vn/tsolve/identity/account/AccountRepositoryIT.java` (Testcontainers, the `SignInStateRepositoryIT` pattern, needs Docker: the unique lower-case email inside one database; two databases, so an Account of one is not found in the other)
**Decisions (Hiếu, 2026-10-31, KAN-231 plan):** Q10 = A (`LocalTenantScope`, later platform follow-up, no Task 15 seed edit); Q11 = B (this PR); Q13 = A (one email in one Workspace across the platform; design row 24 and the AC-001.15 test reworded). **HLA change (Hiếu, 2026-11-03, Q4 = A):** the interim `workspace_id` columns and the explicit Workspace id in repository methods are dropped; email uniqueness across the platform goes through the registry (Task 14 adds the adapter; STORY-005 calls it).
**Size (KAN-235 Q4 = B, Hiếu; KAN-231 Q11 = B):** stays one PR, accepted at about 28 tests and 14 production files.
**Dependencies:** Task 9 merged. The ports and test doubles only; no platform task (KAN-231 Q10).
**PR / Jira:** PR 3b (second of the two Task 9 PRs), branch `feat/KAN-235-identity-account-checks`, Jira KAN-235 (Subtask of KAN-103).
**Estimated size:** medium–large
**Verification:** Tests name AC-001.10–.16; design risk rows 24–26, 42 and 93. Targeted: `cd backend && mvn -Dtest='CallbackControllerTest,HandOffCodeServiceTest,LocalTenantScopeTest' -Dit.test=AccountRepositoryIT verify` (the IT needs Docker); full `mvn verify` before the commit.

## Task 10: Hand-off, session cookie and the per-request session rules — KAN-232

> **Superseded in part 2026-11-05 (KAN-275).** Never committed. Salvaged into Tasks 26a and 26b (Redis session, `WebSessionFilter`, `user_role`, dev seeder); `CompleteController`, `StartCookie`, the changesets `008` and `009`, and the dev fake Google are dropped (K9, K12, Q5, Q8).

**Story:** STORY-001
**Feature:** workspace-session
**Acceptance criteria:** AC-001.17, AC-001.18, AC-001.19, AC-001.20, AC-001.21, AC-001.22, AC-001.23, AC-001.24, AC-001.25, AC-001.26, AC-001.27, AC-001.51
**Description:** HLA change (Hiếu, 2026-11-03, Q3 = A): sessions live in **Redis**, not in a `web_sessions` table. Add the first read of Roles (Hiếu 04/11, moved from Task 9b): the `user_role` table (PDF names: `id`, `user_id`, `role`, `assigned_at`, unique per `(user_id, role)`; no `workspace_id`) in a new changeset, the `AccountRole` class and the read of an Account's Roles for the `TSolveUser`. Add `identity/session` with `WebSessionStore` (one Redis key per session, named by the SHA-256 of the cookie value, holding `kind`, `workspace_id`, `account_id`, `operator_email`, `site_host`, `created_at`, `last_activity_at`; design "Data model"). `CompleteController` redeems a hand-off code once (atomic `used_at` update with the `IdentityClock` time as a parameter, not the database `now()`, 60 seconds, only on the site it names; the update runs first, so a code shown on the wrong site is consumed and the site check then fails with MSG141, KAN-232 Q5, Q6), checks the start cookie (below), creates a new session and sets `__Host-TSOLVE_SESSION` (HttpOnly, Secure, SameSite=Lax, Path `/`, no Domain), then redirects to `returnTo` or `/`. `WebSessionFilter` applies, in the design's order: no session on `login.`/`api.`; MSG123 on a host or kind mismatch without ending the session; MSG07 past 8 hours or 60 idle minutes; the Account re-read with MSG10 for a Deactivated Account; a `TSolveUser` with the current Roles. The limits are checked in the application with `IdentityClock` from the stored times; the key's time to live is a backstop. A request without `X-TSolve-Background: 1` counts as activity. `SessionCleanup` is not built (N API replicas must not each run a scheduler). The `SessionEnded` `EXPIRED` event within 15 minutes (AC-002.4, STORY-002) is planned with KAN-106, not here: keyspace events or a worker job, chosen then, because an expiry event does not carry the Account id and Workspace id; this task stores both in the session so that either works. Add Redis to the local stack: a `redis` service in `docker-compose.yml` (Docker Desktop), `spring-boot-starter-data-redis` and `REDIS_HOST`, `REDIS_PORT`, `REDIS_PASSWORD` in `application.yml` and `.env.example`. Redis for sessions is not an eviction cache. AC-001.17 and .20 are two-Workspace tests.
**Added by the KAN-232 plan (Hiếu, 2026-11-04):**
- **Login CSRF at `complete` (Q7, AC-001.51).** Sign-in start on a Workspace site sets the host-only cookie `__Host-TSOLVE_START` (Secure, HttpOnly, SameSite=Lax, Path `/`, Max-Age 600, no Domain). Its SHA-256 travels sign-in state → hand-off code: a new `start_hash` column on each, each its own changeset (`<next>-identity-sign-in-state-start-hash.sql`, `<next>-identity-hand-off-code-start-hash.sql`). `SignInStateService`, `HandOffCodeService` and `CallbackController` (copy the hash) and the sign-in start controller are modified for it. `complete` reads the cookie, compares the hash in constant time and clears the cookie in every answer; no cookie or another browser's → `/login?error=MSG141`, no session, the code still consumed. The Platform Console target is Task 11's.
- **Filter rules (Q1, Q2, Q10).** Account row gone at the re-read → end the session, 401 MSG07. A session cookie that names no session on a Workspace site → anonymous request and `__Host-TSOLVE_SESSION=; Max-Age=0`. A session is honoured only on `admin.` or on a host that `WorkspaceLookup` resolves as a Workspace site; no `TSOLVE_API_ORIGIN`.
- **Dev profile only (Q2 earlier; Google refused `http://login.localhost:<port>/...` as a redirect URI, so the local run does not use real Google).** Spring profile `dev`: a dev-only `WorkspaceLookup` for `acme.localhost` and `beta.localhost`; hard-coded FAKE Google domains and emails for them; a dev seed of Accounts and Roles (idempotent; Liquibase `context: dev` or a dev-profile `ApplicationRunner`, as the QA plan says); and a dev-profile fake Google served by the backend itself (authorization, token and JWKS endpoints, signed with a throw-away key, letting the person pick a seeded Account). Real Google is used only from the staging deploy on, with the existing `GOOGLE_CLIENT_ID` / `GOOGLE_CLIENT_SECRET`.
- **`common/security` (Q11).** A small edit, the BE lead has agreed: `SecurityConfig` registers `WebSessionFilter`; `SecurityProblemWriter` gets the MSG10 and MSG123 texts.
- **Scope.** One task, not split (Hiếu), about 22+ production files. Logout (Q8) stays with KAN-106.
**What Hiếu can see or try:** sign in through the dev fake issuer on `http://acme.localhost:<port>` and see the `__Host-TSOLVE_SESSION` cookie set (`HttpOnly`, `Secure`, `SameSite=Lax`, `Path=/`, no `Domain`): a full sign-in end to end, the browser lands on `returnTo`, or on the role's page through `/`. DevTools shows a host-only HttpOnly `__Host-TSOLVE_SESSION` cookie (and `__Host-TSOLVE_START` cleared). Opening the same `complete?code=…` link in a second browser → `/login?error=MSG141`, no session. The same cookie copied to the other Workspace site or to `admin.` → MSG123. After 60 idle minutes → MSG07. Deactivating the Account → MSG10 at the next request.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/session/{CompleteController,WebSession,WebSessionStore,WebSessionFilter,SessionCookie}.java`, `backend/src/main/java/vn/tsolve/identity/account/AccountRole.java`, the dev-profile classes under `backend/src/main/java/vn/tsolve/identity/dev/` (`DevWorkspaceLookup`, `DevAccountSeeder`, and the fake Google issuer: controller and its security chain), `backend/src/main/resources/db/changelog/changes/<next>-identity-user-role.sql` (table `user_role`), `<next>-identity-sign-in-state-start-hash.sql` and `<next>-identity-hand-off-code-start-hash.sql`
- Modify: `backend/src/main/java/vn/tsolve/identity/AuthSecurityConfig.java`, `backend/src/main/java/vn/tsolve/identity/signin/{HandOffCodeService,SignInStateService,CallbackController}.java` and `SignInStartController` (redeem; the `start_hash` and the start cookie), `backend/src/main/java/vn/tsolve/common/security/{SecurityConfig,SecurityProblemWriter}.java`, `backend/src/main/java/vn/tsolve/identity/account/{Account,AccountRepository}.java` (the Roles), `backend/src/main/resources/db/changelog/db.changelog-master.xml`, `backend/pom.xml` (`spring-boot-starter-data-redis`), `backend/src/main/resources/application.yml`, `docker-compose.yml` (the `redis` service), `.env.example` (the Redis values and the local-cookie note of risk row 34)
- Test: `backend/src/test/java/vn/tsolve/identity/session/{CompleteControllerTest,WebSessionFilterTest,WebSessionStoreIT}.java` (`WebSessionStoreIT` on Testcontainers Redis, the `SignInStateRepositoryIT` pattern, needs Docker; Redis down and Redis restarted: design rows 90 and 91)
**Dependencies:** Task 9b (it redeems the hand-off codes Task 9b issues); be-foundation `roles-security` (`TSolveUser`, the deny-by-default chain, ProblemDetail 401 bodies; it also replaces `AuthSecurityConfig`'s interim chain, conflict C5) on `main`; a Redis for the local stack and the tests (Docker Desktop).
**PR / Jira:** PR 4, branch `feat/KAN-232-identity-workspace-session`, Jira KAN-232 (Subtask of KAN-104).
**Estimated size:** large
**Verification:** Tests name AC-001.17–.27 and AC-001.51; design risk rows 27–34, 41, 42, 90, 91 and 100–102. Targeted: `cd backend && mvn -Dtest='CompleteControllerTest,WebSessionFilterTest' -Dit.test=WebSessionStoreIT verify` (the IT needs Docker); full `mvn verify` before the commit. Local browser run of the whole sign-in through the dev fake issuer on `http://acme.localhost:<port>` (risk row 34, shown here, not in Task 14).

## Task 11: Platform Console sign-in — KAN-233

> **Superseded 2026-11-05 (KAN-275).** Rebuilt as Task 29 on the realm `tsolve-ops` (Q1 = B).

**Story:** STORY-001
**Feature:** operator-sign-in
**Acceptance criteria:** AC-001.29, AC-001.30, AC-001.31, AC-001.32, AC-001.33, AC-001.34
**Description:** Unchanged by the HLA change (Q1 = A: the Platform Console on `admin.` stays). Finish the Platform Console target: at the callback, after the AC-001.6 and AC-001.9 checks, an email in `PLATFORM_OPERATOR_EMAILS` (trimmed, ignoring case) gets a hand-off code for `admin.` and a 302 to `complete` on `TSOLVE_ADMIN_ORIGIN`; any other email → `/login?error=MSG135` on `admin.`; a Google or token failure → MSG06 on `admin.`. The session made there is an Operator session (an `OperatorPrincipal`, no Account, no Workspace, no Role). `WebSessionFilter`: an Operator session on a Workspace site → MSG123; an email no longer in the list → end + MSG135; the 8 h / 60 min rules apply. AC-001.32 is a two-Workspace test.
**What Hiếu can see or try:** on `admin.localhost`, an allow-listed email reaches the Platform Console placeholder; any other email → MSG135; the Operator cookie copied to a Workspace site → MSG123.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/session/{OperatorAllowList,OperatorPrincipal}.java`
- Modify: `backend/src/main/java/vn/tsolve/identity/signin/CallbackController.java`, `backend/src/main/java/vn/tsolve/identity/signin/HandOffCodeService.java`, `backend/src/main/java/vn/tsolve/identity/session/WebSessionFilter.java`, `.env.example`
- Test: `backend/src/test/java/vn/tsolve/identity/signin/OperatorSignInTest.java`, `backend/src/test/java/vn/tsolve/identity/session/OperatorSessionTest.java`
**Dependencies:** Task 10.
**PR / Jira:** PR 5 (with Task 12 if both are small), branch `feat/KAN-233-identity-operator-sign-in`, Jira KAN-233 (Subtask of KAN-103; reopened 2026-11-04 after HLA Q1 = A brought the Console back).
**Estimated size:** small–medium
**Verification:** Tests name AC-001.29–.34; design risk rows 29, 35 and 36. Targeted: `cd backend && mvn -Dtest='OperatorSignInTest,OperatorSessionTest' test`; full `mvn verify` before the commit.

## Task 12: Jira account link as a sign-in target — KAN-234

> **Superseded 2026-11-05 (KAN-275).** Replaced by Tasks 30a and 30b: a link request and a confirm page, no sign-in state (Q2 = A; design row 46 becomes row 121).

**Story:** STORY-001
**Feature:** jira-link-sign-in
**Acceptance criteria:** AC-001.35, AC-001.36, AC-001.37, AC-001.38
**Description:** Add `SignInStateService.createJiraLinkUrl(workspaceId, trackerAccountId)` for `jira-app`, which returns the `authorize` URL on the central sign-in origin with a state value that carries both. At the callback, a Jira-link state runs the AC-001.14 checks and, when all pass, records the link in that Workspace's database (`jira_account_links`, no `workspace_id` column, HLA Q4; replacing an earlier link of the same tracker account) and shows the minimal page with MSG75 (`{tracker_name}` = Jira), with no web session. A failure shows the minimal page with the first failure's message (MSG121 for a Workspace that is not Active; MSG122 with `{google_domain}`) and records no link. The tracker account comes only from the state.
**What Hiếu can see or try:** nothing on screen until `jira-app` exists; the tests (or a dev-only call of `createJiraLinkUrl`) show the MSG75, MSG121 and MSG122 pages on `login.`.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/jiralink/{JiraAccountLink,JiraAccountLinkRepository}.java`, `backend/src/main/resources/db/changelog/changes/<next>-identity-jira-account-links.sql`
- Modify: `backend/src/main/java/vn/tsolve/identity/signin/SignInStateService.java`, `backend/src/main/java/vn/tsolve/identity/signin/CallbackController.java`, `backend/src/main/java/vn/tsolve/identity/signin/LoginPage.java`, `backend/src/main/resources/db/changelog/db.changelog-master.xml`
- Test: `backend/src/test/java/vn/tsolve/identity/jiralink/{JiraLinkSignInTest,JiraAccountLinkRepositoryTest}.java`
**Dependencies:** Task 9b (`app_user` and the full AC-001.14 order; Task 10 is not needed).
**PR / Jira:** PR 5 with Task 11 if both are small, else its own PR; branch `feat/KAN-234-identity-jira-link-sign-in`, Jira KAN-234 (Subtask of KAN-103).
**Estimated size:** small–medium
**Verification:** Tests name AC-001.35–.38; design risk row 37. Targeted: `cd backend && mvn -Dtest='JiraLinkSignInTest,JiraAccountLinkRepositoryTest' test`; full `mvn verify` before the commit.

## Task 14a: The first Admin Account — `AccountFirstAdminCreator.createFirstAdmin` — KAN-247 (first slice; split from Task 14)

> **Changed 2026-12-16 (KAN-247; no acceptance criterion changes).** Task 14 is split in two (Hiếu, 16/12): 14a is this slice, the first Admin port of STORY-010; 14b is the rest of the old Task 14 (below). KAN-247 stays open until 14b merges. Phạm Tùng Dương reviews 14a's PR. Other tasks are not renumbered.

**Story:** STORY-010
**Feature:** first-admin-creator
**Acceptance criteria:** AC-010.1…AC-010.8 (the `createFirstAdmin` half of the port `FirstAdminCreator`; traces to platform AC-013.14…AC-013.19). AC-010.9 and AC-010.10 (`hasSignedIn`) are already done in the same class and are not part of this slice.
**Description:** Replace the `UnsupportedOperationException` in `AccountFirstAdminCreator.createFirstAdmin(UUID workspaceId, String email)` (`identity.account`, design "Ports", `FirstAdminCreator`) with the real method, in one `@Transactional` method: check the bound Workspace against `workspaceId` through `TenantScope.currentWorkspaceId()` (none bound, or another one: throw, create nothing; AC-010.3); trim, lower-case and validate the email (null, blank or invalid: `BusinessRuleException` on `email`; AC-010.4); refuse an Account that already has that email in the Workspace's database, comparing in lower case (`BusinessRuleException` on `email`, passed on unchanged so the provisioning service undoes the creation; AC-010.5); save the `Account` (status `ACTIVE`, empty full name, no sign-in time) and its `AccountRole` Admin together, so both exist or neither (AC-010.1, AC-010.2); return the Account id and nothing else. It never calls `WorkspaceCatalog.claimEmail` (AC-010.6), creates no password, token, link or other credential, and logs neither the email nor the name (AC-010.7). Test-first: unit tests with a test double `TenantScope`, then the IT on the real database, then the start-up test that the `ops` profile boots with this bean (AC-010.8). Afterwards `WorkspaceProvisioningService` (platform #508) can create a Workspace with its first Admin.
**What Hiếu can see or try:** the unit tests and the IT by name (AC-010.1…AC-010.8); the `ops` profile starts with the bean; in the IT an Account with the lower-cased email, ACTIVE, with its Admin Role row, exists after the call and nothing exists after a refusal.
**Files (to confirm when building):**
- Modify: `backend/src/main/java/vn/tsolve/identity/account/AccountFirstAdminCreator.java` (and `AccountRepository.java` only if a lower-case email lookup is missing)
- Test: `backend/src/test/java/vn/tsolve/identity/account/AccountFirstAdminCreatorTest.java` and `AccountFirstAdminCreatorIT.java` (names cite AC-010.1…AC-010.8; design risk rows 94 to 99: one transaction, the bound-Workspace check, the lower-cased and validated email, a duplicate refused, no `claimEmail` call, no credential, no email in the logs), and the `ops` start-up test (an existing profile start-up test if there is one, else a new one next to it)
**Dependencies:** platform's `FirstAdminCreator` port and `WorkspaceProvisioningService` (#508) are on `main`; `hasSignedIn` in `AccountFirstAdminCreator` is already done; Task 9b; Task 10.
**PR / Jira:** its own PR, branch `feat/KAN-247-identity-first-admin`, Jira KAN-247 (Subtask of KAN-103); reviewer Phạm Tùng Dương. KAN-247 stays open until Task 14b merges.
**Estimated size:** small
**Verification:** Tests name AC-010.1…AC-010.8; design risk rows 94 to 99. Targeted: `cd backend && mvn -Dtest='AccountFirstAdminCreatorTest' test` and `mvn -Dit.test='AccountFirstAdminCreatorIT' verify`, plus the `ops` start-up test; then the quick local checks (`mvn spotless:check test`); the full suite runs in CI on the PR. identity cannot reach `completed` before Task 14b is done.

## Task 14b: Platform adapters, registry stores and Account tenancy — KAN-247 (stub; the rest of the old Task 14)

> **Changed 2026-12-16 (KAN-247; no acceptance criterion changes).** Split from Task 14 (see Task 14a). 14b keeps everything below except the first Admin port, which is Task 14a and is done by the time 14b starts. Already on `main`, so 14b does not do them: the registry sign-in tables are dropped by Task 24, and `PlatformTenantScope` and `PlatformWorkspaceLookup` exist (see the 2026-11-22 note and the platform tasks). The notes below stay as written. What 14b still carries: the `WorkspaceEmailRegistry` adapter over `WorkspaceCatalog.claimEmail` replacing `AcceptAllWorkspaceEmailRegistry` (the 2026-11-25 precondition, translation, `release` contract change and email backfill), the demo Accounts for the seed Workspaces, and everything else the stub still lists. Re-check the stub against `main` when it is planned in detail.

> **Changed 2026-11-05 (KAN-275).** The sign-in tables no longer move to the registry: they are dropped by Task 24 (so the parts of this stub about `sign_in_states` and `hand_off_code` fall away). The adapters, `workspace_email`, the tenant row guard and the `FirstAdminCreator` stay. `WorkspaceSignInProvisioner` moves into the platform's public API when `WorkspaceProvisioning` exists (design, "Platform change requests").

> **Changed 2026-11-22 (KAN-384).** `PlatformTenantScope` is delivered in platform Task 6a-1 as a delegate to `ThreadLocalTenantContext` (`common/tenant`), together with the removal of `LocalTenantScope` and `LocalTenantScopeTest` and the new `PlatformTenantScopeTest`. This task no longer creates, deletes or tests those; the routing of every `Account`, `user_role` and `jira_account_links` query comes from platform Task 6 without a bean change here.

> **Added 2026-11-25 (KAN-252, platform Task 4a-1; no acceptance criterion changes).** The `WorkspaceEmailRegistry` adapter that replaces `AcceptAllWorkspaceEmailRegistry` (`AcceptAllWorkspaceEmailRegistry.java`, Task 33) over `WorkspaceCatalog.claimEmail`:
> - **Precondition (Hiếu, 25/11):** the adapter trims and rejects a null or blank email before it calls `claimEmail`. The catalog does not validate it: a null gives a 500 today and a blank would be recorded. No spec code is given to this case in platform Task 4 (PR #324 review Minor 4).
> - **Translation:** identity's `claim` returns a boolean (`WorkspaceEmailRegistry.java:6`); `claimEmail` is void and throws `MSG155` on `email` when another Workspace owns it. The adapter catches that refusal and returns false.
> - **`release`:** the adapter needs a `release` (`UserCreationServiceImpl.java:151-154`) that the `WorkspaceCatalog` contract lacks; adding it is a contract change by the time this task starts (platform spec change and re-approval).
> - **Backfill:** the email backfill of existing Accounts belongs here, not in the adopt script: lower-case the `app_user` emails and `INSERT … ON CONFLICT (email) DO NOTHING` for bluefin's id, in the same deploy as the adapter (until then `AcceptAllWorkspaceEmailRegistry` records nothing).

**Story:** STORY-001
**Feature:** platform-adapters
**Acceptance criteria:** none new (AC-010.1…AC-010.8 moved to Task 14a on 2026-12-16; the text that follows is the old Task 14 record: the port `FirstAdminCreator`, added 2026-11-04; traces to platform AC-013.14…AC-013.19). For STORY-001 none new. It ends the backend AGENTS.md §7 exception of design Key decisions "Platform gap" (KAN-231 Q10, HLA Q4) and meets the HLA change of 2026-11-03: the sign-in states and hand-off codes in the Platform / Tenant Registry database (Q2), one database per company for the account tables (Q4). The AC-001.7 and AC-001.15 two-Workspace tests keep passing on the platform adapters.
**Description:** Stub, planned in detail when the platform tasks are on `main`. It carries the fixes for the code conflicts of the step-1 check (tasks.md header): (C1, C2) move `sign_in_states` and `hand_off_code` into the registry changelog (`db/changelog/catalog/`) with a new changeset, give `SignInStateRepository` and `HandOffCodeRepository` the registry datasource, never edit Task 8's `004` or Task 9's changesets, and change the `SignInState` javadoc and the `004` comment to "Registry DB"; (C4) replace `NoWorkspaceLookup` by `PlatformWorkspaceLookup`, which reads the Registry DB, and make `SignInStartController` read the Workspace the Tenant Resolver bound (site, status, database mapping) instead of resolving the host itself (`WorkspaceLookup.findBySiteHost`); an unknown or suspended Workspace is refused by the resolver, and AC-001.10 still refuses a suspended Workspace at the callback; (C3) adapt to the Registry DB, the Database Router and the Jobs DB that `platform` builds (identity's own datasource and changelog settings move with them); (C5) check that the platform's tenant step runs before `WebSessionFilter` once be-foundation `roles-security` and `platform` have replaced `AuthSecurityConfig`'s interim chain. Replace `LocalTenantScope` by `PlatformTenantScope` (the `runIn` calls stay; only the beans change), so every `Account`, `user_role` and `jira_account_links` query goes to the bound Workspace's database through the Database Router. Add the adapter for the registry's `workspace_email` (one email in one Workspace across the platform; STORY-005 calls it when an Account is added). If `platform` defines a per-database RLS guard, apply it to `app_user` and `user_role` in a new changeset (no foreign key to a Workspace). Add demo Accounts for the seed Workspaces of platform Task 15. **The port (STORY-010):** implement `vn.tsolve.platform.service.FirstAdminCreator` with `AccountFirstAdminCreator` in `identity.account` (design "Ports", `FirstAdminCreator`): `UUID createFirstAdmin(UUID workspaceId, String email)` runs in one `@Transactional` method, checks the bound Workspace against `workspaceId` (`TenantScope.currentWorkspaceId()`), lower-cases and validates the email, refuses a duplicate Account, saves the `Account` (ACTIVE, empty full name, no sign-in time) and its `AccountRole` Admin, and returns the id; it never calls `claimEmail`, creates no credential, and logs no email. Test-first, with a test double `TenantScope` and then the two-database router test. Write the start-up test that the `ops` profile boots with this bean. Afterwards the whole sign-in can be tried on the local stack.
**What Hiếu can see or try:** a sign-in on the local stack against a seed Workspace (fake issuer), the sign-in states and hand-off codes found in the Registry DB and not in a company database, and the platform's convention guard test passing for `app_user` and `user_role`.
**Files (to confirm when planned):**
- Create: `backend/src/main/java/vn/tsolve/identity/signin/port/{PlatformWorkspaceLookup,PlatformTenantScope,PlatformWorkspaceEmails}.java`, `backend/src/main/java/vn/tsolve/identity/account/AccountFirstAdminCreator.java`, `backend/src/main/resources/db/changelog/catalog/<next>-identity-sign-in-states-and-codes.sql` (the move), `backend/src/main/resources/db/changelog/changes/<next>-identity-app-user-rls-guard.sql` (only if `platform` defines the guard), the demo Accounts changeset next to platform Task 15's seed
- Modify: `backend/src/main/java/vn/tsolve/identity/signin/{SignInState,SignInStateRepository,HandOffCode,HandOffCodeRepository,SignInStartController,SignInConfig}.java`, `backend/src/main/java/vn/tsolve/identity/account/Account.java` (if the platform convention needs it), `backend/src/main/resources/db/changelog/db.changelog-master.xml`, `backend/src/main/resources/application.yml` (C3)
- Delete: `backend/src/main/java/vn/tsolve/identity/signin/port/{NoWorkspaceLookup,LocalTenantScope}.java` and `LocalTenantScopeTest`
- Test: `backend/src/test/java/vn/tsolve/identity/signin/port/{PlatformWorkspaceLookupTest,PlatformTenantScopeTest}.java`, `backend/src/test/java/vn/tsolve/identity/account/AccountFirstAdminCreatorTest.java` and `…IT.java` (names cite AC-010.1…AC-010.8; design risk rows 94 to 99); extend `SignInStateRepositoryIT` (the registry datasource) and `AccountRepositoryIT` (two company databases through the router; the RLS guard if any)
**Dependencies:** platform KAN-98 (Task 4 registry, and the tenant-database convention and guard of Task 2) and KAN-99 (Tasks 1 and 5, `runIn`, Tenant Resolver, Database Router) on `main`; platform Task 7 (the `FirstAdminCreator` port and `WorkspaceProvisioning`, KAN-98 numbering of the platform plan) for the port interface; Task 9b; Task 10 (so the sessions already run on Redis).
**PR / Jira:** its own PR, new branch `<type>/KAN-247-identity-platform-adapters` from an up-to-date `main` (one branch per Jira issue; 14a uses `feat/KAN-247-identity-first-admin`), Jira KAN-247 (Subtask of KAN-103, created 2026-11-04 as a stub, blocked by KAN-98 and KAN-99; the key is filled in by a follow-up after the Jira round). KAN-247 closes when this task merges; Task 14a merges first.
**Estimated size:** medium
**Verification:** to be set when planned; at least the AC-001.7 and AC-001.15 tests on the router, design risk rows 92 to 93, and the platform convention guard test, then the full `mvn verify`. (Rows 94 to 99 and the tests of AC-010.1…AC-010.8 belong to Task 14a.) identity cannot reach `completed` before this task (14b) is done.

## Task 13: Verify and complete included Project handover — KAN-111 (retired)

**Story:** none — retired 2026-12-05 (KAN-508, identity decision ID2: Project roles come from Jira, so Admins no longer hand over Projects). Its story and criteria AC-008.1–AC-008.9 are retired in the spec; removing the code is planned in the design and tasks of the Issue Assist change (Change Mode step 5).
**Feature:** project-handover
**Acceptance criteria:** AC-008.1–AC-008.9
**Description:** After the current spec is approved, update the issue branch from main with merged KAN-109 and map the existing included handover to the nine criteria. Reuse its popup, generated hooks, eligibility lookup, status/role mutations and atomic MSW handling. Add only missing tests or fixes; if every behavior already exists, deliver verification and traceability rather than duplicate code. Preserve AC-006/007 tests and Space handover behavior.
**Files:** Existing `frontend/src/features/users/components/HandOverResponsibilitiesModal.tsx`, `UserStatusActions.tsx`, `hooks/useRoleUpdateFlow.ts`, `hooks/useUserMutations.ts`, `mocks/state.ts`, `mocks/handover.ts`, `mocks/status-handlers.ts`, `mocks/roles-handler.ts`, and relevant tests in `pages/`, `mocks/` or `components/`. `docs/bug-log.md` only for reproduced defects. No new endpoint, route, dependency or manual generated-code edit.
**Dependencies:** User approval of the (now retired) Project handover story; KAN-109 merged into main for the first caller slice, KAN-110 merged before its caller and final completion; branch `feat/KAN-111-identity-project-handover` refreshed from that main. User decision 2026-10-29: wait, do not import dependency branches now. Do not mark the feature in-progress or approve the spec automatically during preparation.
**Estimated size:** small verification/gap-filling slice, reassess after examining the merged dependencies.
**Verification:** Map each AC-008 criterion to tests; run the identity trace for that story; run frontend `format:check`, `lint`, `typecheck`, `test`, `build`, and `generate:api` with no generated diff. Browser-check caller flows, errors, cancellation and recipients at 1366 × 768. These checks are pending. Report actual changed files and results; propose `feat(identity): complete project handover (KAN-111)` only if implementation changes are needed, or `test(identity): verify project handover (KAN-111)` for a tests-only result. Ask for commit approval before committing or starting KAN-112; never push or merge main without the user's instruction.

## Task 22: Verify and complete included Space handover — KAN-112

**Story:** STORY-009
**Feature:** space-handover
**Acceptance criteria:** AC-009.1–AC-009.9
**Description:** Reuse the UC-06/07 popup, generated hooks and atomic MSW mutations. Add missing multi-Space, eligibility, invalid-set, stale-recipient, cancellation, retry, history and reactivation evidence. Clarify the existing OpenAPI proposal without new routes or models. Change runtime code only for a reproduced criterion gap; log every reproduced bug with its regression test.
**Files:** `frontend/src/features/users/components/HandOverResponsibilitiesModal.test.tsx`, `frontend/src/features/users/pages/{UserStatusPage,UserRolesPage}.test.tsx`, focused tests under `frontend/src/features/users/mocks/`, existing implementation files only if a failing test establishes a gap; `frontend/openapi/tsolve-api.yaml` and generated output. `docs/bug-log.md` for established defects.
**Dependencies:** STORY-009 approved; user approved master design and placement in iteration 1 on 2026-10-31; KAN-109/110/111 are on main. Branch `feat/KAN-112-identity-space-handover` from main `4cf0594`.
**Estimated size:** one verification and contract-clarification slice.
**Verification:** Cover master design risk rows S1–S8, trace all AC-009 criteria, run focused and full frontend tests, format/lint/typecheck/build, and generate the API twice without drift. Browser-check both callers at 1366 × 768, including errors, cancellation and eligible choices. Record actual results in task-22-space-handover session/test/review reports. Report the feature and propose a conventional commit for user agreement before committing; no push unless requested.

## STORY-003 tasks (KAN-160 plan, 2026-10-31; stacked on `chore/KAN-231-identity-plan`, PR #94)

Tasks 15–18 build My Profile (STORY-003, KAN-160 "[UC-03] Xem profile của tôi", 2 points, sprint S3 08/11–15/11) on
the web app with MSW mocks (D1), plus the "Log out" button of STORY-002's AC-002.7 (Q7). Design: "STORY-003: My
Profile — KAN-160 plan, 2026-10-31". Every web-app criterion — AC-003.1, .2, .3, .11, .12, .13, .14 and AC-002.7 —
is in exactly one task; the backend criteria AC-003.4–AC-003.10, AC-003.17, AC-003.18 and AC-003.19 are in Tasks 19a, 19b and 19c (planned 2026-11-14).
AC-002.1–AC-002.6 (logout on the backend) are not planned here; they wait for a KAN-106 plan. PRs, vertical slices
first (D2, Q10): PR 1 = Task 15, PR 2 = Task 16, PR 3 = Tasks 17 + 18. Each PR on its own branch
`feat/KAN-<n>-identity-<desc>` from an up-to-date `main`; the Jira issues (one per PR, under KAN-160) are created
after this plan is final ("Jira: to create"). Before each commit: the full frontend verify (CLAUDE.md project rules).

## Task 15: My Profile account, Projects and managed Spaces, with Log out — KAN-236

**Story:** STORY-003, STORY-002 (AC-002.7 only)
**Feature:** profile-account
**Acceptance criteria:** AC-003.1, AC-003.2, AC-002.7
**Description:** Replace the 1.2.1 placeholder with the Figma layout (design "Figma layout per frame"), all from the session, no request. Account card: its own header row "Account" with a "Log out" button at the top right (`useSignOut()`, loading until it settles, one request); Full name, Email, Roles (`ROLE_LABELS` in `ROLES` order), Department (PM only), Departments. Projects card: a `DataTable` without paging — Jira project key, Department, Role in Project (`PROJECT_ROLE_LABELS`: "Project Manager" / "Ticket Resolver", Q3). Spaces card with "Spaces I manage" for a Knowledge Manager (`SpaceList`, folder icons). Every empty Account row and an empty "Spaces I manage" list is hidden (Q4). The Projects card is always shown; for a user with no Projects it shows the grey text MSG143 "Not a member of any Project." in place of the table (AC-003.16, decided 1/11). That Projects empty state is a follow-up Quick change after Task 15's merge (PR #96), not part of PR 2 (KAN-237). No contract change.
**What Hiếu can see or try:** `/profile` in mock mode for each dev user: `tr-two-departments` shows Departments and its Projects with "Ticket Resolver"; `pm` shows the Department row and "Project Manager" rows; `km` and `pm-km` show "Spaces I manage"; `employee` shows the Account card and, after the follow-up Quick change, a Projects card with "Not a member of any Project.". "Log out" opens Login, and the browser's back button shows no profile.
**Files:**
- Modify: `frontend/src/features/my-profile/pages/MyProfilePage.tsx`
- Create: `frontend/src/features/my-profile/components/{AccountSection,ProjectsSection,SpacesSection,SpaceList}.tsx`, `frontend/src/features/my-profile/lib/labels.ts`
- Test: `frontend/src/features/my-profile/pages/MyProfilePage.test.tsx`
**Dependencies:** user approval of the identity spec (current); this plan merged, or the branch rebased onto `main` after PR #94.
**PR / Jira:** PR 1, branch `feat/KAN-236-identity-profile-account`; Jira: KAN-236.
**Estimated size:** small–medium (~220 lines)
**Verification:** Tests name AC-003.1, AC-003.2, AC-002.7; design risk rows 53–57, 72, 74, 80, 81. Targeted: `cd frontend && npm run test -- src/features/my-profile`. Browser check at 1366 × 768 in mock mode against frames (b) and (c).
**Done when:** the three criteria's tests pass; the full frontend verify passes; the browser check matches the frames except the design's "Figma vs decisions" items.

## Task 16: "Spaces I can view": contract, mock and list — KAN-237

**Story:** STORY-003
**Feature:** profile-viewable-spaces
**Acceptance criteria:** AC-003.3, AC-003.15. Builds and tests the Spaces half of AC-003.14 (MSG06 in the Spaces card, account still shown); AC-003.14 is formally covered only in Task 18, where both sections exist. Contract mirror (not passed here) of AC-003.4, AC-003.5, AC-003.10.
**Description:** Add `GET /api/v1/me/spaces` (`getMyViewableSpaces`, new tag `profile`, 200 `SpaceRef[]` sorted by name, 401 `Problem`) to the OpenAPI file and regenerate. Add the feature's viewable-Space fixtures per dev user (design "Mock data") and the handler: the user's Spaces sorted by name, 401 `MSG07` with no dev user, extra query parameters ignored. `useMyViewableSpaces` loads on page open; the Spaces card gets "Spaces I can view" below "Spaces I manage", with its own spinner shown at once (no 150 ms delay), MSG06 on failure (no retry, Q9), and, when it loaded empty, the grey text MSG142 "No Spaces found" (AC-003.15). The Spaces card is rendered for every user (decided 1/11); "Spaces I manage" still shows only for a Knowledge Manager with managed Spaces.
**What Hiếu can see or try:** `/profile` for `tr`, `km` (its managed Space in both lists) and `admin-tr` (a long name cut with "…"); `employee` shows the Spaces card with "No Spaces found"; no user has a hidden Spaces card. The YAML shows `getMyViewableSpaces` under `profile`.
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml`, `frontend/src/features/my-profile/components/SpacesSection.tsx`, `frontend/src/features/my-profile/pages/MyProfilePage.tsx`, `frontend/src/features/my-profile/mocks/handlers.ts`
- Create: `frontend/src/features/my-profile/hooks/useMyViewableSpaces.ts`, `frontend/src/features/my-profile/mocks/data.ts`
- Generate only: `frontend/src/shared/api/generated/**`
- Test: `frontend/src/features/my-profile/pages/MyProfilePage.test.tsx`, `frontend/src/features/my-profile/mocks/handlers.test.ts`
**Dependencies:** Task 15.
**PR / Jira:** PR 2, branch `feat/KAN-237-identity-profile-viewable-spaces`; Jira: KAN-237.
**Estimated size:** small–medium (~200 lines, generated code excluded)
**Verification:** Tests name AC-003.3, AC-003.15 and "AC-003.14 spaces"; handler tests "contract mirror of AC-003.4" (sorting) and "of AC-003.10" (401); design risk rows 58, 62, 66, 67, 76, 78, 79. Targeted: `cd frontend && npm run test -- src/features/my-profile`, then `npm run generate:api` with no diff. Browser check at 1366 × 768 in mock mode against frames (main) and (b).
**Done when:** the AC-003.3, AC-003.15 (spinner at once; "No Spaces found" for `employee`; card shown for every user) and Spaces error tests pass; `generate:api` leaves no diff; the full frontend verify passes.

## Task 17: My Solutions contract and mock — KAN-238

**Story:** STORY-003
**Feature:** my-solutions-contract
**Acceptance criteria:** none passed in the web app. Contract mirror (not passed here) of AC-003.6, AC-003.7, AC-003.8, AC-003.9, AC-003.10, AC-003.17, AC-003.19.
**Description:** Add `GET /api/v1/me/solutions` (`getMySolutions`, tag `profile`, the shared `Page` and `Size` parameters, no `Sort`, plus `status` (`TicketStatus`), `projectId` (uuid), `from` and `to` (date); 200 `MySolutionPage`, 400 `Problem` with `fieldErrors`, 401 and 403 `Problem`) and the schemas `MySolutionPage`, `MySolution` (with `projectId` and the required nullable `latestDecision`) and `ReviewDecision` (APPROVE, REQUEST_CHANGES, REJECT, ticket-review's names), reusing `PageMetadata` and `TicketStatus`; regenerate. Add the My Solutions fixtures per dev user: `tr` gets 45 rows with all six statuses, decisions with and without a comment, Vietnamese and 200-character titles, `canOpen: false` rows and several Projects; a resolver with 0 Solutions (so the empty state can still be tried); `pm` follows AC-003.20 (Project Manager sees the section); `employee` and `km` have no Solutions and no access. The handler: newest `updatedAt` first, defaults 0 / 20, filters of AC-003.19 (inclusive days in UTC+7, AND), 400 `MSG06` `fieldErrors` per wrong parameter (`to` before `from` on `to`), a well-formed foreign `projectId` gives an empty page, empty `content` past the end with the real totals, 401 `MSG07`, 403 `MSG08` for a user without Ticket Resolver or Project Manager, extra parameters ignored. No screen change (Task 18 uses it in the same PR).
**What Hiếu can see or try:** the YAML shows `getMySolutions` with the four filters, `MySolutionPage`, `MySolution` and `ReviewDecision`; the handler tests are green.
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml`, `frontend/src/features/my-profile/mocks/data.ts`, `frontend/src/features/my-profile/mocks/handlers.ts`
- Generate only: `frontend/src/shared/api/generated/**`
- Test: `frontend/src/features/my-profile/mocks/handlers.test.ts`
**Dependencies:** Task 16 (the `profile` tag, `mocks/data.ts`).
**PR / Jira:** PR 3 with Tasks 18, 20 and 21, one branch `feat/KAN-238-identity-profile-my-solutions`. About 1,100–1,300 lines for the four tasks, far over the ~400 guide: decided by Hiếu (D3, 1/11) as one PR, because the contract, counters, filters and table are one behaviour a user can try. Jira: KAN-238.
**Estimated size:** small–medium (~200 lines, generated code excluded); about 14 tests
**Verification:** Handler tests named "contract mirror of AC-003.6 / .7 / .9 / .10 / .17 / .19"; design risk rows 60, 61, 70, 71, 78. Targeted: `cd frontend && npm run test -- src/features/my-profile/mocks`, then `npm run generate:api` with no diff.
**Done when:** the handler tests pass and `generate:api` leaves no diff; the full frontend verify passes (format:check, lint, typecheck, test, build, `generate:api` no diff), repeated in Tasks 18, 20 and 21 since all four are in PR 3.

## Task 18: My Solutions table and role gating — KAN-238

**Story:** STORY-003
**Feature:** my-solutions-table
**Acceptance criteria:** AC-003.11, AC-003.12, AC-003.13, AC-003.14, AC-003.20, AC-003.23
**Description:** Add the My Solutions card, rendered only when the session Roles include Ticket Resolver or Project Manager (the check uses the role list; no heading, no placeholder and no request otherwise; if the role is removed while the page is open, the next call is 403 and the section shows MSG08 in an `ErrorState`, the other cards stay). `useMySolutions` (generated hook, `keepPreviousData`) with `{ page: urlPage - 1, size: 20 }` from `useListSearchParams({ field: 'updatedAt', order: 'desc' })` (the hook requires a default sort; it is passed only to satisfy the signature and its `sort` / `apiPaging` are ignored; the request has no `sort`); `DataTable` columns Ticket ID (`cells.link` to `paths.ticketDetail(ticketId)` when `canOpen`, plain text otherwise; the row is not clickable and the shared `DataTable` is not changed, R1 A), Title, Project, Status (`cells.tag`), Latest decision (the comment on one line, ellipsis and a tooltip with the full text, "—" when none) and Date (`updatedAt` with `formatDate`), fixed widths for 1366 px (Ticket ID 120, Project 170, Status 140, Latest decision 260, Date 120, Title the rest with ellipsis and tooltip; to confirm in the browser check); pagination 20, no size changer; immediate spinner while loading; MSG04 when empty (also used for no match, with counters and filters still shown); MSG06 on failure with no retry; a page past the last goes to the last page (history replace, decided by Hiếu 31/10). The account and Spaces stay when My Solutions fails (AC-003.14).
**What Hiếu can see or try:** `/profile` for `tr`: 20 rows, three pages, `?page=2` in the URL, the Latest decision column with a comment, an ellipsis with tooltip, and "—"; back from Ticket Detail keeps the page; clicking the Ticket ID of an openable row opens Ticket Detail; the `canOpen: false` rows are plain text. The resolver with 0 Solutions shows "No results found." (MSG04). `employee` and `km` have no My Solutions section at all.
**Files:**
- Modify: `frontend/src/features/my-profile/pages/MyProfilePage.tsx`
- Create: `frontend/src/features/my-profile/components/MySolutionsSection.tsx`, `frontend/src/features/my-profile/hooks/useMySolutions.ts`, `frontend/src/features/my-profile/lib/canSeeMySolutions.ts`
- Test: `frontend/src/features/my-profile/components/MySolutionsSection.test.tsx`, `frontend/src/features/my-profile/pages/MyProfilePage.test.tsx`
**Dependencies:** Task 17.
**PR / Jira:** PR 3 with Tasks 17, 20 and 21, branch `feat/KAN-238-identity-profile-my-solutions`; Jira: KAN-238.
**Estimated size:** medium (~300 lines); about 12 tests
**Verification:** Tests name AC-003.11–.14, AC-003.20 and AC-003.23 (including "no request without the role" and the 403 MSG08 case); design risk rows 58, 59, 61, 63–69, 72–75, 77, 79, 81 (design row 68 reworded: 403 `MSG08` is now expected on the My Solutions endpoints). Targeted: `cd frontend && npm run test -- src/features/my-profile`. Browser check at 1366 × 768 in mock mode against frames (main) and (d).
**Done when:** the six criteria's tests pass; the full frontend verify passes with `generate:api` leaving no diff; `bun harnessclaude/hooks/sdd.ts trace identity STORY-003` shows AC-003.1–.3, .11–.14, .20 and .23 covered.

## Task 19: My Profile backend endpoints — split into 19a, 19b and 19c (planned 2026-11-14, KAN-301 plan)

> **Split 2026-11-14 (Hiếu, option A of Q7).** The stub is now three vertical slices, in this order: 19a Spaces, 19b My
> Solutions list, 19c summary. 19b and 19c edit the controller and service that 19a creates, so each branch starts from
> an up-to-date `main` after the one before is merged. Decisions: the KAN-301 plan decisions Q1–Q8 (design "Backend: My
> Profile endpoints (Task 19)"). All three are code tasks for Opus, high (auth); QA writes the tests first, then the
> developer; the reviewer is Opus, high. No YAML change in any of them: `tsolve-api.yaml` already holds the contract
> (Tasks 16, 17, 20) and the DTOs match it field for field. No spec change, so the identity code gate stays open.
>
> **Dependency line (all three; Q6).** be-foundation `roles-security` and identity Tasks 26a and 26b, all on `main`
> (`TSolveUser`, `SecurityConfig`, `WebSessionFilter`, `user_role`); the Task 16 / 17 / 20 contract in
> `tsolve-api.yaml` (on `main`). Not waited for: the `wiki` viewable-Space lookup and the `ticket-repository`
> written-ticket lookup (the service answers empty until the owner adds a bean; owner Đặng Nhật Minh). The per-request
> Role re-read, the cookie and the Workspace binding are tested on `main` by `RoleChangeTest`, `WebSessionFilterTest` and
> `WorkspaceBindingTest`; Task 19's tests name them in a comment instead of repeating them.

## Task 19a: `GET /api/v1/me/spaces` — Jira KAN-301

**Story:** STORY-003
**Feature:** profile-spaces-backend
**Decisions owned:** Q1 (ports in `common`), Q2 (no stub bean, `ObjectProvider`), Q5 (the service sorts the Spaces), Q6
**Acceptance criteria:** AC-003.4, AC-003.5, AC-003.10 (traced here: the spaces path and the "every Employee may call it" sentence; the 401 of the other two paths is asserted in 19b and 19c). AC-003.7 (spaces part) is exercised here and traced in Task 19b.
**Description:** `GET /api/v1/me/spaces` (`getMyViewableSpaces`, `@Tag("profile")`, `@PreAuthorize("hasRole('EMPLOYEE')")`, no parameters; extra ones are not bound). New port `ViewableSpaceLookup` in `vn.tsolve.common.session.lookup` (`List<SpaceRef> findViewableSpaces(UUID accountId)`; the tenant comes from `TenantContext`; the Spaces the Account or its Department can View plus the ones it manages, footnote 8; any order; non-null). `MyProfileController` (one service call per endpoint), `MyProfileService` and `MyProfileServiceImpl` in `identity`: the Account id only from `TSolveUser.current().orElseThrow()`, never from the request (GBR-37); the lookup comes from an `ObjectProvider<ViewableSpaceLookup>`, and when no bean exists the service answers `List.of()` itself (AC-003.5; no stub class, so the owner only adds a bean); the list is sorted by name with a Vietnamese `Collator` (a new instance per call), ties by `spaceId` (Q5: AC-003.4 is read as "exactly the lookup's Spaces, in name order"; no spec edit). No `@Transactional` (no database here). A lookup that throws gives 500 `MSG06` through `GlobalExceptionHandler`, with no detail.
**What Hiếu can see or try:** Swagger UI shows `getMyViewableSpaces` with its 401; curl without a cookie answers 401 `MSG07`; after a local sign-in `GET /api/v1/me/spaces` answers `200 []`; the web app switched from mock to the real backend shows "No Spaces found" in the Spaces card of `/profile`, with no MSG06 (account and Projects still come from the session).
**Files:**
- Create: `backend/src/main/java/vn/tsolve/common/session/lookup/ViewableSpaceLookup.java`, `backend/src/main/java/vn/tsolve/identity/controller/MyProfileController.java`, `backend/src/main/java/vn/tsolve/identity/service/MyProfileService.java`, `backend/src/main/java/vn/tsolve/identity/service/impl/MyProfileServiceImpl.java`
- Test (all Create, QA first): `backend/src/test/java/vn/tsolve/identity/controller/MyProfileControllerTest.java` (`@WebMvcTest(MyProfileController.class) @Import({SecurityConfig.class, GlobalExceptionHandler.class})`, `@MockBean` service, `@WithTSolveUser`, the pattern of `AuditLogControllerTest`), `backend/src/test/java/vn/tsolve/identity/service/impl/MyProfileServiceImplTest.java` (no Spring)
**Dependencies:** the dependency line of the Task 19 note; nothing to wait for.
**PR / Jira:** branch `feat/KAN-301-identity-profile-spaces-backend` from an up-to-date `main`; Jira KAN-301 itself (no new Subtask).
**Estimated size:** small (4 production files, about 120 lines); about 8 tests
**Tests (names end with the AC id):** controller: 200 with the sorted body (`_AC_003_4`); an Employee-only user is allowed (`_AC_003_10`); anonymous gets 401 `MSG07`, service never called (`_AC_003_10`); extra `userId` and `workspaceId` parameters change nothing (`_AC_003_7`). Service: sorted by name with Vietnamese diacritics, ties by `spaceId`, the lookup's order irrelevant (`_AC_003_4`); an empty provider answers an empty list (`_AC_003_5`); the lookup is asked for the signed-in id only, and two users over a fake lookup that returns rows per id each see only their own (`_AC_003_7`, a comment naming `WorkspaceBindingTest`); a throwing lookup is not swallowed (`_AC_003_4`; the 500 `MSG06` itself is shown in the controller test).
**Verification:** design risk rows 148, 152, 154, 156, 157, 159. Targeted: `cd backend && mvn spotless:check` and `mvn -Dtest='MyProfileControllerTest,MyProfileServiceImplTest' verify` (the full `mvn verify` runs in CI on the PR). Then Hiếu's check with a real sign-in (Swagger and curl as above).
**Done when:** the tests above pass; `spotless:check` is clean; `GET /api/v1/me/spaces` on the local app answers 401 without a cookie and `200 []` with one; `frontend/openapi/tsolve-api.yaml` is unchanged.

## Task 19b: `GET /api/v1/me/solutions` — Jira KAN-334 (new Subtask of KAN-160, a sibling of KAN-301)

**Story:** STORY-003
**Feature:** my-solutions-backend
**Decisions owned:** Q1 (DTOs and the two enums in `common`, parity test), Q3 (`@PreAuthorize`; a non-resolver gets 403 before any parameter error), Q4 (String parameters parsed by `MySolutionsQuery.parse`)
**Acceptance criteria:** AC-003.6, AC-003.7 (traced here; the spaces part is exercised in 19a), AC-003.8 (traced here for the list half; the summary half is tested in Task 19c), AC-003.9, AC-003.17 (traced here; the summary path is tested in 19c), AC-003.19. The 401 of this path (AC-003.10) is exercised here and traced in Task 19a.
**Description:** `GET /api/v1/me/solutions` (`getMySolutions`, `@Tag("profile")`, `@PreAuthorize("hasAnyRole('TICKET_RESOLVER','PROJECT_MANAGER')")`). New port `WrittenTicketLookup` in `vn.tsolve.common.session.lookup` with `Page<MySolution> findSolutions(UUID accountId, MySolutionFilter filter, Pageable page)` (newest `updatedAt` first; Drafts, a deleted Department and the history rules are the owner's; non-null; the Javadoc tells the owner to map its own `TicketStatus` and `ReviewDecision` to these). DTOs in `vn.tsolve.common.session.dto`: `MySolution` (with the nested `LatestDecision`, `@Schema(requiredMode = REQUIRED)` as `SpaceRef` does), `MySolutionFilter` (`status`, `projectId`, `updatedFrom` inclusive and `updatedBefore` exclusive as `Instant`, all nullable), and the enums `TicketStatus` (the six values of the YAML) and `ReviewDecision` (APPROVE, REQUEST_CHANGES, REJECT): `common` imports no module, so they are new classes with the same simple names as the YAML schemas, not the `ticket` module's. In `identity.dto`: `MySolutionsQuery(page, size, status, projectId, from, to)` as the typed record (`Integer page`, `Integer size`, `TicketStatus`, `UUID`, `LocalDate from`, `LocalDate to`; defaults 0 and 20). The controller takes the six query values as `String` request parameters, and the static `MySolutionsQuery.parse(...)` collects every wrong parameter into one `InvalidFieldsException` (one `MSG06` `fieldErrors` entry per field, sorted by field name) before the service is called; there is no `@Valid` and no `@ValidDateRange`. `from` and `to` must match `\d{4}-\d{2}-\d{2}` and be a real date, `to` before `from` is the entry on `to`, an empty value counts as missing, and `projectId` is the canonical UUID form only. The Swagger parameters are documented with `@Parameter` (no `@ParameterObject`). Reason: spring-web 6.1.14 skips Bean Validation after a binding type error, so `@Valid` could not give two entries (decided during Task 19b, KAN-334). The service converts `from` to `from.atStartOfDay(ZONE).toInstant()` and `to` to `to.plusDays(1).atStartOfDay(ZONE).toInstant()` with one private `Asia/Ho_Chi_Minh` constant (a missing side stays open), builds `PageRequest.of(page, size)` with no sort, and passes the lookup's page through; with no bean it answers `Page.empty(pageable)` (AC-003.8). The Account id comes only from `TSolveUser.current()`; `userId` and `workspaceId` parameters are not bound. Parsing runs after `@PreAuthorize`, so a signed-in non-resolver gets 403 even with a bad parameter (401 first for anonymous); this is decided (Q3; design "Decided in planning"), not a criterion, and no test asserts the mixed case.
**What Hiếu can see or try:** Swagger shows `getMySolutions` with 400 / 401 / 403; curl with `size=101`, `status=FOO` or `to` before `from` gives 400 with a `fieldErrors` entry per wrong parameter (`MSG06`); signed in as a Ticket Resolver, `200` with an empty page; signed in as an Employee only, 403 `MSG08`; removing the Role in `user_role` gives 403 on the next call; the web app on the real backend shows MSG04 "No results found." in the table.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/common/session/lookup/WrittenTicketLookup.java`, `backend/src/main/java/vn/tsolve/common/session/dto/{MySolution,MySolutionFilter,TicketStatus,ReviewDecision}.java`, `backend/src/main/java/vn/tsolve/identity/dto/MySolutionsQuery.java`
- Modify: `backend/src/main/java/vn/tsolve/identity/controller/MyProfileController.java`, `backend/src/main/java/vn/tsolve/identity/service/MyProfileService.java`, `backend/src/main/java/vn/tsolve/identity/service/impl/MyProfileServiceImpl.java`
- Test: modify `backend/src/test/java/vn/tsolve/identity/controller/MyProfileControllerTest.java` and `backend/src/test/java/vn/tsolve/identity/service/impl/MyProfileServiceImplTest.java`; create `backend/src/test/java/vn/tsolve/identity/dto/TicketStatusParityTest.java` (asserts the `common` `TicketStatus` names equal `vn.tsolve.ticket.entity.TicketStatus`; dropped, keeping the Javadoc note, if an architecture test forbids the cross-module import in test code; no parity test for `ReviewDecision`, the ticket one has one value today)
**Dependencies:** Task 19a merged; then the dependency line of the Task 19 note.
**PR / Jira:** branch `feat/KAN-334-identity-my-solutions-backend` from an up-to-date `main`; Jira: a new Subtask of KAN-160, a sibling of KAN-301 (created by a bookkeeping card after the plan is agreed).
**Estimated size:** medium (6 new production files and 3 modified, about 300 lines); 15 test methods in three test classes, about 19 runs with the rows of the parameterized tests (over the 12 guide, accepted: AC-003.9 alone has 8 cases and splitting the validation from the endpoint would not be a vertical slice)
**Tests (names end with the AC id):** controller: a Ticket Resolver gets 200 (`_AC_003_6`); a Project Manager gets 200 (`_AC_003_6`); anonymous gets 401 `MSG07`, service never called (`_AC_003_10`); Employee-only gets 403 `MSG08`, service never called (`_AC_003_17`, a comment naming `RoleChangeTest`); one parameterized test over `page=-1`, `size=0`, `size=101`, `status=FOO`, `projectId=abc`, `from=2026-13-01`, `to=31/10/2026`, each with one `fieldErrors` entry `MSG06` on that field (`_AC_003_9`); `to` before `from` gives the entry on `to`, `from == to` is valid (`_AC_003_9`); two wrong parameters give two entries (`_AC_003_9`); extra `userId` and `workspaceId` parameters change nothing (`_AC_003_7`). Service: `from == to == 2026-01-15` gives `[2026-01-14T17:00Z, 2026-01-15T17:00Z)` (`_AC_003_19`); only `from`, only `to` and no dates leave the other side open (`_AC_003_19`); filters are passed as given, AND-combined, a well-formed foreign `projectId` is passed on, the defaults are page 0 and size 20 (`_AC_003_19`); an empty provider answers an empty page with totals 0 (`_AC_003_8`); the lookup is asked for the signed-in id only and two users each see only their own (`_AC_003_7`, a comment naming `WorkspaceBindingTest`). Parity: `TicketStatusParityTest` (`_AC_003_9`).
**Verification:** design risk rows 148–155, 158, 159, 161. Targeted: `cd backend && mvn spotless:check` and `mvn -Dtest='MyProfileControllerTest,MyProfileServiceImplTest,TicketStatusParityTest' verify`. Then Hiếu's check with a real sign-in.
**Done when:** the tests above pass; `spotless:check` is clean; the curl cases above answer as listed; `frontend/openapi/tsolve-api.yaml` is unchanged (`generate:api` leaves no diff).

## Task 19c: `GET /api/v1/me/solutions/summary` — Jira KAN-335 (new Subtask of KAN-160, a sibling of KAN-301)

**Story:** STORY-003
**Feature:** my-solutions-summary-backend
**Decisions owned:** Q1 (`MySolutionSummary` and `ProjectRef` in `common`), Q2
**Acceptance criteria:** AC-003.18. Exercised here and traced elsewhere: the summary half of AC-003.8 (traced in Task 19b), the 401 of this path (AC-003.10, traced in Task 19a) and the 403 of this path (AC-003.17, traced in Task 19b).
**Description:** `GET /api/v1/me/solutions/summary` (`getMySolutionSummary`, `@Tag("profile")`, the same `@PreAuthorize` as 19b, no parameters: any `page`, `status` and the like are ignored). The port gets `MySolutionSummary summarize(UUID accountId)` (the six counts ignoring every filter and the distinct Projects of the Account's Solutions, sorted by name; non-null). New `vn.tsolve.common.session.dto.MySolutionSummary` (`counts` as a `Map<TicketStatus, Long>` that always holds all six keys: the record's constructor fills a missing status with 0, so the YAML's six required keys hold whatever the lookup returns; `projects` as `List<ProjectRef>`; a static `empty()` with six 0 and no Projects) and `ProjectRef(projectId, name)`. The service passes the lookup's answer through; with no bean it answers `MySolutionSummary.empty()` (AC-003.8). Same Account-id rule as 19a.
**What Hiếu can see or try:** Swagger shows `getMySolutionSummary`; as a Ticket Resolver, `200` with six counts of 0 and `projects: []`; as an Employee only, 403 `MSG08`; the web app on the real backend shows six counters at 0 and an empty Project select, so the whole `/profile` page runs on the real backend with no mock.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/common/session/dto/{MySolutionSummary,ProjectRef}.java`
- Modify: `backend/src/main/java/vn/tsolve/common/session/lookup/WrittenTicketLookup.java`, `backend/src/main/java/vn/tsolve/identity/controller/MyProfileController.java`, `backend/src/main/java/vn/tsolve/identity/service/MyProfileService.java`, `backend/src/main/java/vn/tsolve/identity/service/impl/MyProfileServiceImpl.java`
- Test: modify `backend/src/test/java/vn/tsolve/identity/controller/MyProfileControllerTest.java` and `backend/src/test/java/vn/tsolve/identity/service/impl/MyProfileServiceImplTest.java`; create `backend/src/test/java/vn/tsolve/identity/dto/MySolutionSummaryTest.java`
**Dependencies:** Task 19b merged; then the dependency line of the Task 19 note.
**PR / Jira:** branch `feat/KAN-335-identity-my-solutions-summary-backend` from an up-to-date `main`; Jira: a new Subtask of KAN-160, a sibling of KAN-301 (created by a bookkeeping card after the plan is agreed).
**Estimated size:** small (2 new production files and 4 modified, about 120 lines); about 7 tests
**Tests (names end with the AC id):** controller: a Ticket Resolver gets 200 with the six counts and the Projects as the service returned them (`_AC_003_18`); anonymous gets 401 `MSG07` (`_AC_003_10`); Employee-only gets 403 `MSG08`, service never called (`_AC_003_17`); extra query parameters are ignored (`_AC_003_18`). Service: the lookup's summary is passed through, asked with the signed-in id only (`_AC_003_18`); an empty provider answers six zeros and no Projects (`_AC_003_8`). `MySolutionSummaryTest`: a missing status is filled with 0 and all six keys are present (`_AC_003_18`).
**Verification:** design risk rows 154, 156, 160, 162. Targeted: `cd backend && mvn spotless:check` and `mvn -Dtest='MyProfileControllerTest,MyProfileServiceImplTest,MySolutionSummaryTest' verify`. Then Hiếu's check with a real sign-in.
**Done when:** the tests above pass; `spotless:check` is clean; `frontend/openapi/tsolve-api.yaml` is unchanged; the screens of Tasks 15–21 run on the real backend with their empty states. Open for later (not a task): a card 19d with fake data on the real backend (Q8; Hiếu decides; see the design).

## Task 20: My Solutions counters — KAN-238

**Story:** STORY-003
**Feature:** my-solutions-counters
**Acceptance criteria:** AC-003.21 (and AC-003.14 for the counters). Contract mirror (not passed here) of AC-003.8, AC-003.10, AC-003.17, AC-003.18.
**Description:** Add `GET /api/v1/me/solutions/summary` (`getMySolutionSummary`, tag `profile`; 200 `MySolutionSummary`, 401 and 403 `Problem`) with `MySolutionSummary` and `ProjectRef`; regenerate. Mock handler: the six counts over all the user's Solutions (ignoring every filter) and the distinct Projects sorted by name; 401 `MSG07`; 403 `MSG08`. `StatusCounters` shows six counters with the Status Tag labels (not clickable), a spinner at once while loading, MSG06 in the counters only when they fail, loaded once per visit and not refetched on paging or filtering.
**What Hiếu can see or try:** `/profile` for `tr`: six counters that match the fixtures (every status above 0); the resolver with 0 Solutions shows six 0s; a counters failure shows MSG06 only there.
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml`, `frontend/src/features/my-profile/mocks/handlers.ts`, `frontend/src/features/my-profile/mocks/data.ts`, `frontend/src/features/my-profile/components/MySolutionsSection.tsx`
- Create: `frontend/src/features/my-profile/components/StatusCounters.tsx`, `frontend/src/features/my-profile/hooks/useMySolutionSummary.ts`
- Generate only: `frontend/src/shared/api/generated/**`
- Test: `frontend/src/features/my-profile/components/StatusCounters.test.tsx`, `frontend/src/features/my-profile/mocks/handlers.test.ts`
**Dependencies:** Task 18.
**PR / Jira:** PR 3 with Tasks 17, 18 and 21; Jira: KAN-238.
**Estimated size:** medium (~250 lines); about 8 tests
**Verification:** Tests name AC-003.21 and "AC-003.14 counters"; handler tests "contract mirror of AC-003.18 / .17 / .10". Targeted: `cd frontend && npm run test -- src/features/my-profile`, then `npm run generate:api` with no diff. Browser check at 1366 × 768 against frame (d).
**Done when:** the tests pass; the full frontend verify passes with `generate:api` leaving no diff.

## Task 21: My Solutions filters — KAN-238

**Story:** STORY-003
**Feature:** my-solutions-filters
**Acceptance criteria:** AC-003.22, AC-003.13 (no match). Contract mirror (not passed here) of AC-003.19, AC-003.9.
**Description:** `SolutionFilters` with Status (single select, "All statuses" + six), Project (single select, "All Projects" + `projects` of the summary) and Date range (dd/MM/yyyy, `to` not before `from`), each clearable, with `aria-label`s "Status", "Project" and "Date range" and no "Clear filters" button. The filters live in the URL (`status`, `projectId`, `from`, `to`) next to `page`; any change resets to page 1 (history replace); back from Ticket Detail keeps filters and page; a bad value in the URL is dropped silently. `useMySolutions` sends the filters. MSG04 when nothing matches, counters and filters stay.
**What Hiếu can see or try:** `/profile` for `tr`: each filter narrows the table; `?status=EXPIRED` and the other parameters appear in the URL; "back" from Ticket Detail keeps them; a filter change goes to page 1; a match of nothing shows "No results found." with the filters still there.
**Files:**
- Modify: `frontend/src/features/my-profile/components/MySolutionsSection.tsx`, `frontend/src/features/my-profile/hooks/useMySolutions.ts`
- Create: `frontend/src/features/my-profile/components/SolutionFilters.tsx`, `frontend/src/features/my-profile/hooks/useSolutionFilters.ts`
- Test: `frontend/src/features/my-profile/components/SolutionFilters.test.tsx`, `frontend/src/features/my-profile/components/MySolutionsSection.test.tsx`
**Dependencies:** Task 20 (the Projects come from the summary).
**PR / Jira:** PR 3 with Tasks 17, 18 and 20; Jira: KAN-238.
**Estimated size:** medium (~300 lines); about 12 tests
**Verification:** Tests name AC-003.22 and AC-003.13 (no match). Targeted: `cd frontend && npm run test -- src/features/my-profile`. Browser check at 1366 × 768 against frames (main) and (d).
**Done when:** the tests pass; the full frontend verify passes with `generate:api` leaving no diff; `bun harnessclaude/hooks/sdd.ts trace identity STORY-003` shows AC-003.11–.14 and .20–.23 covered.

## Keycloak re-plan tasks (KAN-275 plan, 2026-11-05)

Spec: artifacts/03-modules/identity/spec.md
Master: artifacts/04-plans/identity/design.md ("Keycloak re-plan: STORY-001 sign-in and STORY-002 logout")
ADR: `docs/adr/0003-keycloak-sign-in.md` (K1–K14). Runbook: `docs/runbooks/onboard-company.md`.

Tasks 23a, 23, 23b, 23c, 24, 25a, 25b, 26a, 26b and 27–31 replace the sign-in mechanism of Tasks 8, 9, 9b, 10, 11 and 12 (Tasks 7, 14 and 15–22 stay). Order: feedback
first (Task 23 is a Keycloak Hiếu can open, 23b a sign-in start he can follow to the account chooser, 23c the whole sign-in), then the removal, then the `sub` binding and the Workspace checks (25a, 25b), the session and `user_role` (26a, 26b), logout, provisioning,
Operators, the Jira link and the theme. One PR per task, each on its own branch `<type>/KAN-<n>-identity-<desc>` from an
up-to-date `main`; at most about 8 production files and 12 tests each (Task 26a carries the salvage).
Before each commit: the full verify of the side the task touches (CLAUDE.md project rules). Every AC id below is in
exactly one task (AC-001.16 is in Task 26a, which traces it; its Account update is written in Task 25a); ids retired by the 2026-11-05 spec change are in none (Task 24 removes their code and tests).
Every code card's "Read first" carries the K-ids and AC ids of its task in full text. All code tasks and the reviewer
run Opus, high (auth).

**Jira and the old tasks (Q5 = A).** KAN-229, 230, 231 and 235 stay Done (their code is removed by Task 24). KAN-232 is
re-scoped to Tasks 26a and 26b, KAN-233 to Task 29, KAN-234 to Task 30a (Task 30b is a new Subtask of KAN-234), KAN-106 to Task 27a (Task 27b is a new Subtask of KAN-106, KAN-312); KAN-247 keeps the platform adapters
and the `FirstAdminCreator` (Task 14). Task 23 is KAN-276; Task 23b is KAN-288 and Task 23c is KAN-289 (Subtasks of KAN-275); Task 23a is KAN-287 (a Subtask of the Story KAN-275, a sibling of KAN-276; already created in Jira); new issues are still to be created for Tasks 24, 28 and 31. Salvage of the uncommitted Task 10 tree (61 files on `feat/KAN-232-identity-workspace-session`):
save it as a patch outside the repo (do not revert, stash or commit it); Tasks 26a and 26b re-apply, on a new branch from
`main`, `identity/session` without `CompleteController`, `AccountRole*`, the `user_role` changeset, Redis in compose,
pom and yml, `SecurityProblemWriter`, and the dev seeder; it drops `StartCookie`, the changesets `008` and `009`, and
the hand-off edits, and does not commit the start-cookie spec change (superseded). Task 26a also drops PR #119's second
session filter on identity's side (Q15).

**Before Task 25b starts:** the platform owner has the change requests of the design ("Platform change requests": the two
columns on `tenant_workspace`, the provisioning-port call and the `create` parameter). There is no `PENDING_SIGN_IN`
status and no `activate` operation; a Workspace is Active at creation, and the test sign-in is a runbook step. Tasks 23a, 23
and 25a need nothing from the platform.

## Task 23a: Prerequisites of the Keycloak sign-in: Redis, the dev Workspace lookup and the Workspace ref fields — Jira KAN-287 (Subtask of KAN-275)

**Story:** STORY-001
**Feature:** keycloak-prerequisites
**Decisions owned:** QA-1 (B), K3 (the Workspace slug), K7 (Redis for the authorization request; the session itself stays Task 26a)
**Acceptance criteria:** none passed; it supplies what AC-001.1, AC-001.52 and AC-001.53 need in Task 23b. The refusal of AC-001.48 stays in Task 25b.
**Description:** Main has no Redis, no `identity/dev` package, and a `WorkspaceRef` with no `slug` and no Organization id. Add `spring-boot-starter-data-redis` (and the Testcontainers Redis test support), a `redis` service in `docker-compose.yml` (pinned image, no password in git), the `REDIS_*` values in `application.yml`, `.env.example` and the test config. Add `slug` and `organizationId` to `WorkspaceRef`; `NoWorkspaceLookup` and `InMemoryWorkspaceLookup` follow. Create `identity/dev` with `DevWorkspaceLookup` (dev profile only) answering `acme` (`acme.test`) and `beta` (`beta.test`) with fixed ids, slugs and Organization ids, plus `DevAccounts` for the matching dev users, so that Task 23's realm import and tests read the same values. Nothing here changes what a browser sees: no sign-in behaviour, no Keycloak. Salvage from the Task 10 patch only the Redis wiring and the lookup idea (see the header); do not carry `identity/session`, `StartCookie` or the changesets `008`/`009`.
**What Hiếu can see or try:** `docker compose up redis` is healthy; `mvn verify` is green; with profile `dev` the app resolves `acme.localhost` and `beta.localhost` to a Workspace (a unit test now, and the sign-in start for `acme` once Task 23b lands); without `dev` the lookup answers nothing, as before.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/dev/{DevWorkspaceLookup,DevAccounts}.java`
- Modify: `backend/src/main/java/vn/tsolve/identity/signin/port/{WorkspaceRef,NoWorkspaceLookup}.java` (and every caller of the `WorkspaceRef` constructor), `backend/pom.xml`, `backend/src/main/resources/application.yml`, `docker-compose.yml`, `.env.example`, `backend/src/test/resources/config/application.yml`
- Test: `backend/src/test/java/vn/tsolve/identity/dev/DevWorkspaceLookupTest.java`, `backend/src/test/java/vn/tsolve/identity/RedisWiringIT.java` (the context starts against a Testcontainers Redis; write, read and expire a key); modify `backend/src/test/java/vn/tsolve/identity/signin/port/InMemoryWorkspaceLookup.java`
**Dependencies:** Docker Desktop; none of the other tasks.
**PR / Jira:** branch `feat/KAN-287-identity-keycloak-prerequisites`; Jira KAN-287 (Subtask of KAN-275). Tasks 23, 23b and 23c depend on it.
**Estimated size:** small (2 new and 2 modified production Java files, plus build and config files); about 6 tests in 2 new test files and one modified fixture.
**Test scope:** `DevWorkspaceLookupTest` (acme and beta resolve by host, an unknown host answers nothing, the ids match `DevAccounts`, not a bean outside `dev`) and `RedisWiringIT` (Docker) carry the task; no acceptance-criterion id is traced here. QA step 1 must be run on this task before its code starts.
**Verification:** Targeted: `cd backend && mvn -Dtest='DevWorkspaceLookupTest' -Dit.test='RedisWiringIT' verify` (the IT needs Docker); full `mvn verify` (tests and `spotless:check`) before the commit.

## Task 23: Keycloak and the fake Google on the local stack: the realm, compose and the start-up check — KAN-276

**Split (user, 6/11):** the old Task 23 (84 tests) is three slices in feedback-first order, each its own Subtask, branch and PR: **Task 23** (this one: Keycloak, the realm and the fake Google you can open in a browser), **Task 23b** (the sign-in start up to the fake Google account chooser), **Task 23c** (the callback and the whole round trip). All three depend on Task 23a. Boundaries were drawn from the files: the Redis authorization-request repository is saved at the start, so it moves to 23b; `AuthSecurityConfig` wires the callback, so it goes with the callback in 23c; the end-to-end test needs all three, so it is in 23c; the start-up discovery check and `SignInProperties` need only Keycloak, so they stay here. Shared build and config files (`pom.xml`, `application.yml`, the test `application.yml`, `docker-compose.yml`, `.env.example`) are edited by each slice only for its own entries.

**Story:** STORY-001
**Feature:** keycloak-realm
**Decisions owned:** K1, K3 (the dev IdPs), K5, K14, Q3, Q9, Q10 (realm mappers), Q13; QA answers 4, 5, 6 and 7 below
**Acceptance criteria:** AC-001.54, AC-001.63, AC-001.64, AC-001.65
**Description:** Add Keycloak 26.x to `docker-compose.yml` (pinned image, heap cap, health check, its own database `keycloak`) and a WireMock `fake-google` service, with the realm import `infra/keycloak/realm-tsolve.json` (the client `tsolve-web` with PKCE `S256` and the `acme` and `beta` redirect URIs, the `organization` scope and the `hd` mapper, SSO Session Max 8 h and Idle 60 min, registration off, no password form, IdPs hidden, the custom first-broker-login flow, brute-force detection, the IdPs `google-acme` and `google-beta` of type `oidc` pointing at `fake-google`, and users that match `DevAccounts` from Task 23a). In the backend: add `testcontainers-keycloak`; add `KEYCLOAK_WEB_CLIENT_SECRET` to `SignInProperties` as required and to `.env.example`, compose and the test config; add the start-up check of the discovery document of the realm `tsolve` (in `SignInConfig`). The old `login.` classes keep answering on `login.` until Task 24 deletes them. Nothing here changes the sign-in start or the callback: the old behaviour stays until Tasks 23b and 23c.

Answers that bind this task (QA step 1 questions, user, 5/11):
- **Discovery (Q4 = A).** "Both discovery documents" means the realms `tsolve` and `tsolve-ops`; this task checks `tsolve` only, Task 29 adds `tsolve-ops` with its import.
- **Keycloak down at start (Q5 = B).** The backend starts with a WARN that names the issuer; a reachable discovery document whose issuer differs from `TSOLVE_LOGIN_ORIGIN` + `/realms/tsolve` still fails start-up; there is no later re-check.
- **`SignInProperties` (Q6 = A).** `TSOLVE_SIGNING_KEY` and `GOOGLE_CLIENT_ID/SECRET` stay required for the old classes; `KEYCLOAK_WEB_CLIENT_SECRET` is added as required; Task 24 removes the old ones.
- **Fake Google (Q7 = A).** WireMock with response templating and a JWT-signing extension: the authorization stub encodes the nonce into the code, the token stub signs a fresh ID token per request. The same import serves the dev compose and CI. The dev IdPs are type `oidc` (Keycloak's `google` type has fixed Google URLs), so Google's `hostedDomain` enforcement is not testable here (runbook test sign-in, Task 28).
- **Discovery strictness (user, 7/11).** The check also fails start-up on a 3xx and on a 4xx other than 404, stricter than the Q2 A list; accepted.

**What Hiếu can see or try:** `docker compose up`: Keycloak is healthy; the admin console shows the realm `tsolve` with the client `tsolve-web`, the Organizations `acme` and `beta` and their IdPs; opening the realm's authorization URL for `tsolve-web` with `kc_idp_hint=google-acme` lands on the fake Google account chooser for the `acme` domain (the way back to the site answers 404 until Task 23c). A request without the hint shows no list of companies and no password form. Starting the backend with a wrong `TSOLVE_LOGIN_ORIGIN` fails and names the issuer.
**Files:**
- Create: `infra/keycloak/realm-tsolve.json`, `infra/keycloak/fake-google/mappings/*.json` (plus the JWT-signing WireMock extension, if it needs a small build of its own under `infra/keycloak/fake-google/`)
- Modify: `backend/src/main/java/vn/tsolve/identity/signin/{SignInConfig,SignInProperties}.java`, `backend/pom.xml`, `backend/src/main/resources/application.yml`, `docker-compose.yml`, `.env.example`, `backend/src/test/resources/config/application.yml`
- Test: `backend/src/test/java/vn/tsolve/identity/signin/{RealmImportIT,DiscoveryCheckTest}.java`; modify `SignInPropertiesTest`, `FakeGoogleIssuer` (the upstream that Keycloak brokers to)
**Dependencies:** Task 23a merged (Redis, the dev Workspace lookup, `DevAccounts`); Docker Desktop; none of the platform tasks.
**PR / Jira:** Jira KAN-276, branch `feat/KAN-276-identity-keycloak-sign-in`.
**Estimated size:** medium (2 modified production Java files, the realm import, the fake Google and the build and config files); 22 tests in 2 new test files and 2 modified.
**Test scope:** 22 test methods against the rule of about 12 per task (RealmImport 11, DiscoveryCheck 6, SignInProperties 5; the fixture has none). Over the rule, kept together because the realm import and its check are one result Hiếu can see. AC-001.54 and AC-001.63–.65 by `RealmImportIT` (token and client settings, the mappers `organization` and `hd`, no password form, IdPs hidden, the custom first-broker-login flow); edge 111 by `DiscoveryCheckTest`; the required secret by `SignInPropertiesTest`. QA step 1 must be re-run on this slice before its code starts.
**Verification:** Tests name AC-001.54, .63–.65; design risk rows 103 (the mappers), 104, 105, 110, 111, 114. Targeted: `cd backend && mvn -Dtest='DiscoveryCheckTest,SignInPropertiesTest' -Dit.test='RealmImportIT' verify` (the IT needs Docker); full `mvn verify` before the commit. Local browser check of the realm at `localhost`.

## Task 23b: Sign-in start through Keycloak: the authorization request in Redis — Jira KAN-288 (Subtask of KAN-275)

**Story:** STORY-001
**Feature:** keycloak-sign-in-start
**Decisions owned:** K5 (PKCE and the hint), K7 (the authorization request in Redis), Q3, Q8; QA answers 3 and 8 below
**Acceptance criteria:** AC-001.1, AC-001.3, AC-001.52, AC-001.53
**Description:** Add `spring-boot-starter-oauth2-client`. `KeycloakAuthorizationRequestResolver` (`kc_idp_hint` from the Workspace, PKCE `S256`, the redirect URI built from the request's scheme, host and port) and `RedisAuthorizationRequestRepository` with the `__Host-TSOLVE_AUTHREQ` cookie (read and delete in one step; the Redis wiring comes from Task 23a) are `@Component`s, so `SignInConfig` is not touched again. `SignInStartController` builds the request through them, saves it and redirects to Keycloak; it does not need the Spring OAuth2 login filter, so `AuthSecurityConfig` stays for Task 23c. The AC-001.2 test in `SignInStartControllerTest` is deleted and its id retired. The callback does not exist yet: the redirect back to the site answers 404 until Task 23c.

Answers that bind this task (QA step 1 questions, user, 5/11):
- **`admin.` (Q3 = A).** Sign-in start on `admin.` keeps the old state + `login.` authorize path and its AC-001.28 test stays green; the callback on `admin.` answers 404 until Task 29.
- **Redirect URI (Q8 = A).** The origin of `redirect_uri` comes from the request; set `server.forward-headers-strategy=framework` so the origin behind Caddy is the public one. The host has already resolved to a Workspace, and Keycloak's exact match of the registered URIs is the guard.

**What Hiếu can see or try:** with the stack of Task 23 up, `http://acme.localhost:<port>/api/v1/auth/sign-in` goes to Keycloak and then to the fake Google account chooser for the `acme` domain; a Redis key holds the authorization request and the browser has the `__Host-TSOLVE_AUTHREQ` cookie; an unknown host or `admin.` behaves as before. The page after the chooser is a 404 until Task 23c.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/signin/{KeycloakAuthorizationRequestResolver,RedisAuthorizationRequestRepository}.java`
- Modify: `backend/src/main/java/vn/tsolve/identity/signin/SignInStartController.java`, `backend/pom.xml`, `backend/src/main/resources/application.yml`, `backend/src/test/resources/config/application.yml`
- Test: `backend/src/test/java/vn/tsolve/identity/signin/{KeycloakAuthorizationRequestResolverTest,RedisAuthorizationRequestRepositoryIT}.java`; modify `SignInStartControllerTest`
**Dependencies:** Task 23a and Task 23 merged (the realm and the client `tsolve-web`); Docker Desktop.
**PR / Jira:** branch `feat/KAN-288-identity-keycloak-sign-in-start`; Jira KAN-288 (Subtask of KAN-275).
**Estimated size:** medium (2 new and 1 modified production Java files, plus build and config files); 28 tests in 2 new test files and 1 modified.
**Test scope:** 28 test methods against the rule of about 12 per task (Resolver 8, StartController 11, Redis IT 9). Over the rule, kept together because the start cannot be tried without the saved request. AC-001.1, .3, .52 by `KeycloakAuthorizationRequestResolverTest` and `SignInStartControllerTest`; AC-001.53 (cookie, read and delete in one step) by `RedisAuthorizationRequestRepositoryIT`. Whether S8 and S9, the refusal of AC-001.48, stay here or move to Task 25b is settled in the QA re-run (S9 needs `organizationId` from Task 23a). QA step 1 must be re-run on this slice before its code starts.
**Verification:** Tests name AC-001.1, .3, .52, .53. Targeted: `cd backend && mvn -Dtest='KeycloakAuthorizationRequestResolverTest,SignInStartControllerTest' -Dit.test='RedisAuthorizationRequestRepositoryIT' verify` (the IT needs Docker); full `mvn verify` before the commit. Local browser run at `acme.localhost` up to the account chooser.

## Task 23c: Keycloak callback and the whole sign-in round trip — Jira KAN-289 (Subtask of KAN-275)

**Story:** STORY-001
**Feature:** keycloak-callback
**Decisions owned:** K7 (the callback and the stateless chain), Q2; QA answer 2 below
**Acceptance criteria:** AC-001.6, AC-001.8, AC-001.9, AC-001.55 (and AC-001.53, .54, .63–.65 end to end)
**Description:** `OidcCallbackHandler` (request check → MSG141, Keycloak error and token failures → MSG06, cookie always expired; on success it forwards in the same request to a dev-profile `DevClaimsController` that shows the claims) and `AuthSecurityConfig` (the OAuth2 login callback, stateless, `NullSecurityContextRepository`, no HTTP session; the new chain ignores the `login.` host; the callback on `admin.` answers 404). The Account checks, `sub` binding and the session are Tasks 25 and 26.

Answers that bind this task (QA step 1 questions, user, 5/11):
- **Success without a session (Q2 = A).** The success handler forwards to `DevClaimsController` (dev profile only), which answers 200 with `sub`, email, `organization` and `hd`; nothing is stored and nothing is put in a URL. Outside `dev` a success answers 302 `/login?error=MSG06` with one WARN ("session not built yet") until Task 26a.

Notes, not scope of Tasks 23, 23b or 23c: (1) an optional real-Google IdP switched on by `.env` (`GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`) for a manual smoke test belongs to the Keycloak provisioning task (Task 28) and the runbook `docs/runbooks/onboard-company.md`; (2) a real Google Workspace or Cloud Identity domain is a prerequisite of the staging smoke test and of production readiness (`hd` exists only for Workspace domains), not of these tasks; (3) Microsoft Entra ID is NOT in scope and needs a separate Change Mode decision (spec and ADR).

**What Hiếu can see or try:** `docker compose up`, then `http://acme.localhost:<port>/api/v1/auth/sign-in` goes to Keycloak, then to the fake Google account chooser for the `acme` domain, back to the site's callback, and the dev page shows the verified claims (`sub`, email, `organization`, `hd`). A callback opened in a second browser answers `/login?error=MSG141`. A sign-in request with the hint removed shows no list of companies and no password form.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/signin/OidcCallbackHandler.java`, `backend/src/main/java/vn/tsolve/identity/dev/DevClaimsController.java`
- Modify: `backend/src/main/java/vn/tsolve/identity/AuthSecurityConfig.java`
- Test: `backend/src/test/java/vn/tsolve/identity/signin/{OidcCallbackHandlerTest,TwoInstanceCallbackIT,KeycloakSignInEndToEndIT}.java`; modify `AuthSecurityConfigTest`
**Dependencies:** Task 23a, Task 23 and Task 23b merged; Docker Desktop; none of the platform tasks (the dev lookup answers for `acme` and `beta`).
**PR / Jira:** branch `feat/KAN-289-identity-keycloak-callback`; Jira KAN-289 (Subtask of KAN-275).
**Estimated size:** medium (2 new and 1 modified production Java files); 34 tests in 3 new test files and 1 modified.
**Test scope:** 34 test methods against the rule of about 12 per task (OidcCallbackHandler 15, AuthSecurityConfig 5, TwoInstance 3, EndToEnd 11). Over the rule; the unit tests are fast and the two ITs are the slow part. AC-001.6, .8, .9 by `OidcCallbackHandlerTest`; AC-001.55 by `AuthSecurityConfigTest` and `TwoInstanceCallbackIT`; AC-001.53, .54 and .63–.65 end to end by `KeycloakSignInEndToEndIT`. QA step 1 must be re-run on this slice before its code starts.
**Verification:** Tests name AC-001.6, .8, .9, .55 and the end-to-end ids; design risk rows 115 and 122. Targeted: `cd backend && mvn -Dtest='OidcCallbackHandlerTest,AuthSecurityConfigTest' -Dit.test='KeycloakSignInEndToEndIT,TwoInstanceCallbackIT' verify` (the ITs need Docker); full `mvn verify` before the commit. Local browser run through Keycloak at `acme.localhost`.

## Task 24: Remove the custom sign-in — Jira KAN-295 (Subtask of KAN-275)

**Story:** STORY-001
**Feature:** remove-custom-sign-in
**Decisions owned:** K12
**Acceptance criteria:** none passed. It retires the code and tests of AC-001.2, .4, .5, .17, .19, .35, .36, .37, .39, .44, .45, .46, .47, .49, .50 and .51 (ids never reused).
**Description:** Delete `AuthorizeController`, the `login.` `CallbackController`, `GoogleIdentity`, `GoogleOidcClient`, `IdTokenVerifier`, the backend `LoginPage`, `SignInCookie`, `SignInState`, `SignInStateRepository`, `SignInStateService`, `SignedToken`, `HandOffCode`, `HandOffCodeRepository`, `HandOffCodeService`, and their tests (`AuthorizeControllerTest`, `IdTokenVerifierTest`, `LoginPageTest`, `SignInCookieTest`, `SignInStateRepositoryIT`, `SignInStateServiceTest`, `SignedTokenTest`, `CallbackControllerTest`, `CallbackFailureLoggingTest`, `HandOffCodeSchemaIT`, `HandOffCodeServiceTest`, `HandOffStore`). New changesets drop `sign_in_states` and `hand_off_code` (the files `004`, `005`, `006`, `007` are never edited). Remove `TSOLVE_SIGNING_KEY`, `tsolve.oidc.google.*` and the `GOOGLE_*` values from the web process; remove `/api/v1/auth/authorize` and `/api/v1/auth/complete` from the OpenAPI file and regenerate; `AuthHosts` keeps only Workspace site vs `admin.`. The build and the suites stay green.
**What Hiếu can see or try:** `git diff --stat` shows the removal; `mvn verify` is green; the Task 23c sign-in still works; `docker compose down -v` then `up` starts clean (note for developers whose database ran the unreleased `008` and `009`, row 120).
**Files:**
- Delete: the classes and tests above
- Modify: `backend/src/main/java/vn/tsolve/identity/{AuthSecurityConfig}.java`, `backend/src/main/java/vn/tsolve/identity/signin/{AuthHosts,SignInConfig,SignInProperties}.java`, `backend/src/main/resources/db/changelog/db.changelog-master.xml`, `backend/src/main/resources/application.yml`, `.env.example`, `frontend/openapi/tsolve-api.yaml`
- Create: `backend/src/main/resources/db/changelog/changes/<next>-identity-drop-sign-in-states.sql`, `<next>-identity-drop-hand-off-code.sql`
- Generate only: `frontend/src/shared/api/generated/**`
- Test: modify `AuthHostsTest` if any; a changelog test that both tables are gone
**Dependencies:** Tasks 23, 23b and 23c merged.
**PR / Jira:** branch `refactor/KAN-295-identity-remove-custom-sign-in`; Jira KAN-295.
**Estimated size:** medium (about 8 modified production files; mostly deletions); 2 new tests
**Verification:** `mvn verify`; `cd frontend && npm run generate:api` leaves no diff and the frontend `verify` passes; `sdd.ts trace identity STORY-001` lists no retired id; design risk row 120.

## Task 25a: The `sub` binding of the Account — Jira KAN-296 (Subtask of KAN-275)

**Story:** STORY-001
**Feature:** account-sub-binding
**Decisions owned:** K8, Q11
**Acceptance criteria:** AC-001.12, AC-001.13, AC-001.15, AC-001.56
**Description:** New tenant changeset: `app_user.keycloak_sub` (unique). `AccountSignInService` (inside `TenantScope.runIn`) matches the Account by `sub`, else on a first sign-in by the verified email (ignoring case), binds the `sub` and refuses a `sub` bound to another Account (MSG09, `WARN` with the Account id); a Deactivated Account is refused (MSG10); it records the full name and the sign-in times (the Account update named by AC-001.16, which is traced in Task 26a). `app_user.email` is not updated by a later sign-in. `OidcCallbackHandler` calls the service in Task 25b; until then only its tests run it.
**What Hiếu can see or try:** the tests only: the first sign-in of a seeded Account binds its `sub`; the same Keycloak user after `sub` was bound to another Account → MSG09; a Deactivated Account → MSG10; an Account of Workspace B is never found from Workspace A (two databases).
**Files:**
- Create: `backend/src/main/resources/db/changelog/changes/<next>-identity-app-user-keycloak-sub.sql`
- Modify: `backend/src/main/java/vn/tsolve/identity/account/{Account,AccountRepository,AccountSignInService}.java`, `backend/src/main/resources/db/changelog/db.changelog-master.xml`
- Test: `backend/src/test/java/vn/tsolve/identity/account/{AccountRepositoryIT,AccountSubBindingTest}.java`, `backend/src/test/java/vn/tsolve/identity/signin/CallbackAccountIsolationIT.java` (two Workspaces, two databases, two IdPs: rows 106, 24)
**Dependencies:** Task 24 merged.
**PR / Jira:** branch `feat/KAN-296-identity-account-sub-binding`; Jira KAN-296 (KAN-235 stays Done).
**Estimated size:** small (3 production files, 1 changeset); about 8 tests
**Verification:** Tests name AC-001.12, .13, .15, .56; design risk rows 113, 119. Targeted: `cd backend && mvn -Dtest='AccountSubBindingTest' -Dit.test='CallbackAccountIsolationIT,AccountRepositoryIT' verify`; full `mvn verify`.

## Task 25b: The Workspace checks of the callback and the sign-in start — Jira KAN-297 (Subtask of KAN-275)

**Story:** STORY-001
**Feature:** callback-workspace-checks
**Decisions owned:** K2, K11, Q10
**Acceptance criteria:** AC-001.7, AC-001.10, AC-001.11, AC-001.14, AC-001.48, AC-001.74
**Description:** The `slug`, the Organization id and `DevWorkspaceLookup` come from Task 23a (KAN-287); this task uses them. `OidcCallbackHandler` runs the AC-001.14 order inside `TenantScope.runIn`: Organization and `hd` (both) → Workspace Active → Account (Task 25a) → Account Active; only the first failure is reported. `SignInStartController` refuses a Workspace with no Google domain or no Organization id (AC-001.48). There is no status gate: a Workspace is Active at creation; if Google has not got the redirect URI yet, Google refuses and the Workspace site shows the normal sign-in error (runbook).
**What Hiếu can see or try:** locally, the dev claims page of Task 23c now ends in each outcome: `beta`'s Google user on `acme` → `/login?error=MSG122`; a user with no Account → MSG09; a Deactivated Account → MSG10; a suspended Workspace → MSG120; a Workspace with no Organization id → MSG141 at sign-in start.
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/identity/signin/{OidcCallbackHandler,SignInStartController}.java`, `backend/src/main/java/vn/tsolve/identity/mock/MockSignedInCallerFilter.java` (approved Minor 6 fix; another owner's mock code)
- Used, not modified (done in Task 23a): `WorkspaceLookup`, `WorkspaceRef` (`slug`, `organizationId`), `NoWorkspaceLookup`, `identity/dev/DevWorkspaceLookup.java`, `identity/dev/DevAccounts.java`
- Test: `backend/src/test/java/vn/tsolve/identity/signin/CallbackAccountChecksTest.java` (new), `backend/src/test/java/vn/tsolve/identity/signin/{SignInStartControllerTest,OidcCallbackHandlerTest,CallbackAccountIsolationIT,KeycloakSignInEndToEndIT,TwoInstanceCallbackIT,SignInTestFixtures}.java`, `backend/src/test/java/vn/tsolve/identity/signin/port/InMemoryWorkspaceLookup.java`, `backend/src/test/java/vn/tsolve/identity/AuthSecurityConfigTest.java`, `backend/src/test/java/vn/tsolve/identity/mock/MockSignedInCallerFilterTest.java`
- Build: `backend/pom.xml` (Testcontainers 1.21.4, approved out-of-scope change for Docker 29)
**Dependencies:** Task 25a merged; the platform change requests sent (the real lookup waits for them; the dev and in-memory lookups do not).
**PR / Jira:** branch `feat/KAN-297-identity-callback-workspace-checks`; Jira KAN-297.
**Estimated size:** small (4 production files); about 9 tests
**Verification:** Tests name AC-001.7, .10, .11, .14, .48, .74; design risk rows 103, 106, 124, 133. Targeted: `cd backend && mvn -Dtest='CallbackAccountChecksTest,SignInStartControllerTest' verify`; full `mvn verify`.

## Task 26a: Redis session and `WebSessionFilter` — KAN-232 (re-scoped)

**Story:** STORY-001
**Feature:** workspace-session
**Decisions owned:** K9, Q15
**Acceptance criteria:** AC-001.16, AC-001.18, AC-001.20, AC-001.21, AC-001.22, AC-001.23, AC-001.24, AC-001.25, AC-001.27
**Description:** Salvage of the uncommitted Task 10 tree (see the header): `WebSessionStore` (Redis, `tsolve:session:<hash>`; gets the `id_token_hint`), `WebSession`, `SessionCookie`, `WebSessionFilter` with the rules of the old design (site and kind MSG123, 8 h / 60 min MSG07, the Account re-read with MSG10, the `X-TSolve-Background` header, a cookie that names no session is anonymous and is cleared), `SecurityProblemWriter` texts, the `WebSessionFilter` registration in `SecurityConfig`, Redis in compose, pom and yml (already there: Redis comes from Task 23a (KAN-287)). `OidcCallbackHandler` now creates the session (AC-001.18) and redirects to `returnTo` or `/`. Until Task 26b the `TSolveUser` has no Roles. AC-001.16 is traced here: its Account update is written in Task 25a, its last bullet (the session) in this task. Dropped: `CompleteController`, `StartCookie`, the changesets `008` and `009`, the hand-off edits and the dev fake Google classes. PR #119's `UserListSessionFilter` and `WorkspaceSessionBinding` are not carried into identity (Q15); the note to its owner is Hiếu's, outside this plan.
**What Hiếu can see or try:** a full local sign-in through Keycloak ends on `/` with the `__Host-TSOLVE_SESSION` cookie set (host-only, `HttpOnly`, `Secure`, `Lax`); the same cookie copied to `beta.localhost` or `admin.localhost` → MSG123; 60 idle minutes → MSG07; Deactivating the Account → MSG10 at the next request.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/session/{WebSession,WebSessionStore,WebSessionFilter,SessionCookie}.java`
- Modify: `backend/src/main/java/vn/tsolve/identity/signin/OidcCallbackHandler.java`, `backend/src/main/java/vn/tsolve/common/security/{SecurityConfig,SecurityProblemWriter}.java`, `docker-compose.yml`, `backend/pom.xml`, `backend/src/main/resources/application.yml`
- Test: `backend/src/test/java/vn/tsolve/identity/session/{WebSessionFilterTest,WebSessionStoreIT,SessionRedisDownTest,AbstractSessionIT,SessionTestFixtures,WhoAmITestController}.java`, `backend/src/test/java/vn/tsolve/identity/signin/SessionCreationTest.java`
**Dependencies:** Task 25b merged; be-foundation `roles-security` on `main` (`TSolveUser`, the deny-by-default chain, ProblemDetail 401 bodies).
**PR / Jira:** branch `feat/KAN-232-identity-workspace-session` (the existing branch name; a new branch from `main` with the salvaged patch applied); Jira KAN-232.
**Estimated size:** medium (7 production Java files, most salvaged from the uncommitted tree, plus compose, pom and yml); 7 tests
**Verification:** Tests name AC-001.16, .18, .20–.25, .27; AC-001.20 and .21 are two-Workspace tests; design risk rows 114, 123 and the older rows 27–32, 90, 91, 102 that survive. Targeted: `cd backend && mvn -Dtest='WebSessionFilterTest,SessionCreationTest,SessionRedisDownTest' -Dit.test='WebSessionStoreIT' verify`; full `mvn verify`; the local sign-in run.

## Task 26b: `user_role`, the Roles and the Workspace binding in the session — Jira KAN-298 (Subtask of KAN-275)

**Story:** STORY-001
**Feature:** user-role
**Decisions owned:** K11, KAN-298 Q1-Q8 (all A, 2026-11-11)
**Acceptance criteria:** AC-001.26, AC-001.76
**Description:** Salvage of the uncommitted Task 10 tree: `AccountRole`, `AccountRoleRepository` (built as a bean by `SessionConfig`, from a `JdbcTemplate`), and the dev Account and Role seeder `DevAccountSeeder` (adapted to the `DevAccounts` that is on `main`). `user_role` already exists on `main` (`019-identity-user-role-department.sql`, KAN-107): no new changeset and no edit of `db.changelog-master.xml`. `WebSessionFilter` (a) puts a `TSolveUser` with the Account's current id, email, full name and Roles in the security context at each request, so a Role change applies from the next request (AC-001.26; Task 26a's filter built it without Roles), and (b) binds the Workspace of the session through `TenantScope.runIn(session.workspaceId(), ...)` around `chain.doFilter`, after the host check passed, only for a valid Workspace session, and removes it when the request ends, also on an exception (AC-001.76; `IOException` and `ServletException` from the chain are wrapped and rethrown, as `MockSignedInCallerFilter` does). No default Workspace: a signed-in request that needs one with none bound answers 500 MSG06. The four obsolete dev classes copied in from the old Task 10 tree (`identity/dev/DevGoogleController`, `DevGoogleIssuer`, `DevSecurityConfig`, `DevStartupGuard`) are deleted from the worktree; they are not part of this task. `MockSignedInCallerFilter` (profile `identity-mock`) stays; its removal is its own item after 26b, and its nested-`runIn` conflict with a real session of another Workspace is a known limit (design row 135).
**What Hiếu can see or try:** the dev seeder creates Accounts with Roles that match the Keycloak realm import users; after a sign-in the whoami test endpoint shows the Roles; changing a Role in the database shows at the next request; with a real session the user list endpoint answers from that Workspace's database instead of 500; a session of Workspace A never reads Workspace B.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/account/{AccountRole,AccountRoleRepository}.java`, `backend/src/main/java/vn/tsolve/identity/dev/DevAccountSeeder.java`
- Modify: `backend/src/main/java/vn/tsolve/identity/session/{WebSessionFilter,SessionConfig}.java`; `Account.java` only if the Roles go on the entity
- Delete (worktree only, untracked): `backend/src/main/java/vn/tsolve/identity/dev/{DevGoogleController,DevGoogleIssuer,DevSecurityConfig,DevStartupGuard}.java`
- Test (all Create): `backend/src/test/java/vn/tsolve/identity/dev/{DevAccountSeederIT,DevSessionWhoAmITest}.java`, `backend/src/test/java/vn/tsolve/identity/session/{RoleChangeTest,WorkspaceBindingTest}.java`, `backend/src/test/java/vn/tsolve/identity/account/AccountRoleRepositoryIT.java`. `WorkspaceBindingTest` covers: bound inside the endpoint; gone after the request, also when the endpoint throws; a session of Workspace A never reads Workspace B (two Workspaces); no binding for an anonymous request.
**Dependencies:** Task 26a merged; AC-001.76 approved (the spec edit locks the code until then).
**PR / Jira:** branch `feat/KAN-298-identity-user-role`; Jira KAN-298 (own issue). One task, one PR, one feature `user-role`.
**Estimated size:** small (about 5 production files: `AccountRole`, `AccountRoleRepository`, `WebSessionFilter`, `SessionConfig`, `DevAccountSeeder`; the binding adds about 25 lines to `WebSessionFilter`); about 8 tests
**Verification:** Tests name AC-001.26 and AC-001.76; design risk rows 32, 134, 135. Targeted: `cd backend && mvn -Dtest='RoleChangeTest,WorkspaceBindingTest,DevSessionWhoAmITest' -Dit.test='DevAccountSeederIT,AccountRoleRepositoryIT' verify`; full `mvn verify`.

## Task 27a: Logout with Keycloak end-session — KAN-106

> **Split 2026-11-12 (delegated decision, accepted by Hiếu).** Task 27 is now 27a and 27b, because the QA plan has 22 tests. 27a keeps KAN-106; 27b is a new Subtask of KAN-106 (KAN-312).

**Story:** STORY-002
**Feature:** logout-rp-initiated
**Decisions owned:** K10, Q7
**Acceptance criteria:** AC-002.1, AC-002.2, AC-002.3 (the `LOGOUT` reason), AC-002.6, AC-002.8
**Description:** `POST /api/v1/auth/logout` (CSRF) ends the Redis session, expires the cookie, publishes `SessionEnded` (`LOGOUT`) once, and answers 200 `{ logoutUrl }` built from Keycloak's `end_session_endpoint`, `client_id`, the session's `id_token_hint` (when it has one) and `post_logout_redirect_uri` (the request's own origin plus `/login`). The realm and client come from the session's kind (`tsolve` and `tsolve-web`; `tsolve-ops` and `tsolve-console` for an Operator session, tested in the builder only until Task 29). The end Lua returns 1 to the caller whose DEL removed the key, and only that caller publishes; a logout that loses the claim still answers 200 and publishes nothing. `tsolve-web` gets the post-logout redirect URIs of the two dev sites (`post.logout.redirect.uris`, the two `/login` URIs on port 8080). The OpenAPI answer changes from 204 to 200 and is regenerated. fe-foundation's `useSignOut` must navigate to `logoutUrl` (a separate item, KAN-311, a Subtask of KAN-103 that relates to KAN-106, with its own PR on `frontend/src/shared/auth`).
**What Hiếu can see or try:** log out on `acme.localhost`: the browser goes through Keycloak's end-session page back to `/login`; "Sign in" afterwards asks Google again (Keycloak's SSO session is gone); the old cookie answers MSG07.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/session/{LogoutController,KeycloakLogoutUrlBuilder,SessionEnded}.java`
- Modify: `backend/src/main/java/vn/tsolve/identity/session/WebSessionStore.java`, `frontend/openapi/tsolve-api.yaml`, `infra/keycloak/realm-tsolve.json` (`post.logout.redirect.uris` of `tsolve-web`)
- Generate only: `frontend/src/shared/api/generated/**`
- Test: `backend/src/test/java/vn/tsolve/identity/session/{LogoutControllerTest,KeycloakLogoutUrlBuilderTest}.java`
**Dependencies:** Task 26a merged; KAN-311 (fe-foundation change request: `useSignOut` navigates to `logoutUrl`) merged before or with this PR.
**PR / Jira:** branch `feat/KAN-106-identity-logout`; Jira KAN-106.
**Estimated size:** medium (6 production files incl. the contract and the realm file); 11 tests (8 + 3)
**Verification:** Tests name AC-002.1, .2, .3, .6 and .8; design risk rows 114, 116. Targeted: `cd backend && mvn -Dtest='LogoutControllerTest,KeycloakLogoutUrlBuilderTest' verify`; `cd frontend && npm run generate:api` with no diff; full `mvn verify`.

## Task 27b: Session expiry index, sweep and the `EXPIRED` / `DEACTIVATED` events — Jira KAN-312 (Subtask of KAN-106; split from Task 27)

**Story:** STORY-002
**Feature:** session-expiry-events
**Decisions owned:** none new (the expiry memo's option B)
**Acceptance criteria:** AC-002.3 (the `EXPIRED` and `DEACTIVATED` reasons, exactly one event), AC-002.4
**Description:** The sorted set `tsolve:session:expiry` (member `<keyHash>|<workspaceId>|<accountId>`, score = the session's deadline; Workspace sessions only), kept by `create` and `touch`; a `@Scheduled` sweep every minute (the time comes from `IdentityClock`); the `EXPIRED` event within 15 minutes of the deadline; the filter's limit path publishes `EXPIRED` and its deactivation path publishes `DEACTIVATED`. Every end path claims the session by one atomic Lua (DEL on the key and ZREM on the member; it returns 1 when either removed something), so exactly one instance publishes, and a session stored without an index entry still ends with one event. This closes the gap left after Task 27a, where the filter's limit and deactivation paths end a session without an event.
**What Hiếu can see or try:** a session left idle past its limit gets one `EXPIRED` event within 15 minutes (the sweep, or the next request); a Deactivated Account's next request ends its session with one `DEACTIVATED` event; two instances never publish the same event twice.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/session/SessionExpiryPublisher.java`
- Modify: `backend/src/main/java/vn/tsolve/identity/session/{WebSessionStore,WebSessionFilter,SessionConfig}.java` (SessionConfig passes the publisher to the filter; `@EnableScheduling` is already active app-wide, so it is not added), `backend/src/test/resources/config/application.yml` (`TSOLVE_SESSION_SWEEP_CRON: "-"`, sweep off in tests)
- Test: `backend/src/test/java/vn/tsolve/identity/session/{SessionEndedEventTest,SessionExpiryPublisherIT}.java`; modify `backend/src/test/java/vn/tsolve/identity/session/WebSessionStoreIT.java` (AC-001.18 and edge 13 exclude the index key `tsolve:session:expiry`) and `SessionTestFixtures.java` (helpers `EXPIRY_INDEX`, `memberOf`, `scoreOf`)
**Dependencies:** Task 27a merged.
**PR / Jira:** branch `feat/KAN-312-identity-session-expiry`; a new Jira Subtask of KAN-106 (KAN-312).
**Estimated size:** small to medium (4 production files); 12 tests (2 + 10)
**Decided in QA (KAN-312, Hiếu 2026-11-12, all recommended):** Q1 `SessionExpiryPublisher(WebSessionStore, IdentityClock, ApplicationEventPublisher)` with `public void sweep()`, the store's package-private `boolean claim(String member)` (Lua: DEL the hash key + ZREM the member) and `end(String)` still returning `boolean` through the same Lua; Q2 `@Scheduled(cron = "${TSOLVE_SESSION_SWEEP_CRON:0 * * * * *}")`; Q3 the Account-gone path publishes `DEACTIVATED` (AC-002.3); Q4 the sweep's claim is conditional (`ZSCORE member <= now` in the same Lua), so a late `touch` never re-adds a member for an ended session; Q5 score = epoch milliseconds, due when `score < now`; Q6 member format as in the design.
**Verification:** Tests name AC-002.3 and AC-002.4. Targeted: `cd backend && mvn -Dtest=SessionEndedEventTest -Dit.test=SessionExpiryPublisherIT verify`; full `mvn verify`.

## Task 27c: `SessionEnded` `LOGOUT` for a session replaced by a new sign-in, and the sweep hardening — Jira KAN-314 (Subtask of KAN-106; follow-up to Task 27b)

**Story:** STORY-002
**Feature:** session-replaced-event
**Decisions owned:** decision 1 of the review of PR #211 (Hiếu, 2026-11-12, option A: the re-sign-in path publishes `LOGOUT`)
**Acceptance criteria:** AC-002.3 (the sentence added for the replaced session), AC-002.4 (the past-limit case stays `EXPIRED`)
**Description:** Tracked as BUG-203. When `OidcCallbackHandler` ends the old Workspace session of the same browser (AC-001.18), it publishes one `SessionEnded` with reason `LOGOUT`, so the chatbot's server-side data for that session is cleaned. Rules: (1) the event carries the OLD session's own Account id and Workspace id, read from the stored session before `end` (they can differ from the new sign-in, e.g. a user who switches Google accounts); (2) publish only when `end` returns true (the claim rule: exactly one event); (3) only for a Workspace session, an Operator session gets no event; (4) an old session already past a limit of AC-001.23 is not ended by the callback with `LOGOUT`: the callback leaves it to the sweep, so its event stays `EXPIRED` (AC-002.4). The QA plan must pin rule 4. The store gets a read accessor only if the callback cannot get the old session through the existing `find`. Also in this task (hardening deferred from the review of PR #211; no acceptance criterion changes): (i) in the sweep, the member is parsed in its own try, before the claim; (ii) one ERROR log line (no member text, no hash) for a dropped member; (iii) the sweep loop stops on a `DataAccessException` (break, log once) instead of looping; (iv) a member with an empty key hash is malformed; (v) a test that a listener which throws on one session does not stop the next member (the sweep goes on, the exception is logged by class name only).
**What Hiếu can see or try:** sign in on a Workspace site, then sign in again in the same browser: one `SessionEnded` `LOGOUT` for the first session (its own Account and Workspace ids) is published and the old key is gone; an old session past its idle limit gets no `LOGOUT`, only the sweep's `EXPIRED`; an Operator session replaced on `admin.` publishes nothing.
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/identity/signin/OidcCallbackHandler.java` (the `startSession` step that ends the old session; it gets the `ApplicationEventPublisher` and `IdentityClock` it needs), and, only if needed, a package-private or public read accessor in `backend/src/main/java/vn/tsolve/identity/session/WebSessionStore.java`; the sweep hardening (i) to (iv) in `backend/src/main/java/vn/tsolve/identity/session/SessionExpiryPublisher.java` and `WebSessionStore.java`
- Test: `backend/src/test/java/vn/tsolve/identity/signin/` (a new `SessionReplacedEventTest`, about 3 tests: the `LOGOUT` event with the old ids, no event for an Operator session, a past-limit old session left to the sweep and still `EXPIRED`) and `backend/src/test/java/vn/tsolve/identity/session/SessionExpiryPublisherIT.java` (the hardening tests (i) to (v))
**Dependencies:** Task 27b merged (KAN-312, #211). Task 29b comes after this task or rebases onto it (both edit `OidcCallbackHandler`).
**PR / Jira:** branch `feat/KAN-314-identity-session-replaced-event`; a new Jira Subtask of KAN-106 (KAN-314); bug row BUG-203.
**Estimated size:** small (about 1 production file for the feature, plus the hardening in the two session files); about 3 tests for the feature, plus the hardening tests
**Done when:** the tests above pass; OpenAPI is unchanged (`generate:api` / the OpenAPI diff is empty) and the sign-in callback's answer (redirect target, status) and its cookies are unchanged.
**Verification:** Tests name AC-002.3 and AC-002.4; design Edge Cases row 142. Targeted: `cd backend && mvn spotless:check` and `mvn -Dtest='SessionReplacedEventTest,SessionEndedEventTest,SessionCreationTest' -Dit.test='SessionExpiryPublisherIT,WebSessionStoreIT' verify` (session and signin test classes only; the full `mvn verify` runs in CI).

## Task 28: Keycloak provisioning port and Admin API adapter — Jira KAN-299 (Subtask of KAN-275)

**Story:** STORY-001
**Feature:** keycloak-provisioning
**Decisions owned:** K2, K3, K4, K6, Q3, Q4, Q12, Q14, Q16
**Acceptance criteria:** AC-001.57, AC-001.58, AC-001.59, AC-001.60, AC-001.61, AC-001.62
**Description:** The port `WorkspaceSignInProvisioner` (`provision`, `check`, `remove`), the no-op bean, and `KeycloakWorkspaceSignInProvisioner` over the Keycloak Admin REST API with the client `tsolve-provisioner` (least roles, in the realm import): Organization with the domain, the Google IdP `google-<slug>` (client id and secret from the provisioning profile, `hostedDomain`, hidden on the login page, the first-broker-login flow, the link to the Organization), the two URIs in `tsolve-web` (they include the post-logout redirect URI `<site origin>/login`, which Task 27a needs for logout); serialised by an advisory lock, a re-read and verify after each write, compensating deletes by alias; `remove` for the runbook. The credentials load only in the `ops` and Console profiles. The design's "Platform change requests" (status, columns, the call from `WorkspaceProvisioning`) are made by the platform owner; until then only the no-op bean is wired. The runbook `docs/runbooks/onboard-company.md` is updated if the adapter changes a step.
**What Hiếu can see or try:** a test or an `ops`-profile call creates the Organization, the IdP and the URIs for a new slug, and the Keycloak admin console shows them; the call twice changes nothing; a failure midway leaves nothing; `provision` for two slugs at once keeps all four URIs; a Workspace web profile starts without any Keycloak Admin or Google value.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/signin/port/{WorkspaceSignInProvisioner,NoopWorkspaceSignInProvisioner}.java`, `backend/src/main/java/vn/tsolve/identity/keycloak/{KeycloakWorkspaceSignInProvisioner,KeycloakAdminClient,ProvisioningLock,KeycloakProvisioningProperties}.java`
- Modify: `infra/keycloak/realm-tsolve.json` (the `tsolve-provisioner` client), `backend/src/main/resources/application.yml`, `.env.example`
- Test: `backend/src/test/java/vn/tsolve/identity/keycloak/{KeycloakWorkspaceSignInProvisionerIT,ProvisioningRaceIT,ProvisioningUndoIT,KeycloakAdminClientTest,ProvisioningProfileTest,NoopWorkspaceSignInProvisionerTest,FakeWorkspaceSignInProvisioner}.java`
**Dependencies:** Task 23 (Keycloak in compose and Testcontainers); the platform's `WorkspaceProvisioning` only for the real call (Task 14).
**PR / Jira:** branch `feat/KAN-299-identity-keycloak-provisioning`; Jira KAN-299.
**Changed expectations (QA Q1–Q8, 9/11; details in design "Rules", Provisioning):** `check`/`remove` find objects by the `tsolve.workspace-id` tag (the port is unchanged); `ops` with all three credentials wires the adapter, with one missing the no-op and one WARN; no command runner in this task; `ops` only (the Console profile is Task 29); `tsolve-provisioner` has an explicit minimal role list and a 403 test; the IdP copies `google-acme`'s broker settings; the URI origin comes from `TSOLVE_SITE_ORIGIN_TEMPLATE` (new value in `.env.example`, dev `http://{slug}.localhost:8080`, no new file); a lost URI means throw, undo own objects, ERROR, no repair; a different domain or slug for a provisioned Workspace throws.
**Estimated size:** medium (about 8 production files, no more); about 12 tests (the QA plan: 5 + 1 + 2 + 1 + 2 + 1)
**Verification:** Tests name AC-001.57–.62; design risk rows 107–109, 112, 118. Targeted: `cd backend && mvn -Dtest='KeycloakAdminClientTest,ProvisioningProfileTest,NoopWorkspaceSignInProvisionerTest' -Dit.test='KeycloakWorkspaceSignInProvisionerIT,ProvisioningRaceIT,ProvisioningUndoIT' verify`; full `mvn verify`.

## Task 29a: Realm `tsolve-ops` and the Console sign-in start — KAN-233 (re-scoped; split from Task 29)

> **Split 2026-11-12 (29-QA Q1 = A).** Task 29 is now 29a and 29b: the QA plan counted about 16 production files and 20 tests, over the cap. 29a is the realm and the start of the sign-in on `admin.`; 29b is the callback and the Operator session. 29a keeps KAN-233.

**Story:** STORY-001, STORY-002
**Feature:** operator-sign-in
**Decisions owned:** Q1 (B), K9; 29-QA Q1 (A), 29-QA Q2 (A), 29-QA Q3 (A), 29-QA Q4 (A), 29-QA Q5 (A, reversed 2026-11-12 to the redirect, option (a) of the 29a retry)
**Acceptance criteria:** AC-001.28, AC-001.66
**Description:** The realm import `infra/keycloak/realm-tsolve-ops.json`, a dev/CI file like `realm-tsolve.json` (29-QA Q4): the Google IdP `google-operators` is type `oidc` to the fake Google, with no `hd`, and its redirect URI is the literal dev admin origin + `/api/v1/auth/callback`; production values come from the runbook. The realm has no self-registration, no username/password form, brute-force detection on, SSO Session Max at most 8 h and Idle at most 60 min (AC-001.66 as changed 2026-11-12, 29-QA Q2), and the second factor is an OTP Form step, REQUIRED, in the flow that `google-operators` runs after each broker login: TOTP setup is forced at the first login and the code is asked at every login (29-QA Q3; not WebAuthn, not only `CONFIGURE_TOTP`). The confidential client `tsolve-console` has PKCE `S256` and the one exact redirect URI of `TSOLVE_ADMIN_ORIGIN`. Then the second client registration `tsolve-console` (issuer `.../realms/tsolve-ops`) in `KeycloakClientRegistrations`, its request resolver, and `SignInStartController` answering 302 on `admin.` (it answers 404 today) with the redirect URI taken from `TSOLVE_ADMIN_ORIGIN`, not from the request, and no `kc_idp_hint` (29-QA Q5, reversed 2026-11-12: Keycloak 26.4.7 cannot show a hardened `tsolve-ops` login page with one Google button and no username form, so the realm's browser flow uses the `identity-provider-redirector` with `defaultProvider=google-operators`; the Console start makes Keycloak answer a redirect (303) straight to `/broker/google-operators/login`, and no `tsolve-ops` login page is shown; the realm has only `google-operators`). `SignInConfig` extends the start-up discovery check to `tsolve-ops` (a wrong `issuer` fails start-up; an unreachable realm gives one WARN). `KEYCLOAK_CONSOLE_CLIENT_SECRET` is bound in `application.yml`, `.env.example` and the test config. The callback on `admin.` still answers 404 until Task 29b.
**What Hiếu can see or try:** on `admin.localhost`, "Sign in" goes straight to Google (Keycloak redirects at once; no `tsolve-ops` login page is shown); the first login asks to set up TOTP; the way back to `admin.` still answers 404 (the existing interim).
**Files:**
- Create: `infra/keycloak/realm-tsolve-ops.json`, `infra/keycloak/fake-google/mappings/authorize-operators.json` (plus its token stub if the token mapping is per user)
- Modify: `docker-compose.yml`, `.env.example`, `backend/src/main/resources/application.yml`, `backend/src/main/java/vn/tsolve/identity/signin/{SignInProperties,KeycloakClientRegistrations,KeycloakAuthorizationRequestResolver,SignInStartController,SignInConfig}.java`
- Test: `backend/src/test/java/vn/tsolve/identity/signin/{OpsRealmImportIT,OperatorSignInTest}.java` (the start part), one new method in `DiscoveryCheckTest.java`; `SignInStartControllerTest.answersNotFoundToSignInStartOnAdmin_AC_001_28_interim` is deleted (the `OperatorSignInTest` start test replaces it). Fixtures (not counted): `FakeKeycloakRealm` also serves `/realms/tsolve-ops`; `KEYCLOAK_CONSOLE_CLIENT_SECRET` in `backend/src/test/resources/config/application.yml` and in the env lists of `KeycloakItStack`, `KeycloakSignInEndToEndIT`, `TwoInstanceCallbackIT`, `DiscoveryCheckTest` and `SignInPropertiesTest`.
**Dependencies:** Task 26b merged.
**PR / Jira:** branch `feat/KAN-233-identity-operator-sign-in`; Jira KAN-233.
**Estimated size:** medium (10 files: 5 Java, `application.yml`, the realm and the fake-Google mapping, compose, `.env.example`); 8 tests (`OpsRealmImportIT` 5, `OperatorSignInTest` start 2, `DiscoveryCheckTest` 1)
**Verification:** Tests name AC-001.28 and .66; the AC-001.66 realm test also asserts no username/password form, brute-force detection, and SSO Max at most 8 h / Idle at most 60 min; design older row 111 and the new rows 136, 137, 138 of the 29-QA plan. Targeted: `cd backend && mvn -Dtest='OperatorSignInTest,DiscoveryCheckTest,SignInStartControllerTest' -Dit.test=OpsRealmImportIT -Dsurefire.failIfNoSpecifiedTests=false verify`; full `mvn verify`.

## Task 29b: Console callback and the Operator session — KAN-313 (new Subtask of KAN-233; split from Task 29)

**Story:** STORY-001
**Feature:** operator-session
**Decisions owned:** K9; 29-QA Q6 (A), 29-QA Q7 (A), 29-QA Q8 (A); User 2026-11-12 (URI + AC-002.1 admin. part)
**Acceptance criteria:** AC-001.29, AC-001.30, AC-001.31, AC-001.32, AC-001.33, AC-001.34, AC-002.1 (the `admin.` part)
**Description:** `OperatorAllowList` (`PLATFORM_OPERATOR_EMAILS`, trimmed, ignoring case, exact match only; read at start-up), `OperatorPrincipal`, and the callback on `admin.` in `OidcCallbackHandler`: the checks of AC-001.6, .8 and .9 against `tsolve-ops` and `tsolve-console`, then the allow-list check (MSG135 to `/login?error=MSG135` on `admin.`), the Operator session with no Account, no Workspace and none of the five Roles, no hand-off code, a redirect to the kept `returnTo` or `/`; every other Console failure goes to `/login?error=MSG06` on `admin.`. `AuthSecurityConfig` opens the callback on `admin.`. `WebSessionFilter` accepts an Operator session on `admin.` only, checks the allow-list at every request (a removed email ends the session with 401 MSG135, also for a background request), keeps the 8 h / 60 min limits of AC-001.34, and answers 401 MSG123 for an Operator session on a Workspace site (29-QA Q6: the host check comes first, as the filter's current order, so a removed email's cookie sent to a Workspace site gets MSG123 and the session is kept; the next request on `admin.` ends it with MSG135). `WebSessionFilter` answers 403 MSG08 to an Operator session on `admin.` for every `/api/**` request outside the Console list (`ConsolePaths` bean in `SessionConfig`: `POST /api/v1/auth/logout`), instead of relying on each controller's Role check; this closes `/api/solutions`, chatbot answers, ratings and unavailable documents, which have none (review Critical; 29-QA Q7 stays: `GET /api/v1/users` gives 403 MSG08, now from the filter). **Review fixes (PR #212, Hiếu 2026-11-12; the user accepted this added scope):** the Workspace sign-in no longer calls userinfo (ID token only; design note; test `no callback requests /userinfo`); AC-001.31 also covers a missing, expired or other-site saved request on `admin.` (MSG06); `OidcCallbackHandler` has one constructor taking `OperatorAllowList` and `AuthSecurityConfigTest`'s `@Import` gets the bean. `SecurityProblemWriter` gets the MSG135 text. Only this slice edits `WebSessionFilter`; it comes after Task 27's merge (Task 27 also edits that file), or rebases onto it. **Post-logout redirect URI and logout on `admin.` (User 2026-11-12):** `infra/keycloak/realm-tsolve-ops.json` gets the attribute `post.logout.redirect.uris` = `http://admin.localhost:8080/login` (the dev `TSOLVE_ADMIN_ORIGIN` + `/login`; the one URI, no other) on the client `tsolve-console` (Task 29a did not add it). AC-002.1 for `admin.`: the logout of an Operator session ends the Redis session, expires the cookie and answers 200 `{ logoutUrl }`, the `tsolve-ops` end-session URL with `client_id` `tsolve-console`, the kept `id_token_hint` and `post_logout_redirect_uri` = `/login` on `admin.`. Task 27a already built `LogoutController` and `KeycloakLogoutUrlBuilder` (the builder picks `tsolve-ops` / `tsolve-console` from the session kind OPERATOR, tested in the builder only); 29b reuses them and does not rewrite them. What is left for `admin.`: the realm URI, and the Operator session reaching `LogoutController` through the `WebSessionFilter` change above, with a test through the whole filter. Out of scope: Console profile (AC-001.61), follow-up.
**What Hiếu can see or try:** on `admin.localhost`, an allow-listed Operator signs in through Keycloak and reaches the Console placeholder; the Operator logs out on `admin.localhost` and lands on `/login` of `admin.` (Keycloak's end-session page accepts the redirect); any other Google user gets MSG135; the Operator cookie copied to a Workspace site gets MSG123; an Operator who also has a Workspace Account gets an Operator session on `admin.` and a Workspace session on `acme.`, never mixed.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/session/{OperatorAllowList,OperatorPrincipal}.java`
- Modify: `backend/src/main/java/vn/tsolve/identity/AuthSecurityConfig.java`, `backend/src/main/java/vn/tsolve/identity/signin/OidcCallbackHandler.java`, `backend/src/main/java/vn/tsolve/identity/session/WebSessionFilter.java`, `backend/src/main/java/vn/tsolve/common/security/SecurityProblemWriter.java`, `infra/keycloak/realm-tsolve-ops.json` (`post.logout.redirect.uris` of `tsolve-console`). `LogoutController` and `KeycloakLogoutUrlBuilder` (Task 27a) are reused; they change only if the `OperatorSessionTest` logout test shows a gap.
- Test: `backend/src/test/java/vn/tsolve/identity/signin/OperatorSignInTest.java` (the callback part), `backend/src/test/java/vn/tsolve/identity/session/OperatorSessionTest.java` (incl. `AC-002.1 an Operator logs out on admin.`), `backend/src/test/java/vn/tsolve/identity/signin/OpsRealmImportIT.java` (one QA test: `tsolve-console` has the one post-logout redirect URI `<TSOLVE_ADMIN_ORIGIN>/login` and no other). Fixtures (not counted): `OperatorProbeTestController` on `admin.`. Edits to existing tests: `TwoInstanceCallbackIT.answers404ToTheCallbackOnAdminAndOnAHostWithNoWorkspace_AC_001_54` drops `admin.localhost` from its `@ValueSource`; `WorkspaceBindingTest.unboundCases` loses the row "operator session on admin." (the `OperatorSessionTest` test replaces it). `WebSessionFilterTest` is not touched. Review-fix files: `backend/src/main/java/vn/tsolve/identity/session/SessionConfig.java` (modify: the `ConsolePaths` bean and the filter's constructor), and tests `OperatorSessionTest` (edge 141 x2), `OperatorSignInTest` (AC-001.31 bad saved request on `admin.`, folded into the existing edge 140 test, not counted), `backend/src/test/java/vn/tsolve/identity/signin/OidcCallbackHandlerTest.java` (`no callback requests /userinfo`), `backend/src/test/java/vn/tsolve/identity/AuthSecurityConfigTest.java` (`@Import` gets `OperatorAllowList`).
**Dependencies:** Task 29a merged; Task 27 merged (KAN-106, #208) because of `WebSessionFilter`. Comes after Task 27c or rebases onto it (both edit `OidcCallbackHandler`); merged with main on 2026-11-13, so `OidcCallbackHandler` has one constructor taking `OperatorAllowList` and the `ApplicationEventPublisher`.
**PR / Jira:** branch `feat/KAN-233-identity-operator-session`; a new Jira Subtask of KAN-233 (key KAN-313, filled by a Jira card).
**Estimated size:** medium (8 production files: 7 Java incl. `SessionConfig` plus the realm file; `LogoutController` / `KeycloakLogoutUrlBuilder` only if a gap shows, which would make 9, over the cap of 8); 17 tests (`OperatorSignInTest` callback 6, `OperatorSessionTest` 7, `OpsRealmImportIT` 1, review fixes 3: edge 141 `GET /api/solutions`, edge 141 `POST /api/v1/chatbot/answers`, `no callback requests /userinfo`). Tests are over the cap of about 12 by 5; the user accepted this fix scope on 2026-11-12.
**Verification:** Tests name AC-001.29–.34 and AC-002.1; AC-001.32 is a two-Workspace test; design older rows 29, 35, 36, 122 and the new rows 139, 140, 141 (141 extended 2026-11-12) of the 29-QA plan; AC-001.31 incl. the bad saved request. Targeted: `cd backend && mvn -Dtest='OperatorSignInTest,OperatorSessionTest,WorkspaceBindingTest' -Dit.test='TwoInstanceCallbackIT,OpsRealmImportIT' verify`; full `mvn verify`.

## Task 30a: Jira link request, confirm page and the confirm failures — KAN-234 (re-scoped; split from Task 30)

> **Split 2026-11-11 (Hiếu, option A).** Task 30 is now 30a and 30b: the Workspace database binding after `WebSessionFilter` is owned by Task 26b (KAN-298, not merged) and Task 30 must not fake it. 30a keeps KAN-234; 30b is a new Subtask of KAN-234.

**Story:** STORY-001
**Feature:** jira-link-sign-in
**Decisions owned:** Q2 (A), K5, K7, K8, K9
**Acceptance criteria:** AC-001.38, AC-001.69, AC-001.70, AC-001.72, AC-001.75 (new, the GET; AC-001.71 is in Task 30b)
**Description:** `JiraLinkRequestService` (a single-use request in Redis under `tsolve:jiralink:<SHA-256 hex of the id>`, 10 minutes, holding the Workspace, the tracker account, the Jira display name and the Jira site name from the verified Forge token; the URL origin comes from `TSOLVE_SITE_ORIGIN_TEMPLATE`) for `jira-app`; a non-consuming `GET /api/v1/auth/jira-link/{requestId}` in `JiraLinkController` that returns `{ jiraUserName, jiraSiteName }` (AC-001.75); the web-app route `/jira-link` (its own route in `routes.tsx`, outside `GuestOnly`, `RequireAuth` and `RequireWorkspace`) and `JiraLinkPage` with the confirm page "Link Jira user X (site S) to your account Y?" (X and S from the GET, Y from the session; "Cancel" goes to `/`; a bad `request` shows MSG141 with no Link button; on 401 it calls `startSignIn` again with the same `returnTo`, on 403 it shows MSG06 and offers "Link" again after the CSRF cookie is refreshed; it sends a signed-out person through the sign-in of Task 23c with that URL as `returnTo`), built first on mocks; the OpenAPI contract for the GET and for `POST /api/v1/auth/jira-link/confirm` (the 200 answer `{ code: MSG75 }` is defined now so the client is generated once; the page's MSG75 display and its test belong to Task 30b) and the regenerated client; and `JiraLinkController` with the failure answers that need only Redis, the session and CSRF (AC-001.72: 400 MSG141 for a missing, expired, used or other-Workspace request, on the GET and the POST, 401 MSG07, 403; order 401 > 403 > 400). `SecurityConfig` (a be-foundation file) moves `WebSessionFilter` before `CsrfFilter` so a signed-in POST with no CSRF token answers 403; Task 26b (KAN-298) edits `WebSessionFilter` in parallel, and this change must not touch it. The confirm POST reads and deletes the request in one step whatever the outcome (another Workspace's request is burned; a second POST answers 400 MSG141). The Workspace and tracker account come only from the stored request (AC-001.38). The success path (consume, record, MSG75) is not built: for a valid request the controller consumes the request and then answers 501 until Task 30b. No `jira_account_links` table, no `JiraAccountLink`, no repository, no changeset in this task. Design row 121 stays "mitigated"; option B (a typed code) is documented in the design if the team wants the Critical row closed.
**What Hiếu can see or try:** a dev call of `JiraLinkRequestService` prints the URL; opened signed out it goes through Keycloak and back to the confirm page, which names the Jira user and the site (from the GET) and the person's own account; "Cancel" records nothing and goes to `/`; a bad or missing `request` shows MSG141 with no Link button; a second open of the same URL, a URL made for `beta`, or a POST with no CSRF token answers the failure and records nothing.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/jiralink/{JiraLinkRequestService,JiraLinkController}.java` (the controller has the GET handler and the confirm POST; add a `JiraLinkRequest` record if the service returns one), `frontend/src/features/auth/pages/JiraLinkPage.tsx`
- Modify: `frontend/src/app/router/routes.tsx`, `frontend/openapi/tsolve-api.yaml` (the GET and the POST), `backend/src/main/java/vn/tsolve/common/security/SecurityConfig.java` (session filter before `CsrfFilter`; do not touch `WebSessionFilter`)
- Generate only: `frontend/src/shared/api/generated/**`
- Test: `backend/src/test/java/vn/tsolve/identity/jiralink/{JiraLinkRequestServiceTest,JiraLinkControllerTest}.java` (failures only, the GET's 200 and its non-consuming rule; the 501 after the request is consumed), `frontend/src/features/auth/pages/JiraLinkPage.test.tsx`
**Dependencies:** Task 26a merged (the Workspace session and CSRF); `jira-app` (KAN-124) calls the service once it exists.
**PR / Jira:** branch `feat/KAN-234-identity-jira-account-link`; Jira KAN-234.
**Estimated size:** small to medium (6 production files incl. frontend and `SecurityConfig`, plus the generated client); about 13 tests (the QA plan had 12; the GET adds one, 13 accepted)
**Verification:** Tests name AC-001.38, .69, .70, .72 and .75; design row 121; a `SecurityConfig` test shows a signed-in POST with no CSRF token answers 403. Targeted: `cd backend && mvn -Dtest='JiraLinkRequestServiceTest,JiraLinkControllerTest' verify`; frontend `npm run test -- src/features/auth`, then `generate:api` with no diff; full verify of both sides.

## Task 30b: Record the Jira account link — new Subtask of KAN-234 (split from Task 30)

**Story:** STORY-001, STORY-002
**Feature:** jira-link-record
**Decisions owned:** K8
**Acceptance criteria:** AC-001.71, AC-002.5
**Description:** `JiraAccountLink`, `JiraAccountLinkRepository`, the changeset `<next>-identity-jira-account-links.sql` with its `db.changelog-master.xml` include, and the real confirm in `JiraLinkController`: consume the link request, record the link between the request's tracker account and the session's Account in the Workspace database (replacing an earlier link of the same tracker account), answer MSG75 (`{tracker_name}` = Jira), create no new session. A test shows that logout keeps the Account's Jira links (AC-002.5: `AC-002.5 logout keeps the Account's Jira links`, in `JiraLinkControllerTest` or `JiraAccountLinkRepositoryIT`). This replaces the 501 of Task 30a. The 200 answer of the confirm is already in the contract (generated once in Task 30a); the page's MSG75 display and its test belong to this task. The changeset number is the next free number on `origin/main` when the 30b dev card starts.
**What Hiếu can see or try:** "Link" on the confirm page shows MSG75 and the `jira_account_links` row exists; linking the same tracker account again from another Account replaces the earlier row; the request URL does not work a second time.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/jiralink/{JiraAccountLink,JiraAccountLinkRepository}.java`, `backend/src/main/resources/db/changelog/changes/<next>-identity-jira-account-links.sql`
- Modify: `backend/src/main/java/vn/tsolve/identity/jiralink/JiraLinkController.java`, `backend/src/main/resources/db/changelog/db.changelog-master.xml`
- Test: `backend/src/test/java/vn/tsolve/identity/jiralink/JiraAccountLinkRepositoryIT.java`; the success cases added to `backend/src/test/java/vn/tsolve/identity/jiralink/JiraLinkControllerTest.java`
**Dependencies:** Task 30a merged; Task 26b merged (the Workspace database binding); Task 27a merged.
**PR / Jira:** branch `feat/KAN-234-identity-jira-account-link-record`; a new Jira Subtask of KAN-234 (KAN-310).
**Estimated size:** small (4 production files incl. the changeset); about 5 tests
**Verification:** Tests name AC-001.71 and AC-002.5; design row 121. Targeted: `cd backend && mvn -Dtest=JiraLinkControllerTest -Dit.test=JiraAccountLinkRepositoryIT verify`; full `mvn verify`.

## Task 31: Keycloak theme, failure pages and the Login screen check — Jira KAN-300 (Subtask of KAN-275)

**Story:** STORY-001
**Feature:** keycloak-theme
**Decisions owned:** K13, Q6
**Acceptance criteria:** AC-001.67, AC-001.68. Verifies the unchanged AC-001.40, .41, .42 and .43 (their tests from Task 7 stay green).
**Description:** The minimal T-Solve theme `infra/keycloak/themes/tsolve/login/` (logo, colours, no external resource, no script) on Keycloak's login and error pages; the error page shows the MSG06 text "Something went wrong. Please try again later." and a "Back to sign-in" link to `client.baseUrl` (falling back to a neutral URL kept in `theme.properties`); the logo is an inline SVG in `template.ftl`; the realm import sets `loginTheme: tsolve` and `tsolve-web.baseUrl` (dev `http://localhost:5173/`, prod `https://tsolve.io.vn/`). The tests (Task 23's Keycloak container) trigger each failure Keycloak cannot hand back (an expired login session, made by shortening `accessCodeLifespanLogin` to 2 s through the admin client and restoring it; an unknown `kc_idp_hint`; an internal error, made by the fake token endpoint answering 500, a test-only stub; the person cancelling at Google, made by sending `error=access_denied` to Keycloak's broker endpoint) and record which land on the themed page and which reach `/login?error=` (Q6). The fake Google copies Google's `redirect_uri_mismatch` (a 400 on its own host) and the test records it as "upstream page"; the Google cancel (`access_denied`) does not reach the callback: Keycloak 26.4.7 shows its own 400 page, so T8 checks that the themed page shows the MSG06 text and the "Back to sign-in" link. The callback side of AC-001.8 is pinned by the existing `prompt=none` test in `KeycloakSignInEndToEndIT`, not by a control row here. The mock sign-in page and `startSignIn` stay. The last card of the item, a `tsolve-doc-writer` card, updates the authentication guide to this design and links ADR-0003 and the runbook.
**What Hiếu can see or try:** a screenshot of Keycloak's login (when the hint is wrong), error and logout pages in the T-Solve theme; the failure table in the test output.
**Files:**
- Create: `infra/keycloak/themes/tsolve/login/{theme.properties,template.ftl,error.ftl,messages/messages_en.properties,resources/css/tsolve.css}`
- Modify: `infra/keycloak/realm-tsolve.json` (`loginTheme: tsolve`, `tsolve-web.baseUrl`), `docker-compose.yml` (the theme mount), `backend/src/test/java/vn/tsolve/identity/signin/KeycloakSignInEndToEndIT.java` (the theme mount only)
- Create (test-only helpers): `KeycloakItStack` (one singleton stack holder for both new ITs), `ThemePageScan`, `TestBrowser.followUntilSettled`, under `backend/src/test/java/vn/tsolve/identity/signin/`
- Test: `backend/src/test/java/vn/tsolve/identity/signin/KeycloakThemeIT.java`, `backend/src/test/java/vn/tsolve/identity/signin/KeycloakFailurePlacementIT.java`
**Dependencies:** Task 23 merged; Task 28 not required.
**PR / Jira:** branch `feat/KAN-300-identity-keycloak-theme`; Jira KAN-300.
**Estimated size:** small–medium (5 theme files, no production Java; test helpers); 8 tests (T1-T3 theme, T4 the upstream-page recording, T5-T8 themed-page failures incl. the Google cancel); no control row
**Verification:** Tests name AC-001.67 and .68; `cd frontend && npm run test -- src/features/auth src/app/dev` stays green for AC-001.40–.43. Targeted: `cd backend && mvn -Dit.test='KeycloakThemeIT,KeycloakFailurePlacementIT' verify`.

## Task 32: User List backend on PostgreSQL — KAN-107

**Story:** STORY-004
**Feature:** user-list-backend
**Decisions owned:** KAN-107 Q1–Q4 (Dương, 07/11)
**Acceptance criteria:** AC-004.9, AC-004.10, AC-004.11, AC-004.12, AC-004.13, AC-004.14, AC-004.15, AC-004.16, AC-004.17, AC-004.18
**Description:** Design "User List backend — KAN-107, Task 32". `GET /api/v1/users` and `GET /api/v1/users/departments` exactly as `frontend/openapi/tsolve-api.yaml` (no contract change), Admin only through `TSolveUser`, read in the `TenantScope` Workspace; changeset 019 (`user_role`, `app_user.department_id`); the `identity-mock` profile's caller filter and demo seed. Not in scope: a session filter, `/api/v1/me`, KAN-108/110 writes, the frontend MSW pass-through (separate quick change).
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/{controller/UserListController,dto/UserListQuery,dto/UserAccountResponse,dto/DepartmentRefResponse,service/UserListService,service/impl/UserListServiceImpl,repository/UserListRepository}.java`, `backend/src/main/java/vn/tsolve/identity/mock/{MockSignedInCallerFilter,MockIdentityConfiguration,MockIdentityProperties,MockUserListSeeder}.java`, `backend/src/main/resources/db/changelog/changes/019-identity-user-role-department.sql`, `backend/src/main/resources/application-identity-mock.yml`
- Modify: `backend/src/main/resources/db/changelog/db.changelog-master.xml`
- Test: `backend/src/test/java/vn/tsolve/identity/{dto/UserListQueryTest,controller/UserListControllerTest,UserListIT,mock/MockSignedInCallerIT}.java`
**Dependencies:** none on `main`; Tasks 26a/26b later replace the mock and reuse `user_role`.
**PR / Jira:** branch `feat/KAN-107-identity-user-list-backend`; Jira KAN-107.
**Estimated size:** medium (12 production files); about 25 tests
**Verification:** Tests name AC-004.9 to AC-004.18; `bun harnessclaude/hooks/sdd.ts trace identity STORY-004`; `cd backend && mvn verify`; `cd frontend && npm run generate:api` leaves no diff.

## Task 33: Add user backend on PostgreSQL — KAN-108

**Story:** STORY-005
**Feature:** add-user-backend
**Decisions owned:** KAN-108 Q1–Q3 (Dương, 07/11)
**Acceptance criteria:** AC-005.9, AC-005.10, AC-005.11, AC-005.12, AC-005.13, AC-005.14, AC-005.15, AC-005.16, AC-005.17
**Description:** Design "Add user backend — KAN-108, Task 33". `POST /api/v1/users` and `GET /api/v1/users/creation-options` exactly as `frontend/openapi/tsolve-api.yaml`; changeset 020 (`space`, `space_manager`); the `WorkspaceEmailRegistry` port; the mock seed's Spaces. Not in scope: invitation email, KAN-110 updates, the frontend MSW pass-through.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/{controller/UserCreationController,dto/CreateUserRequest,dto/UserCreationOptionsResponse,dto/SpaceRefResponse,service/UserCreationService,service/WorkspaceEmailRegistry,service/impl/UserCreationServiceImpl,service/impl/AcceptAllWorkspaceEmailRegistry,repository/UserCreationRepository}.java`, `backend/src/main/resources/db/changelog/changes/020-identity-space-manager.sql`
- Modify: `db.changelog-master.xml`, `identity/mock/{MockIdentityProperties,MockUserListSeeder}.java`, `application-identity-mock.yml`
- Test: `backend/src/test/java/vn/tsolve/identity/{service/impl/UserCreationServiceImplTest,controller/UserCreationControllerTest,UserCreationIT}.java`
**Dependencies:** Task 32 (branch `feat/KAN-107-identity-user-list-backend`, PR #162).
**PR / Jira:** branch `feat/KAN-108-identity-add-user-api` stacked on KAN-107; Jira KAN-108.
**Estimated size:** medium (10 production files); about 25 tests
**Verification:** Tests name AC-005.9 to AC-005.17; `sdd.ts trace identity STORY-005`; `cd backend && mvn verify`; `generate:api` no diff.
## Task 34: Update roles, Department and Spaces backend — KAN-110

**Story:** STORY-007
**Feature:** user-roles-backend
**Decisions owned:** KAN-110 Q1–Q10 (Dương, 07/11: all recommendations)
**Acceptance criteria:** AC-007.8, AC-007.9, AC-007.10, AC-007.11, AC-007.12, AC-007.13, AC-007.14, AC-007.15, AC-007.16, AC-007.17, AC-007.18, AC-007.19, AC-007.20, AC-007.21, AC-007.22, AC-007.23
**Description:** Design "Update roles backend — KAN-110, Task 34". `GET /api/v1/users/{userId}`, `GET /api/v1/users/{userId}/handover-options` and `PUT /api/v1/users/{userId}` exactly as `frontend/openapi/tsolve-api.yaml` and the MSW mock; changeset 023 (one Project Manager per Project); the mock seed's Projects. Not in scope: KAN-109 `PUT /users/{id}/status` (next feature), history tables, the frontend MSW pass-through.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/{controller/UserDetailController,dto/UserDetailResponse,dto/UserProjectResponse,dto/UserHandoverOptionsResponse,dto/UpdateUserRolesRequest,service/UserDetailService,service/UserRoleUpdateService,service/impl/UserDetailServiceImpl,service/impl/UserRoleUpdateServiceImpl,repository/UserDetailRepository,repository/UserRoleUpdateRepository}.java`, `backend/src/main/resources/db/changelog/changes/023-identity-one-project-manager.sql`
- Modify: `db.changelog-master.xml`, `identity/mock/MockUserListSeeder.java`
- Test: `backend/src/test/java/vn/tsolve/identity/{service/impl/UserRoleUpdateServiceImplTest,controller/UserDetailControllerTest,UserDetailIT,UserRoleUpdateIT}.java`
**Dependencies:** Task 32 (PR #162) and Task 33 (`feat/KAN-108-identity-add-user-api`: `space`, `space_manager`); this branch is rebased onto Task 33 before its ITs run.
**PR / Jira:** branch `feat/KAN-110-identity-user-roles-backend` stacked on KAN-108; Jira KAN-110.
**Estimated size:** large (13 production files); about 40 tests
**Verification:** Tests name AC-007.8 to AC-007.23; `sdd.ts trace identity STORY-007`; `cd backend && mvn verify`; `generate:api` no diff.

## Task 35: Account status backend — KAN-109

**Story:** STORY-006
**Feature:** user-status-backend
**Decisions owned:** KAN-109 Q1–Q3 (Dương, 10/11: all recommendations)
**Acceptance criteria:** AC-006.9, AC-006.10, AC-006.11, AC-006.12, AC-006.13, AC-006.14, AC-006.15, AC-006.16, AC-006.17, AC-006.18, AC-006.19
**Description:** Design "Account status backend — KAN-109, Task 35". `PUT /api/v1/users/{userId}/status` exactly as `frontend/openapi/tsolve-api.yaml` and the MSW mock, reusing Task 34's handover reads, locks and transfers; the mock seed's second Knowledge Manager. Not in scope: ending sessions and refusing sign-in (AC-001.13, AC-001.27), KAN-111/112 standalone handovers, the frontend MSW pass-through, schema changes.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/{service/UserStatusUpdateService,service/impl/UserStatusUpdateServiceImpl,service/impl/HandoverChoices}.java`
- Modify: `identity/controller/UserDetailController.java`, `identity/service/impl/UserRoleUpdateServiceImpl.java` (use `HandoverChoices`), `identity/repository/UserRoleUpdateRepository.java` (`updateStatus`), `identity/mock/MockUserListSeeder.java`
- Test: `backend/src/test/java/vn/tsolve/identity/{service/impl/UserStatusUpdateServiceImplTest,controller/UserDetailControllerTest,UserStatusIT,mock/MockSignedInCallerIT}.java`
**Dependencies:** Task 34 (PR #170, on main).
**PR / Jira:** branch `feat/KAN-109-identity-account-status-backend` from main; Jira KAN-109.
**Estimated size:** medium (3 new, 4 modified production files); about 25 tests
**Verification:** Tests name AC-006.9 to AC-006.19; `sdd.ts trace identity STORY-006`; `cd backend && mvn verify`; `generate:api` no diff.

## Task 36: Scope checks — KAN-118

**Story:** STORY-011
**Feature:** scope-checks
**Decisions owned:** KAN-118 Q1–Q4 (Dương, 10/11: all recommendations)
**Acceptance criteria:** AC-011.1, AC-011.2, AC-011.3, AC-011.4, AC-011.5, AC-011.6, AC-011.7, AC-011.8, AC-011.9, AC-011.10, AC-011.11
**Description:** Design "Scope checks — KAN-118, Task 36". The `ScopeAccessService` port with its JDBC reads and `ScopeAccessDeniedException` (403 MSG08). Not in scope: migrating `ticket`/`review`/`triage`/`search` ports, Space permissions (`wiki`), `@PreAuthorize` use, schema or API changes.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/{service/ScopeAccessService,service/impl/ScopeAccessServiceImpl,repository/ScopeAccessRepository,exception/ScopeAccessDeniedException}.java`
- Test: `backend/src/test/java/vn/tsolve/identity/{service/impl/ScopeAccessServiceImplTest,ScopeAccessIT}.java`
**Dependencies:** Tasks 32–35 (on main: `user_role`, `department_id`, `space`, `space_manager`, `project_membership`).
**PR / Jira:** branch `feat/KAN-118-identity-scope-checks` from main; Jira KAN-118.
**Estimated size:** small (4 production files); about 25 tests
**Verification:** Tests name AC-011.1 to AC-011.11; `sdd.ts trace identity STORY-011`; `cd backend && mvn verify`; `generate:api` no diff.

## Task 37: Jira account link lookup (for the jira-app account link page) (KAN-358)

**Story:** STORY-001
**Feature:** jira-account-link-lookup
**Acceptance criteria:** AC-001.77
**Description:** `JiraAccountLinkLookup` in `identity/service` with `Optional<LinkedAccount> find(String trackerAccountId)`
(`TSolveUser` and the link time) for the Workspace bound by `TenantScope`: the `jira_account_links` row of that
tracker account whose `app_user` is `ACTIVE`; nothing otherwise. Used by jira-app Task 19.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/service/JiraAccountLinkLookup.java`,
  `backend/src/main/java/vn/tsolve/identity/service/impl/JiraAccountLinkLookupImpl.java`,
  `backend/src/main/java/vn/tsolve/identity/dto/LinkedAccount.java`; modify
  `backend/src/main/java/vn/tsolve/identity/jiralink/JiraAccountLinkRepository.java` (a read)
- Test: `backend/src/test/java/vn/tsolve/identity/service/impl/JiraAccountLinkLookupImplTest.java`; the read in
  `JiraAccountLinkRepositoryIT`.
**Dependencies:** none (the table and the confirm exist, KAN-234)
**Estimated size:** small

## Task 38: Several Knowledge Managers per Space — backend (KAN-362)

**Story:** STORY-005, STORY-006, STORY-007
**Feature:** multi-km-per-space-backend
**Decisions owned:** KAN-362 (Dương, 17/11: cap 3, handover only for the last Active Knowledge Manager, MSG117 text)
**Acceptance criteria:** AC-005.13, AC-005.14, AC-006.14, AC-006.15, AC-007.9, AC-007.14, AC-007.16, AC-007.19
**Description:** Design "Several Knowledge Managers per Space — KAN-362". Changeset 047 (`space_manager` key
(`space_id`, `user_id`)); cap of three checked under a `space` row lock in creation and update; `soleManagedSpaces`
for handover-options, update and deactivation; recipient row insert and removal of the outgoing Account's rows.
Not in scope: the frontend and MSW (Task 39), wiki Space Settings (wiki Task 15), API contract changes.
**Files:**
- Create: `backend/src/main/resources/db/changelog/changes/047-identity-space-manager-many.sql`
- Modify: `db.changelog-master.xml`, `backend/src/main/java/vn/tsolve/identity/{repository/UserCreationRepository,repository/UserRoleUpdateRepository,service/impl/UserCreationServiceImpl,service/impl/UserRoleUpdateServiceImpl,service/impl/UserStatusUpdateServiceImpl,service/impl/HandoverChoices}.java`
- Test: `backend/src/test/java/vn/tsolve/identity/{UserCreationIT,UserRoleUpdateIT,UserStatusIT,service/impl/UserRoleUpdateServiceImplTest,service/impl/UserStatusUpdateServiceImplTest,ScopeAccessIT}.java` (existing tests of the reworded criteria updated; new cases: third manager accepted, fourth refused 409 MSG117, race for the last place, co-managed Space needs no handover, last Active manager needs one, concurrent removal of two co-managers, `canAccessSpace` true for both co-managers)
**Dependencies:** none (Tasks 33–36 are on main).
**PR / Jira:** branch `feat/KAN-362-identity-multi-km-per-space` from main; Jira KAN-362.
**Estimated size:** medium (1 new, 7 modified production files); about 15 tests
**Verification:** Tests name the criteria above; `sdd.ts trace identity`; `cd backend && mvn verify`; `generate:api` no diff.

## Task 39: Several Knowledge Managers per Space — frontend and MSW (KAN-362)

**Story:** STORY-005, STORY-006, STORY-007, STORY-009
**Feature:** multi-km-per-space-frontend
**Decisions owned:** KAN-362 (as Task 38)
**Acceptance criteria:** AC-005.6, AC-006.2, AC-006.5, AC-007.2, AC-009.1, AC-009.2
**Description:** Design "Several Knowledge Managers per Space — KAN-362", Frontend. MSW state keeps manager ids per
Space; creation and role-update handlers enforce the cap of three (MSG117); handover-options, role update and status
mocks use the sole-manager rule and remove the outgoing rows; `UserStatusActions` and `useRoleUpdateFlow` decide from
`handover-options` whether the popup opens; MSG117 catalog text. Not in scope: backend (Task 38), wiki (wiki Task 15).
**Files:**
- Modify: `frontend/src/features/users/mocks/{state,handlers,roles-handler,handover,status-handlers}.ts`, `frontend/src/features/users/components/UserStatusActions.tsx`, `frontend/src/features/users/hooks/useRoleUpdateFlow.ts`, `frontend/src/shared/messages/catalog.ts`
- Test: `frontend/src/features/users/mocks/{handlers,roles}.test.ts`, `frontend/src/features/users/pages/{UserDetailPage,UserRolesPage}.test.tsx` and the status / handover tests that cite the criteria above
**Dependencies:** none for the MSW work; the real backend from Task 38 for an end-to-end check.
**PR / Jira:** same branch and Jira issue as Task 38 (one commit per feature).
**Estimated size:** medium (8 modified files); about 15 tests
**Verification:** Tests name the criteria above; `cd frontend && npm run format:check && npm run lint && npm run typecheck && npm run test && npm run build`; `npm run generate:api` no diff.

## Task 40: Linked account ids for Jira accounts (for the project-integration role suggestions) (KAN-367)

**Story:** STORY-001
**Feature:** jira-linked-account-ids
**Acceptance criteria:** AC-001.78
**Description:** `JiraAccountLinkLookup.linkedAccountIds(Set<String> trackerAccountIds)` → `Map<String, UUID>` in the
Workspace bound by `TenantScope`, whatever the account's status; an empty set reads nothing.
**Files:** Modify `identity/service/JiraAccountLinkLookup.java`, `identity/service/impl/JiraAccountLinkLookupImpl.java`,
`identity/jiralink/JiraAccountLinkRepository.java`; tests `JiraAccountLinkLookupImplTest`, `JiraAccountLinkRepositoryIT`.
**Dependencies:** none
**Estimated size:** small

## Task 41: Hide My Solutions on My Profile — KAN-489

**Story:** STORY-003
**Feature:** my-solutions-hidden
**Description:** A switch `MY_SOLUTIONS_ENABLED = false` stops My Profile rendering the section, so neither My Solutions
request is sent. The component, hooks, mocks, contract and backend stay. To show it again, set the switch to `true`,
retire AC-003.24 in the spec and drop the switch mocks in the tests.
**Acceptance criteria:** AC-003.24
**Files:** Create `frontend/src/features/my-profile/lib/mySolutionsEnabled.ts`; modify
`frontend/src/features/my-profile/pages/MyProfilePage.tsx`, its test and the three section tests.

## Task 42: One Jira account link per Account (KAN-490)

**Story:** STORY-001
**Feature:** one-jira-link-per-account
**Acceptance criteria:** AC-001.79
**Description:** A Liquibase change on the tenant changelog deletes, for each `account_id` with several rows in
`jira_account_links`, every row but the latest `linked_at` (ties: the greatest `id`), then adds
`uq_jira_account_links_account_id UNIQUE (account_id)` and drops the now redundant index
`idx_jira_account_links_account_id`. `JiraAccountLinkRepository.upsert` first deletes the Account's link to another
tracker account, then upserts on `tracker_account_id`, both in one transaction (`JiraAccountLinkService.link` is
`@Transactional`), so a failed write keeps the earlier link and answers 500 `MSG06`.
**Files:** Create `db/changelog/changes/059-identity-jira-account-links-one-per-account.sql`; modify
`db.changelog-master.xml`, `identity/jiralink/JiraAccountLinkRepository.java`,
`identity/jiralink/JiraAccountLinkService.java`; tests `JiraAccountLinkRepositoryIT`, `JiraAccountLinkServiceTest`.
**Dependencies:** none
**Estimated size:** small

## Task 43: ProjectRoles for tracker’s ProjectResolvers — backend (KAN-539)

**Story:** STORY-015
**Feature:** jira-project-roles-port
**Acceptance criteria:** AC-015.1, AC-015.2, AC-015.3, AC-015.6, AC-015.7
**Description:** Publish the four `ProjectRoles` methods over tenant memberships, using Project public IDs, Active Accounts and Manager precedence. Bind before handling null/unknown IDs. Drop the one-Manager index with a forward changeset and prove ScopeAccessService includes both Managers. Hand the bean to WP-07 for its `ProjectResolvers` adapter and default Resolver.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/{service/ProjectRoles,service/impl/ProjectRolesImpl,repository/ProjectRolesRepository}.java`, `backend/src/main/resources/db/changelog/changes/0NN-identity-allow-many-project-managers.sql`.
- Modify: `backend/src/main/resources/db/changelog/db.changelog-master.xml`. Use `backend/src/main/java/vn/tsolve/identity/repository/ScopeAccessRepository.java` as the existing scope read path.
- Test: `backend/src/test/java/vn/tsolve/identity/ProjectRolesIT.java` (`resolvesUsingPublicProjectId_AC_015_1`, `givesActiveManagersPrecedence_AC_015_2`, `handlesNullUnknownAndUnbound_AC_015_3`, `readsWithoutWritesAuditOrIdLogs_AC_015_6`), `backend/src/test/java/vn/tsolve/identity/ScopeAccessIT.java` (`countsEachManagerOfOneProject_AC_015_7`).
**Dependencies:** Existing membership schema and ScopeAccessService. Project-integration Task 18 consumes this port.
**Verification:** `cd backend && mvn verify && mvn spotless:check`; trace STORY-015 after Task 47.

## Task 44: AccountDirectory lookup — backend (KAN-539)

**Story:** STORY-015
**Feature:** jira-account-directory
**Acceptance criteria:** AC-015.5, AC-015.6
**Description:** Expose optional lookup by Account UUID with id, email, full name and Active flag for notification and other consumers. Resolve the bound tenant before reading, include Deactivated Accounts, and reuse the existing AccountRepository.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/{service/AccountDirectory,service/impl/AccountDirectoryImpl,dto/DirectoryAccount}.java`.
- Test: `backend/src/test/java/vn/tsolve/identity/AccountDirectoryIT.java` (`returnsBoundAccountIncludingInactive_AC_015_5`, `returnsEmptyForMissingOrOtherWorkspace_AC_015_5`, `readsWithoutWritesAuditOrIdLogs_AC_015_6`).
**Dependencies:** Existing Account and TenantScope.
**Verification:** `cd backend && mvn verify && mvn spotless:check`.

## Task 45: Stored Jira mapping — backend (KAN-539)

**Story:** STORY-012
**Feature:** identity-jira-mapping
**Acceptance criteria:** AC-012.1, AC-012.4, AC-012.5, AC-012.6 (GET/PUT), AC-012.7, AC-012.8
**Description:** OpenAPI first. Implement Admin GET/PUT and the effective mapping read. Replace the three sorted tenant lists atomically after validation, audit a logical change once, and filter inactive Department rows from the effective mapping. Verify workspace isolation and a no-op save.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/{controller/JiraMappingController,service/JiraMappingService,service/impl/JiraMappingServiceImpl,repository/JiraMappingRepository,dto/JiraMappingResponse,dto/ReplaceJiraMappingRequest}.java`, `backend/src/main/resources/db/changelog/changes/0NN-identity-jira-mapping.sql`.
- Modify: `backend/src/main/resources/db/changelog/db.changelog-master.xml`, `frontend/openapi/tsolve-api.yaml`, regenerate `frontend/src/shared/api/generated/`.
- Test: `backend/src/test/java/vn/tsolve/identity/JiraMappingIT.java` (`readsSortedBoundMapping_AC_012_1`, `replacesAllListsAtomically_AC_012_4`, `rejectsInvalidShapeDuplicatesRolesOrDepartments_AC_012_5`, `auditsChangedMappingOnly_AC_012_7`, `ignoresInactiveDepartmentInEffectiveMapping_AC_012_8`), `backend/src/test/java/vn/tsolve/identity/controller/JiraMappingControllerTest.java` (`rejectsAnonymousAndNonAdminReadsAndWrites_AC_012_6`).
**Dependencies:** Existing Department refs and AuditService.
**Verification:** `cd backend && mvn verify && mvn spotless:check`; in frontend `npm run generate:api` leaves no additional generated diff.

## Task 46: Jira mapping options — backend (KAN-539)

**Story:** STORY-012
**Feature:** identity-jira-mapping-options
**Acceptance criteria:** AC-012.2, AC-012.3, AC-012.6 (options)
**Description:** OpenAPI first. Add the options GET with the identity-owned Jira reader and workspace credential adapter in [Design decisions](design.md#design-decisions). Fetch and sort all source options outside the tenant transaction using the Workspace's Jira App token. Include Active Department refs and exclude the add-on role. Return 503 MSG06 on missing token, Jira error or the 10-second Jira options deadline (AC-012.3). Cover denied requests without calling Jira.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/{service/JiraDirectoryReader,service/impl/JiraDirectoryReaderImpl,dto/JiraMappingOptionsResponse}.java`.
- Declare the credential port and DTO in identity's `service/` and `dto/`. Workspace supplies the adapter under `backend/src/main/java/vn/tsolve/workspace/service/impl/`.
- Modify: `backend/src/main/java/vn/tsolve/identity/{controller/JiraMappingController,service/JiraMappingService,service/impl/JiraMappingServiceImpl,repository/JiraMappingRepository}.java`, `frontend/openapi/tsolve-api.yaml`, regenerate `frontend/src/shared/api/generated/`.
- Test: `backend/src/test/java/vn/tsolve/identity/service/impl/JiraDirectoryReaderImplTest.java` (`paginatesAndFiltersBoundSiteOptions_AC_012_2`, `returnsUnavailableForMissingTokenErrorOrDeadline_AC_012_3`), `backend/src/test/java/vn/tsolve/identity/controller/JiraMappingControllerTest.java` (`rejectsAnonymousAndNonAdminOptionsWithoutJira_AC_012_6`), `backend/src/test/java/vn/tsolve/identity/JiraMappingIT.java` (`includesOnlyActiveDepartmentOptions_AC_012_2`).
**Dependencies:** Task 45 and the workspace credential adapter over `WorkspaceJiraServiceAccount`.
**Verification:** `cd backend && mvn verify && mvn spotless:check`; in frontend `npm run generate:api` leaves no additional generated diff.

## Task 47: Project category Department lookup — backend (KAN-539)

**Story:** STORY-015
**Feature:** jira-category-department-port
**Acceptance criteria:** AC-015.4, AC-015.6
**Description:** Add `ProjectCategoryDepartments.departmentOf` using the existing effective category mapping. Return the public UUID of the Active Department and empty for unknown or inactive mappings. WP-07 uses it for discovery.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/{service/ProjectCategoryDepartments,service/impl/ProjectCategoryDepartmentsImpl}.java`.
- Test: `backend/src/test/java/vn/tsolve/identity/ProjectCategoryDepartmentsIT.java` (`findsOnlyBoundActiveDepartment_AC_015_4`, `readsWithoutWritesAuditOrIdLogs_AC_015_6`).
**Dependencies:** Task 45.
**Verification:** `cd backend && mvn verify && mvn spotless:check`; `bun harnessclaude/hooks/sdd.ts trace identity STORY-015` from the root after Tasks 43–44 and 47.

## Task 48: Jira mapping tab — frontend (KAN-539)

**Story:** STORY-012
**Feature:** identity-jira-mapping-tab
**Acceptance criteria:** AC-012.9, AC-012.10
**Description:** Add the Admin-only Jira mapping tab in the User List area. Use generated queries and mutation for the three editors with unmapped choices and Save. Show MSG05, preserve edits on save error, and render saved values with the catalog error and Retry if options fail.
**Files:**
- Create: `frontend/src/features/users/{pages/JiraMappingPage.tsx,components/JiraMappingForm.tsx,hooks/useJiraMapping.ts,mocks/jira-mapping-handlers.ts}`.
- Modify: `frontend/src/features/users/{routes.ts,pages/UserListPage.tsx,mocks/handlers.ts}`, `frontend/src/shared/routing/paths.ts` (FE Lead review).
- Test: `frontend/src/features/users/pages/JiraMappingPage.test.tsx` (`rendersThreeSectionsAndSavesWithMSG05_AC_012_9`, `leavesStoredMappingReadOnlyAndRetries_AC_012_10`, `keepsChoicesOnSaveError_AC_012_10`), `frontend/src/app/router/guards.test.tsx` (`deniesJiraMappingWithoutAdmin_AC_012_9`).
**Dependencies:** Tasks 45–46 contracts. Feature tests can use MSW.
**Verification:** `cd frontend && npm run format:check && npm run lint && npm run typecheck && npm run test && npm run build`; `npm run generate:api` leaves no additional generated diff; `bun harnessclaude/hooks/sdd.ts trace identity STORY-012` from the root.

## Task 49: Jira source and Account response fields — backend (KAN-539)

**Story:** STORY-014, STORY-001, STORY-005
**Feature:** jira-account-source
**Acceptance criteria:** AC-014.1, AC-001.16, AC-005.9, AC-005.12
**Description:** Add Account source, deactivation reason and Department-conflict state. Backfill pre-sync Accounts as T_SOLVE and mark existing locally Deactivated Accounts ADMIN. Expose the four required fields via the existing list/detail projections and OpenAPI. Hand-over state starts false and uses Task 52's stored hand-overs once available. Keep fallback creation for Admin/Knowledge Manager and optional Active Department. Apply the source check in the sign-in database update so it cannot overwrite a Jira name during takeover.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/account/{AccountSource,DeactivationReason}.java`, `backend/src/main/resources/db/changelog/changes/0NN-identity-account-jira-source.sql`.
- Modify: `backend/src/main/java/vn/tsolve/identity/{account/Account,account/AccountRepository,account/AccountSignInService,dto/UserAccountResponse,dto/UserDetailResponse,repository/UserListRepository,repository/UserDetailRepository,service/impl/UserCreationServiceImpl}.java`, `backend/src/main/resources/db/changelog/db.changelog-master.xml`, `frontend/openapi/tsolve-api.yaml`, and required-field fixtures in `frontend/src/features/users/mocks/{data,handlers}.ts`. Regenerate `frontend/src/shared/api/generated/`.
- Test: `backend/src/test/java/vn/tsolve/identity/{UserListIT,UserDetailIT,UserCreationIT}.java` (`exposesJiraStateInList_AC_014_1`, `exposesJiraStateInDetail_AC_014_1`, `keepsManualCreationAndOptionalDepartment_AC_005_9`, `refusesManualDerivedRoles_AC_005_12`), `backend/src/test/java/vn/tsolve/identity/account/AccountRepositoryIT.java` (`recordsSignInWithoutOverwritingJiraName_AC_001_16`).
**Dependencies:** Existing creation and sign-in paths. Task 52 adds the open-hand-over read.
**Verification:** `cd backend && mvn verify && mvn spotless:check`; in frontend `npm run typecheck` and `npm run generate:api` leave the generated contract and fixtures consistent.

## Task 49a: Protect Jira-owned Account mutations — backend (KAN-539)

**Story:** STORY-013, STORY-014, STORY-006, STORY-007
**Feature:** jira-account-write-guards
**Acceptance criteria:** AC-013.16, AC-014.7 (400 contract), AC-006.14, AC-006.15, AC-007.9, AC-007.10, AC-007.13, AC-007.17, AC-007.19
**Description:** Guard the existing role/status PUTs. Preserve derived roles and the JIRA Department; retain manual roles, Department for T_SOLVE and Space changes. Reject activating REMOVED_FROM_JIRA after validating the request. Use shared membership locking for the sole-Active-Manager check and return MSG_NEW_IDENTITY_2 with sorted Jira keys. Remove legacy manual Project handover writes; the options endpoint returns protected Projects with empty recipient lists. Preserve memberships on Admin deactivation and record reason ADMIN.
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/identity/{service/impl/UserRoleUpdateServiceImpl,service/impl/UserStatusUpdateServiceImpl,repository/UserRoleUpdateRepository,repository/UserDetailRepository}.java`.
- Test: `backend/src/test/java/vn/tsolve/identity/{UserStatusIT,UserDetailIT,UserRoleUpdateIT}.java` (`rejectsJiraRemovalActivationAfterShapeValidation_AC_013_16`, `locksAndBlocksOnlyActiveManager_AC_006_14`, `keepsMembershipOnAdminDeactivation_AC_006_15`, `listsProtectedProjectsWithoutRecipients_AC_007_9`, `updatesOnlyManualFields_AC_007_10`, `rejectsJiraFieldEditWithMSG01_AC_007_13_AC_014_7`, `rejectsProjectHandoverInput_AC_007_17`, `updatesSpacesWithoutChangingMembership_AC_007_19`).
**Dependencies:** Tasks 43 and 49. Task 51 uses the same locks.
**Verification:** `cd backend && mvn verify && mvn spotless:check`.

## Task 50: Read and classify the Jira user snapshot — backend (KAN-539)

**Story:** STORY-013
**Feature:** jira-user-sync-snapshot
**Acceptance criteria:** AC-013.3, AC-013.4, AC-013.18 (read side), AC-013.21 (read side)
**Description:** Read the opening effective mapping and Active Project references, then fetch all Jira user pages and mapped group/role actors with the Workspace Jira token, expanding group actors. Classify users and report NOT_A_PERSON, INACTIVE, EMAIL_HIDDEN and OUTSIDE_DOMAIN. Return an all-or-nothing typed snapshot to reconciliation. Share a 10-second budget across up to three attempts per read and pass the final failure's HTTP status when present. Fail immediately when the token is missing (AC-013.18 and [Design decisions](design.md#design-decisions)).
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/{service/JiraUserSnapshotReader,service/impl/JiraUserSnapshotReaderImpl,dto/JiraUserSnapshot}.java`.
- Modify: `backend/src/main/java/vn/tsolve/identity/{service/JiraDirectoryReader,service/impl/JiraDirectoryReaderImpl}.java`. Declare the Active Project read port and DTO under identity's `service/` and `dto/`. WP-07 supplies the read-only adapter under `backend/src/main/java/vn/tsolve/project/service/impl/`.
- Test: `backend/src/test/java/vn/tsolve/identity/service/impl/JiraUserSnapshotReaderImplTest.java` (`readsAllPagesAndExpandsGroupActorsForActiveProjects_AC_013_3`, `listsFourSkipReasonsAndMatchesDomainIgnoringCase_AC_013_4`, `failsWholeReadAfterRetryBudget_AC_013_18`, `usesOnlyTheBoundJiraCredentials_AC_013_21`).
**Dependencies:** Tasks 45–46, WP-07 Active Project adapter and approved Jira scopes.
**Verification:** `cd backend && mvn verify && mvn spotless:check`. Exercise three failed attempts sharing one deadline, a late success within that deadline, and missing credentials without an HTTP call.

## Task 51: Reconcile Accounts and Project memberships — backend (KAN-539)

**Story:** STORY-013, STORY-014, STORY-001
**Feature:** jira-user-sync-reconcile
**Acceptance criteria:** AC-013.5, AC-013.6, AC-013.7, AC-013.8, AC-013.9, AC-013.10, AC-013.11, AC-013.12, AC-013.15, AC-013.17, AC-013.20, AC-013.21, AC-013.25, AC-014.5 (takeover), AC-001.79
**Description:** Apply the full snapshot in one tenant transaction. Reuse the email claim/release and one-link semantics, persist takeover, Department conflict, membership and derived roles, and handle removal/reappearance. Preserve the last Active Admin. Record `LAST_ADMIN_REMOVED_FROM_JIRA` in the run result and in one audit event for that Admin with actor “Jira sync”, including when the warning is the only outcome (AC-013.12). Lock Admins and memberships consistently with Task 49a. Return Account counts, skips and warnings to the run coordinator. Emit one change audit per created or changed Account, including the warning in that event if the Admin's Account also changes (AC-013.20).
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/{service/JiraUserReconciler,service/impl/JiraUserReconcilerImpl,repository/JiraUserSyncRepository}.java`.
- Reuse: `backend/src/main/java/vn/tsolve/identity/{service/WorkspaceEmailRegistry,jiralink/JiraAccountLinkRepository,repository/UserRoleUpdateRepository}.java`.
- Test: `backend/src/test/java/vn/tsolve/identity/JiraUserReconciliationIT.java` (`claimsBeforeCreateAndSkipsRefusal_AC_013_5`, `takesOverManualAccountAndReplacesLink_AC_013_6_AC_014_5_AC_001_79`, `setsClearsAndFlagsDepartment_AC_013_7`, `replacesActiveProjectMembershipsWithManagerPriority_AC_013_8`, `keepsMembershipWithoutRoleMappings_AC_013_9`, `derivesProjectRolesAndKeepsManualRoles_AC_013_10`, `locksRemovedUserOut_AC_013_11`, `preservesThenDeactivatesLastAdmin_AC_013_12`, `auditsWarningOnlyLastAdminRunOnce_AC_013_12`, `reactivatesOnlyJiraRemovals_AC_013_15`, `preservesUnmatchedManualAccount_AC_013_17`, `auditsChangedAccountsOnceAndSkipsNoOps_AC_013_20`, `rollsBackTenantWritesAndCompensatesNewClaims_AC_013_21`).
- Test AC-013.25 in `JiraUserReconciliationIT.java` with `skipsAllCaseInsensitiveEmailDuplicatesAndPreservesLinks_AC_013_25` and `skipsJiraUserLinkedToAccountUnmatchedByEmail_AC_013_25`.

**Conflict handling:** Before email claims, Account writes or relinking, skip every Jira user in either conflict case from AC-013.25, preserve the existing links and return `IDENTITY_CONFLICT` for each skipped user.
**Dependencies:** Tasks 42, 43, 49a, 50 and production WorkspaceEmailRegistry. Task 54 enables the runner after Tasks 52–53.
**Verification:** `cd backend && mvn verify && mvn spotless:check`. Exercise tenant rollback, parallel Admin deactivation and existing session/sign-in invalidation. With a warning as the only outcome, assert that the Admin remains Active, zero Accounts change and both the run result and the sole audit event carry the warning. Assert that the audit actor is “Jira sync”.

## Task 52: Open and complete Space hand-overs from sync — backend (KAN-539)

**Story:** STORY-013, STORY-014
**Feature:** jira-removal-space-handover
**Acceptance criteria:** AC-013.13, AC-013.14 (backend), AC-014.1 (handoverOpen)
**Description:** Persist the unresolved Space set during reconciliation under the existing Space locks. Return open state and eligible recipients from the existing detail and options APIs. Apply the existing status route even when the Account is already DEACTIVATED and hand-over is open. Revalidate AC-006.14–.17 and close only once no Space is unresolved.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/repository/AccountHandoverRepository.java`, `backend/src/main/resources/db/changelog/changes/0NN-identity-account-handover.sql`.
- Modify: `backend/src/main/java/vn/tsolve/identity/{service/impl/JiraUserReconcilerImpl,service/impl/UserStatusUpdateServiceImpl,repository/UserDetailRepository,repository/UserListRepository}.java`, `backend/src/main/resources/db/changelog/db.changelog-master.xml`.
- Test: `backend/src/test/java/vn/tsolve/identity/JiraUserReconciliationIT.java` (`opensOnlyOrphanedSpacesAndClosesWhenCovered_AC_013_13`), `backend/src/test/java/vn/tsolve/identity/UserStatusIT.java` (`completesOpenHandoverForDeactivatedAccount_AC_013_14`, `refusesStaleRecipientAndKeepsHandoverOpen_AC_013_14`), `backend/src/test/java/vn/tsolve/identity/UserDetailIT.java` (`returnsStoredHandoverFlag_AC_014_1`).
**Dependencies:** Tasks 49a and 51.
**Verification:** `cd backend && mvn verify && mvn spotless:check`.

## Task 53: Project Manager hand-over and notification — backend (KAN-539)

**Story:** STORY-016
**Feature:** jira-project-manager-handover
**Acceptance criteria:** AC-016.1, AC-016.2, AC-016.3, AC-016.4, AC-016.5, AC-016.6
**Description:** Stage removed Managers with pending Project hand-overs inside reconciliation. After commit, publish `ProjectHandedOver`. The notification-owned synchronous listener invokes `NotificationService.notify` with both sides, PROJECT_HANDED_OVER, the Project target, the name/email text and the origin event key. Wait for recipients if none remain. Replay a failed event/call with the same key and recipients at the next run. Review access follows `ProjectRoles` and WP-13 consumes the event for Knowledge gaps.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/{dto/ProjectHandedOver,service/ProjectHandoverService,service/impl/ProjectHandoverServiceImpl,repository/ProjectHandoverRepository}.java`, `backend/src/main/resources/db/changelog/changes/0NN-identity-project-handover-pending.sql`.
- Modify: `backend/src/main/java/vn/tsolve/identity/service/impl/JiraUserReconcilerImpl.java`, `backend/src/main/resources/db/changelog/db.changelog-master.xml`. WP-14 owns the synchronous listener under `backend/src/main/java/vn/tsolve/notification/service/impl/`.
- Test: `backend/src/test/java/vn/tsolve/identity/ProjectHandoverIT.java` (`publishesOnlyAfterCommitAndPrefersNewManagers_AC_016_1`, `notifiesBothSidesWithTargetTextAndOriginKey_AC_016_2`, `releasesPendingWhenManagersReturn_AC_016_3`, `retriesListenerAndNotifyFailuresWithoutUndoOrDuplicate_AC_016_4`, `ignoresAddOnlyChanges_AC_016_5`, `followsNewManagersWithoutMovingReviewRows_AC_016_6`).
**Dependencies:** Tasks 43–44 and 51. WP-14's notification listener and WP-13's event consumer for end-to-end replay verification.
**Verification:** `cd backend && mvn verify && mvn spotless:check`; `bun harnessclaude/hooks/sdd.ts trace identity STORY-016` from the root.

## Task 54: Schedule, queue and report Jira sync runs — backend (KAN-539)

**Story:** STORY-013
**Feature:** jira-user-sync-runner
**Acceptance criteria:** AC-013.1, AC-013.2, AC-013.12 (run result), AC-013.18, AC-013.19 (backend), AC-013.21, AC-013.22, AC-013.25 (run result)
**Description:** OpenAPI first. Register the recurrence through worker's recurring dispatcher/tenant handler pattern. Use the same per-Workspace queue reservation for recurrence and Admin POST. Reconcile only after the complete Jira read, finalize run success with the data changes, and record FAILED independently with a nullable Jira HTTP status. Persist the last-Admin warning in the successful run result even when zero Accounts change, with the sole warning audit event written by Task 51. Store latest result and history required by the gauges. Keep the last started run visible during queueing and return the empty response from [Design decisions](design.md#design-decisions) before the first start. Verify recovery across JobRunr enqueue or worker interruptions.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/{config/JiraSyncProperties,controller/JiraSyncController,service/JiraSyncService,service/impl/JiraSyncServiceImpl,service/impl/JiraSyncRegistration,service/impl/JiraSyncJobHandler,repository/JiraSyncRunRepository,dto/JiraSyncRunResponse}.java`, `backend/src/main/resources/db/changelog/changes/0NN-identity-jira-sync-run.sql`.
- Modify: `backend/src/main/resources/application.yml`, `backend/src/main/resources/db/changelog/db.changelog-master.xml`, `.env.example`, `frontend/openapi/tsolve-api.yaml`, regenerate `frontend/src/shared/api/generated/`.
- Test: `backend/src/test/java/vn/tsolve/identity/JiraSyncRunIT.java` (`registersDefaultAndMinimumIntervalForActiveTenants_AC_013_1`, `coalescesConcurrentManualAndRecurringEnqueues_AC_013_1_AC_013_2`, `recoversInterruptedReservations_AC_013_2`, `recordsFailedReadWithoutPartialWritesAndRestartsFromBeginning_AC_013_18`, `returnsLatestRunWithCountsSkipsAndWarnings_AC_013_19`, `isolatesTokenRunAndDatabaseByWorkspace_AC_013_21`), `backend/src/test/java/vn/tsolve/identity/controller/JiraSyncControllerTest.java` (`rejectsAnonymousAndNonAdminWithoutQueueOrResult_AC_013_22`).
- Test AC-013.25 in `JiraSyncRunIT.java` with `returnsIdentityConflictForEverySkippedUser_AC_013_19_AC_013_25`.

**Conflict reporting:** Add `IDENTITY_CONFLICT` to the OpenAPI `skipped.reason` enum and persist and return it for each conflicting Jira user in the run result.
**Dependencies:** Tasks 50–53 and worker's JobRunr tenant wiring.
**Verification:** `cd backend && mvn verify && mvn spotless:check`. Assert the empty response before the first start, the previous result while queued, and the transition to RUNNING on claim. Assert that a warning-only run returns SUCCEEDED with zero Account changes and `LAST_ADMIN_REMOVED_FROM_JIRA`, and that its single “Jira sync” audit event carries the same warning. Assert FAILED with an HTTP code on Jira rejection and null when there is no HTTP response. In frontend, `npm run generate:api` leaves no additional generated diff.

## Task 55: Last run and Sync now on the mapping tab — frontend (KAN-539)

**Story:** STORY-013
**Feature:** jira-user-sync-tab-status
**Acceptance criteria:** AC-013.2 (button), AC-013.19 (frontend)
**Description:** Render the last started run, counts, skipped items and warnings. Use null status for the pre-run display and keep the previous result visible while an accepted run is queued. Add Sync now and refresh the status after 202. Use generated hooks and extend feature MSW to exercise pre-run, queued, running, successful and failed states. Preserve mapping edits when the status query fails or refreshes.
**Files:**
- Create: `frontend/src/features/users/{components/JiraSyncPanel.tsx,hooks/useJiraSync.ts,mocks/jira-sync-handlers.ts}`.
- Modify: `frontend/src/features/users/{pages/JiraMappingPage.tsx,mocks/handlers.ts}`.
- Test: `frontend/src/features/users/pages/JiraMappingPage.test.tsx` (`queuesSyncNowAndRefreshesStatus_AC_013_2`, `showsLatestRunCountsSkipsWarningsAndErrors_AC_013_19`).
**Dependencies:** Task 48 and Task 54 contract.
**Verification:** `cd frontend && npm run format:check && npm run lint && npm run typecheck && npm run test && npm run build`; `npm run generate:api` leaves no additional generated diff.

## Task 56: Read-only Jira Account fields — frontend (KAN-539)

**Story:** STORY-014, STORY-005
**Feature:** jira-account-user-ui
**Acceptance criteria:** AC-014.2, AC-014.3, AC-014.4, AC-014.5, AC-014.7, AC-005.4, AC-005.5
**Description:** Show From Jira fields, marks, and Added by hand. Keep Add user and allow only manual roles on create/edit and Department editing for T_SOLVE. Keep unsaved form state after a 400 MSG01. Mirror both sources in MSW and verify a refresh after Jira takeover. Role updates use Space-only hand-over choices.
**Files:**
- Modify: `frontend/src/features/users/{pages/UserListPage.tsx,components/CreateUserForm.tsx,components/UserAccountDetail.tsx,components/UserRolesForm.tsx,hooks/useRoleUpdateFlow.ts,mocks/data.ts,mocks/handlers.ts,mocks/roles-handler.ts}`.
- Test: `frontend/src/features/users/pages/{UserDetailPage,UserListPage,UserRolesPage}.test.tsx` (`showsReadOnlyJiraFieldsAndEditableManualFields_AC_014_2`, `showsConflictHandOverAndRemovalMarks_AC_014_3`, `keepsAddUserAndLabelsManualAccounts_AC_014_4`, `showsReadOnlyFieldsAfterTakeover_AC_014_5`, `keepsDraftAfterServerRefusesJiraEdit_AC_014_7`, `restrictsCreationToManualRolesAndOptionalDepartment_AC_005_4_AC_005_5`).
**Dependencies:** Tasks 49 and 49a. Exercise a real sync takeover with Task 54.
**Verification:** `cd frontend && npm run format:check && npm run lint && npm run typecheck && npm run test && npm run build`; `npm run generate:api` leaves no additional generated diff.

## Task 56a: Jira removal status and Space hand-over actions — frontend (KAN-539)

**Story:** STORY-014, STORY-013, STORY-006
**Feature:** jira-account-status-ui
**Acceptance criteria:** AC-014.6, AC-013.14 (frontend), AC-006.6
**Description:** Disable Activate for REMOVED_FROM_JIRA with its catalog message. Explain the protected-Project refusal before offering any hand-over. Let Admins complete an open Space hand-over from User Detail through the existing popup and status mutation; mirror the refused and completed cases in MSW.
**Files:**
- Modify: `frontend/src/features/users/{components/UserAccountDetail.tsx,components/UserStatusActions.tsx,mocks/status-handlers.ts,mocks/handover.ts}`, `frontend/src/shared/messages/catalog.ts` (MSG_NEW_IDENTITY_1/2, FE Lead review).
- Test: `frontend/src/features/users/pages/UserStatusPage.test.tsx` (`disablesActivationWithCatalogMessage_AC_014_6`, `completesOpenSpaceHandOver_AC_013_14`, `explainsSoleManagerRefusalBeforeHandOver_AC_006_6`).
**Dependencies:** Tasks 49a, 52 and 56.
**Verification:** `cd frontend && npm run format:check && npm run lint && npm run typecheck && npm run test && npm run build`; `npm run generate:api` leaves no additional generated diff; `bun harnessclaude/hooks/sdd.ts trace identity STORY-014` from the root.

## Task 57: First Admin sign-in lookup — backend (KAN-529)

**Story:** STORY-010
**Feature:** first-admin-has-signed-in
**Acceptance criteria:** AC-010.9, AC-010.10
**Description:** Implement platform's `FirstAdminCreator.hasSignedIn` with exact binding and Account checks. Read first sign-in time independently of Workspace/Account status, throw for missing binding, mismatched binding or unknown Account, and leave state and logs free of side effects and email.
**Files:**
- Modify: platform-owned port `backend/src/main/java/vn/tsolve/platform/service/FirstAdminCreator.java` and Task 14's `backend/src/main/java/vn/tsolve/identity/account/AccountFirstAdminCreator.java`. Reuse `backend/src/main/java/vn/tsolve/identity/account/AccountRepository.java`.
- Test: `backend/src/test/java/vn/tsolve/identity/account/AccountFirstAdminCreatorIT.java` (`checksFirstSignInForAnyStatus_AC_010_9`, `throwsForUnboundMismatchOrMissingAccount_AC_010_10`).
**Dependencies:** Platform provisioning's FirstAdminCreator contract and identity Task 14 adapter. The port/adapter are absent on this branch.
**Verification:** `cd backend && mvn verify && mvn spotless:check`; `bun harnessclaude/hooks/sdd.ts trace identity STORY-010` from the root.

## Task 58: Active users in the last 24 hours — backend (KAN-529)

**Story:** STORY-001
**Feature:** active-users-24h-gauge
**Acceptance criteria:** AC-001.81, AC-001.82
**Description:** Add a bound Account count reader and wire the gauge into the platform catalog refresh and TenantMetrics tag conventions. Check the rolling 24-hour cutoff, true zero, site-only labels, removal of a failed site's series, and a good reading on its next refresh.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/{service/AccountActivityReader,service/impl/AccountActivityReaderImpl}.java`.
- Modify: `backend/src/main/java/vn/tsolve/identity/account/AccountRepository.java`, `backend/src/main/java/vn/tsolve/platform/metrics/WorkspaceGaugeCollector.java` (platform ownership).
- Test: `backend/src/test/java/vn/tsolve/identity/account/AccountRepositoryIT.java` (`countsOnlyLastSignInsInRollingWindow_AC_001_81`), `backend/src/test/java/vn/tsolve/identity/metrics/IdentityWorkspaceGaugesTest.java` (`publishesActiveUsersForEveryCatalogWorkspace_AC_001_81`, `removesOnlyFailedSiteGaugeWithoutPii_AC_001_82`, exercising the platform collector through its public refresh).
**Dependencies:** Platform metric refresh/binding and the existing sign-in timestamps.
**Verification:** `cd backend && mvn verify && mvn spotless:check`; inspect `/actuator/prometheus` for `tsolve_active_users_24h{workspace}`.

## Task 59: Jira user sync outcome gauges — backend (KAN-529)

**Story:** STORY-013
**Feature:** jira-user-sync-gauges
**Acceptance criteria:** AC-013.23, AC-013.24
**Description:** Read the latest end time for each terminal outcome from tenant run history and publish both labelled series on the platform refresh cadence. Skip a missing outcome. Drop the failing Workspace's sync series and log its site name when its read fails. Use a read-only identity port for the platform collector.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/{service/JiraSyncOutcomeReader,service/impl/JiraSyncOutcomeReaderImpl}.java`.
- Modify: `backend/src/main/java/vn/tsolve/identity/repository/JiraSyncRunRepository.java`, `backend/src/main/java/vn/tsolve/platform/metrics/WorkspaceGaugeCollector.java` (platform ownership).
- Test: `backend/src/test/java/vn/tsolve/identity/JiraSyncRunIT.java` (`readsLatestSuccessAndFailureSeparately_AC_013_23`), `backend/src/test/java/vn/tsolve/identity/metrics/IdentityWorkspaceGaugesTest.java` (`omitsMissingOutcomesAndPublishesUnixSeconds_AC_013_23`, `dropsOnlyFailingWorkspaceSyncSeries_AC_013_24`).
**Dependencies:** Tasks 54 and 58, platform Task 34 metrics handoff.
**Verification:** `cd backend && mvn verify && mvn spotless:check`; inspect both series in `/actuator/prometheus`; `bun harnessclaude/hooks/sdd.ts trace identity STORY-013` from the root after Tasks 52, 54–55, 56a and 59.

## Task 60: Grafana client in tsolve-ops — backend/infra review (KAN-529)

**Story:** STORY-001
**Feature:** ops-grafana-client
**Acceptance criteria:** AC-001.80
**Description:** Review the platform Task 33 realm change and add identity-side regression coverage. Verify the confidential grafana client uses only standard flow, requires S256, accepts exactly `https://grafana.<base>/login/generic_oauth` for the deployed realm, emits both email claims and uses the Ops second factor for every user. Coordinate secret injection and a staging SSO smoke test with platform.
**Files:**
- Review platform-owned `infra/keycloak/staging/realm-tsolve-ops.json` and any corresponding local realm fixture at `infra/keycloak/realm-tsolve-ops.json`.
- Test: `backend/src/test/java/vn/tsolve/identity/signin/OpsRealmImportIT.java` (`importsConfidentialGrafanaClientWithExactRedirectAndPkce_AC_001_80`, `requiresOpsMfaAndEmitsVerifiedEmailClaims_AC_001_80`); reuse its shared Keycloak stack.
**Dependencies:** Platform Task 33 owns the realm configuration and Grafana integration.
**Verification:** `cd backend && mvn verify && mvn spotless:check`; verify Task 33's Grafana SSO smoke test with the deployed realm and `bun harnessclaude/hooks/sdd.ts trace identity STORY-001` from the root after Tasks 58 and 60.

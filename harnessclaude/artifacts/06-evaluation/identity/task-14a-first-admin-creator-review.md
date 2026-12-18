---
module: identity
feature: first-admin-creator
task: 14a
verdict: pass
attempt: 2
date: 2026-12-16
reviewer: tsolve-code-reviewer (Opus, high)
iteration: 1
---

# Review: identity — Task 14a: first-admin-creator (`AccountFirstAdminCreator.createFirstAdmin`, PR #577)

## Summary
Scope: `origin/main...feat/KAN-247-identity-first-admin` (code commits 384b49c6, 0948f717; PR head cd3d450d; local
fc637e18 adds only `progress.json` / `events.jsonl`). The transaction, the tenant check, the PII handling, the lack of
credentials and `claimEmail`, and the unchanged `hasSignedIn` all match the spec and are tested. One gap blocks the
merge: the email check accepts addresses that platform AC-013.4 and identity's own `UserCreationServiceImpl` reject
(spaces, no dot in the domain). So AC-010.4 is only partly met, and decision Q5 ("platform AC-013.4 style check") is
not followed. The reason given in the `shortcut:` comment ("a module boundary apart") is wrong, because the same
pattern is already in the identity module. Changes needed. The fix is small.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | fail | AC-010.1, .2, .3, .5, .6, .7, .8 PASS. AC-010.4 partial: `"a b@x.io"` and `"lan@company"` are accepted and stored |
| Completeness | pass | Every AC-010.1–.8 has a test that names it. Nothing EXTRA. `hasSignedIn` (AC-010.9/.10) is not changed by the diff |
| Correctness | pass | Unit and ops tests pass when re-run (12/12). CI on PR #577 is green for unit, it-other-a/b and it-keycloak-a/b |
| Integration | pass | It implements `platform.service.FirstAdminCreator`, which is the designed direction (identity → platform port). It returns only the UUID. Only the tests import `platform.config` |

### Stage 1 — spec compliance
| AC | Status | Evidence |
|----|--------|----------|
| AC-010.1 | PASS | `AccountFirstAdminCreator.java:39,48-50`. Unit `savesAnActiveAccountWithTheAdminRole_AC_010_1`. IT `createsTheAccountAndAdminRoleInTheBoundDatabaseOnly_AC_010_1` checks the row in tenant_a (lower-case, ACTIVE, `""`, no sign-in, no sub), the ADMIN role row, the sign-in lookup, and that tenant_b has nothing |
| AC-010.2 | PASS | `@Transactional` at `:32`. `saveAndFlush` and the JdbcTemplate insert share the `TenantAwareJpaTransactionManager` transaction. The IT trigger test (`leavesNeitherAccountNorRoleWhenTheRoleRowFails_AC_010_2`) would fail without `@Transactional`, because the flushed account would remain |
| AC-010.3 | PASS | `:34-36` runs before any repository call. The unit tests use `verifyNoInteractions` for unbound and other-Workspace. The IT checks both cases against both databases and expects exactly `IllegalStateException` (Q3) |
| AC-010.4 | PARTIAL | `:39-43` checks only for one `@` and that it is not first or last. See Issue 1 |
| AC-010.5 | PASS | `:44-46`. The DB check `ck_app_user_email_lower` keeps stored emails lower-case, so the exact `findByEmail(lower)` lookup is correct. The IT snapshots `app_user` and `user_role` before and after |
| AC-010.6 | PASS | The class has no `WorkspaceCatalog` dependency. IT `verify(catalog, never()).claimEmail` at `AccountFirstAdminCreatorIT.java:213` (Q4). The test can never fail, which Q4 accepted |
| AC-010.7 | PASS | No logger in the class. The exception message and params carry no address. The IT counts the rows of every table, so nothing else is written, checks `keycloak_sub` is null, and captures the output |
| AC-010.8 | PASS (pinning, Q6) | `AccountFirstAdminCreatorOpsProfileTest`: `ops` profile plus `ProvisioningPortsCheck` start with this bean |

## Traceability
```
✓ AC-010.1  AccountFirstAdminCreatorTest.java, AccountFirstAdminCreatorIT.java
✓ AC-010.2  AccountFirstAdminCreatorIT.java
✓ AC-010.3  AccountFirstAdminCreatorTest.java, AccountFirstAdminCreatorIT.java
✓ AC-010.4  AccountFirstAdminCreatorTest.java
✓ AC-010.5  AccountFirstAdminCreatorTest.java, AccountFirstAdminCreatorIT.java
✓ AC-010.6  AccountFirstAdminCreatorIT.java
✓ AC-010.7  AccountFirstAdminCreatorIT.java
✓ AC-010.8  WorkspaceSiteServiceImplTest.java, AccountFirstAdminCreatorOpsProfileTest.java
```

## Issues

Critical: none.

1. **Major — AC-010.4 / decision Q5.** `backend/src/main/java/vn/tsolve/identity/account/AccountFirstAdminCreator.java:37-43`.
   The shape check accepts `"a b@x.io"` (whitespace inside), `"lan@company"` (no dot in the domain), and
   `"a@.x"`. All of them are stored as the Admin's email. Platform AC-013.4 (`WorkspaceRules.java:18`) uses
   `[^\s@]+@[^\s@]+\.[^\s@]+`, and the identity module already has the same pattern at
   `UserCreationServiceImpl.java:36`. Reusing that pattern crosses no module boundary, so the `shortcut:` comment's
   reason does not hold.
   Fix: match `^[^\s@]+@[^\s@]+\.[^\s@]+$` (the same pattern, or a small shared identity-local constant) and keep the
   254 cap. Remove or reword the `shortcut:` comment.
2. **Minor — AC-010.4 test.** `backend/src/test/java/vn/tsolve/identity/account/AccountFirstAdminCreatorTest.java:100-102`.
   `invalidEmails()` has no case with inner whitespace and no case without a dot in the domain, so Issue 1 goes
   undetected. Fix: add `"lan tran@company.example"`, `"lan@company"`, and `"a@b@c.io"` (more than one `@`).
3. **Minor — AC-010.5 / AC-010.7 (design risk rows 97, 98).** `AccountFirstAdminCreator.java:44-48`. The code checks
   for a duplicate and then saves. If a concurrent insert with the same email gets in between, `uq_app_user_email`
   raises a `DataIntegrityViolationException`, not a `BusinessRuleException`. The PostgreSQL detail of that exception
   (`Key (email)=(…)`) contains the address. Platform's `workspace_email` claim (row 98) makes this unreachable in
   practice, so this does not block the merge. Optional fix: catch `DataIntegrityViolationException` on
   `saveAndFlush` and rethrow `BusinessRuleException("MSG11", Map.of(), "email")` without the cause message.
4. **Minor — choices to judge.** MSG03 and MSG11 match `UserCreationServiceImpl` and are acceptable. `@MockBean
   WorkspaceCatalog` and `TSOLVE_SITE_ORIGIN_TEMPLATE` in the IT are acceptable on Boot 3.3.5. `@MockBean` is
   deprecated from Boot 3.4 (`@MockitoBean`), so this needs a note for the Boot upgrade. Nothing to fix now.

## Security Review — identity / first-admin-creator — 2026-12-16
| Category | Critical | High | Medium | Low |
|----------|----------|------|--------|-----|
| Secrets | 0 | 0 | 0 | 0 |
| Dependencies | 0 | 0 | 0 | 0 |
| Code | 0 | 0 | 1 | 1 |
| STRIDE | 0 | 0 | 0 | 0 |

- Secrets: none. The IT's `TSOLVE_SIGNING_KEY` and `GOOGLE_CLIENT_SECRET` are fixed test values that already existed in this IT. gitleaks on the PR is green.
- Dependencies: no change.
- Tampering: Medium = Issue 1 (weak input validation, with platform AC-013.4 in front of it). The INSERT is parameterised.
- Elevation of privilege: the tenant check runs first and is exact (`equals` on the bound id). It is a direct call, not an HTTP endpoint, so there is no IDOR route.
- Information disclosure / Repudiation: no logs, no address in messages or params. Low = the race path in Issue 3.
- Spoofing: no credential is created. Sign-in stays Google-only (AC-010.7).

## Test Report
See `task-14a-first-admin-creator-test-report.md`. Re-run by the reviewer:
`mvn -q -Dtest='AccountFirstAdminCreatorTest,AccountFirstAdminCreatorOpsProfileTest' test` exited 0. Surefire shows
11/11 and 1/1 passing at 10:49. The IT was not re-run locally: `gh pr checks 577` is green on the same code (PR head
cd3d450d; local fc637e18 changes only harness files).

## Proposed status (attempt 1)
`sdd.ts feature identity first-admin-creator fixing` (attempt 1 failed). The reviewer did not apply it. The card did not ask for a status change.

## Attempt 2 — verdict: pass — 2026-12-16
Attempt 1 above stays as history (verdict fail). Re-check after the review fixes in commits fc637e18, d58b711c, 3afe3b6a and 1a84b03c on `feat/KAN-247-identity-first-admin` (PR #577). Decision by Hiếu, 2026-12-16: ready to merge.

| Finding | Result |
|---------|--------|
| Major: email check accepted spaces and a domain without a dot (AC-010.4) | Closed. Pattern `^[^\s@]+@[^\s@]+\.[^\s@]+$` and a 254-character cap, MSG03 on `email`. The wrong `shortcut:` comment is removed. |
| Minor 1: invalid-email tests | Closed. `"lan tran@company.example"`, `"lan@company"` and `"a@b@c.io"` added to the invalid list. |
| Minor 2: `DataIntegrityViolationException` leaked detail | Closed. Becomes `BusinessRuleException` MSG11 on `email` with no cause; no email or PostgreSQL detail; `roles.insert` is not called. |
| Minor 3: `@MockBean` to `@MockitoBean` at the Boot 3.4 upgrade | Accepted, no change. Note for the upgrade. |

Open: 0 Critical, 0 Major, 0 Minor. The feature `first-admin-creator` stays in its current status until the PR merges.

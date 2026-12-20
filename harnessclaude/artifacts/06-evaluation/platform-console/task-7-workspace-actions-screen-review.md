---
module: platform-console
feature: workspace-actions-screen
task: 7
verdict: pass
attempt: 2
date: 2026-12-21
reviewer: tsolve-code-reviewer
---

# Review: platform-console — Task 7: workspace-actions-screen (PR #631, backend 7a + 7b)

Range: `main...6f3ce74aa` (e249238d5, 170c66b62 = 7a; 7dbd6584b, 6f3ce74aa = 7b). Attempt 1 failed because the
backend half was missing; this PR adds it.

## Summary
Pass. `POST /api/v1/console/workspaces/{id}/invitation` exists in the Operator-only `Actions` controller, checks
the sign-in fact before anything is written, inserts `INVITATION_RESENT` before the platform call in one catalog
transaction, and maps refusals and failures to the accepted codes (404, 409 MSG06, 409 MSG140, 502 MSG06). The load
row's `adminSignedIn` is a real read, cached 60 s, fail closed. No CRITICAL finding. There are four informational
findings. One is a frontend mismatch the new 409 MSG06 creates, and it should be logged as a bug.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-009.1 (backend side): `WorkspaceLoadServiceImpl.java:110,113-130` reads `hasAdminSignedIn` per row (any Admin, any status, `first_sign_in_at` set: `AccountRoleRepository.java:43-50`). AC-009.2: `WorkspaceActionServiceImpl.java:109-147` audits `INVITATION_RESENT`, then calls `WorkspaceProvisioning.resendFirstAdminInvitation(site)` and returns `InvitationResent(email)` from `WorkspaceAccountReader.accountEmail`. AC-009.3: `:116-118` 409 MSG140 before any write or send; the platform's own MSG140 is passed through at `:137-139`. AC-010.1: entry has actor, target Workspace id, company, site and result `DONE`, written in the action's catalog transaction (rolled back on port failure). AC-011.5: CSRF enforced (IT edge 4). |
| Completeness | pass | Every decision in the card is implemented: 404 unknown id, 409 MSG06 no first Admin, Suspended allowed, 502 MSG06 with no email in log or message, audit before port, port left `void` and untouched. No EXTRA behaviour. |
| Correctness | pass | Reviewer runs: `WorkspaceLoadServiceImplTest` 16/16 and `InvitationResendIT` 7/7. `WorkspaceAccountReaderIT` could not start locally (no registry database on :5433, an environment problem; the old AC-007.2 test fails the same way). It is unchanged since e249238d5 and CI ran it green on 170c66b62. The developer's QA run had `WorkspaceActionIT` 12/12. The tree is clean at 6f3ce74aa (PR head = HEAD). |
| Integration | pass | Contract `resendFirstAdminInvitation` gains 404 and 502 (Bình approved); the operationId matches the controller. The DTO `{email}` matches `InvitationResent`. The identity port is used only through `WorkspaceAccountReader` (AGENTS rule 2). Frontend mismatch on the new 409 MSG06, finding 1. |

### Stage 1 — spec compliance

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-009.1 row offers Resend while no Admin signed in | PASS | `WorkspaceLoadServiceImplTest.rowsTellWhetherAnAdminSignedIn_AC_009_1`, `hidesResendWhenTheAdminReadFails_edge_3`, `readsAdminSignInOncePer60Seconds_E18`; `WorkspaceAccountReaderIT.AC_009_1_noAdminSignedIn` (no cross-tenant read); button side `ResendInvitationButton.test.tsx` (PR #580) |
| 2 | AC-009.2 queue via port, audit `INVITATION_RESENT`, show email | PASS | `InvitationResendIT` "AC-009.2 resend while no admin signed in" (port called once, one entry with all fields, row unchanged, `$.email`); `WorkspaceAccountReaderIT.AC_009_2_accountEmailOfTheFirstAdmin` |
| 3 | AC-009.3 409 MSG140, send nothing | PASS | `InvitationResendIT` "AC-009.3 refuse once an admin signed in" (port `never()`, no entry; platform backstop); `WorkspaceAccountReaderIT.AC_009_3_adminSignedIn` (a deactivated Admin still counts, Q1-A) |
| 4 | AC-010.1 entry in the action's transaction | PASS | IT "AC-010.1 audit write fails, nothing sent" (port `never()`); IT "edge 1 send failure" (entry rolled back) |
| 5 | AC-011.5 CSRF | PASS | IT "edge 4 caller not an operator" (no `csrf()` → 403, 401 anonymous, 403 Workspace user) |

The tests check what the spec asks for, and do more than name the criteria. The send-failure and read-failure tests also check
that no `@` address reaches the log.

## Traceability
```
  ✓ AC-009.1  frontend/src/features/platform-console/components/ResendInvitationButton.test.tsx, backend/src/test/java/vn/tsolve/console/service/impl/WorkspaceLoadServiceImplTest.java
  ✓ AC-009.2  frontend/src/features/platform-console/components/ResendInvitationButton.test.tsx, backend/src/test/java/vn/tsolve/console/InvitationResendIT.java
  ✓ AC-009.3  frontend/src/features/platform-console/components/ResendInvitationButton.test.tsx, backend/src/test/java/vn/tsolve/console/InvitationResendIT.java
  ! ids in tests but not in the spec: AC-013.13
trace platform-console (STORY-009): 3/3 acceptance criteria have a test
```
(`AC-013.13` is outside this PR's diff.)

## Issues

CRITICAL: none.

Informational (does not block):
1. `frontend/src/features/platform-console/components/ResendInvitationButton.tsx:12` treats every 409 as MSG140. The
   new 409 MSG06 for a Workspace with no first Admin recorded (Q5-A) therefore shows "an Admin has signed in" and
   disables the button. This needs a row in `docs/bug-log.md` (frontend, not in this PR's diff).
   Fix: `refused = resend.error?.code === 'MSG140'`, and let other 409s go to `showMessage(error.code, …)`, with a
   test named with the bug id.
2. `frontend/openapi/tsolve-api.yaml:1371` and `harnessclaude/artifacts/03-modules/platform-console/spec.md:275`:
   the 409 description names only MSG140, and the spec's Interface Contracts row still says `200 · 409 MSG140`
   without the approved 404 and 502 or the 409 MSG06.
   Fix: add "or no first Admin is recorded (MSG06)" to the 409 description, and update the spec row through Change
   Mode (no criterion changes).
3. `backend/src/main/java/vn/tsolve/console/service/impl/WorkspaceActionServiceImpl.java:116,119`: if the tenant
   database cannot be read, or `first_admin_account_id` points to an Account that is missing there, the
   `IllegalStateException` or data-access error reaches the catch-all as a 500. Nothing is sent, no entry is kept
   and no email is exposed, so the outcome is safe, but the code does not match the 409/502 MSG06 contract.
   Fix (optional): wrap both reads and throw `WorkspaceActionException(BAD_GATEWAY)` (or `CONFLICT` for the missing
   Account).
4. `WorkspaceActionServiceImpl.java:135`: the JobRunr job commits on the tenant database before the catalog audit
   commits. If the catalog commit fails after that, the invitation goes out with no entry. This is the accepted
   Q8-A gap and has no test. Repeated clicks also queue several invitations, and no spec rule covers that. Both
   are recorded here, with no fix needed now.

## Security Review — platform-console (Task 7 backend) — 2026-12-21

| Category | Critical | High | Medium | Low |
|----------|----------|------|--------|-----|
| Secrets | 0 | 0 | 0 | 0 |
| Dependencies | 0 | 0 | 0 | 0 |
| Code | 0 | 0 | 0 | 1 |
| STRIDE | 0 | 0 | 0 | 0 |

- Secrets: the diff holds only the test placeholder `CATALOG_SECRET_KEY` (`AAAA…`) in `InvitationResendIT`. No
  `pom.xml` or `package.json` change, so no dependency audit was needed.
- Spoofing / elevation: the endpoint is in the `Actions` inner class with `@PreAuthorize(ConsoleAccess.OPERATOR)`.
  Anonymous gets 401, a Workspace user 403, a missing CSRF token 403 (tested). Operators are platform-wide, so
  IDOR does not apply.
- Tampering: the path id is a typed `UUID`, and the SQL is parameterized (`WorkspaceActionRepository.find`).
- Repudiation: an `INVITATION_RESENT` entry holds the actor and target, and no entry is written for refusals (Q2-A).
- Information disclosure: the email is returned only to the Operator (contract). It is not logged on send failure
  (`:141-143`), on read failure (`WorkspaceLoadServiceImpl.java:124-128`, class name only) or in the `accountEmail`
  exception ("Account not found"). The audit entry carries no Admin email.
- Low (code): see finding 3. The response is a 500 instead of a coded error, and no data leaks.
- DoS: an Operator can resend without limit, but the endpoint is Operator-only and each call is audited. No spec
  rule covers it.

## Test Report
See `task-7-workspace-actions-screen-test-report.md`. Summary: `WorkspaceLoadServiceImplTest` 16/16 and
`InvitationResendIT` 7/7. `WorkspaceAccountReaderIT` had a local environment error (no registry database).
CI `gh pr checks 631`: unit, it-keycloak-b, frontend-checks, frontend-tests 1–4/4, gitleaks and pr-title pass;
it-keycloak-a, it-other-a and it-other-b were still pending at review time.

Proposed status: `passing` once CI on PR #631 is green (the card does not give the reviewer permission to change the status).

---
module: platform-console
feature: signup-submit
task: 10b
verdict: pass
attempt: 1
date: 2026-12-21
reviewer: tsolve-code-reviewer (KAN-592 Task 10b, uncommitted worktree on fa3271b31, Opus)
iteration: 1
---

# Review: platform-console — Task 10b: signup-submit (POST /api/v1/signups, submit and hold)

## Summary
Pass, with 6 non-blocking notes. `POST /api/v1/signups` stores one PENDING_APPROVAL Sign-up in one registry
transaction. The steps run in this order: the token row is locked `for update`, then the company name and site-name
rules are checked, then the per-email advisory lock is taken. After that come the PROVISIONING refusal, the replace of
the same email's pending Sign-up, the holder checks, the insert and the consume. The "received" mail is queued after
commit. Every behaviour the card asked about holds in the code and in the tests:
- The token never appears in a body or a log line.
- The email comes only from the token row. An extra `email` field in the body is ignored, and the test proves it.
- A 409 body carries no data of the holder.
- A 400, a 409 or an index violation rolls everything back, including the replace.
- A dead token gets a 401 before any body check.
- Races are settled by the row lock (same token), the advisory lock (same email) or the partial unique indexes
  (different emails).

No CRITICAL code finding, no High or Critical security finding, no failing test, and every criterion has a test.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | All 8 backend criteria of STORY-002 left to 10b are PASS (table below) |
| Completeness | pass | No MISSING. One EXTRA file over the cap of 8 (two DTOs in `console/dto/`), accepted by Q1 (a) |
| Correctness | pass | 23 unit + 11 IT green, spotless clean, the test tree compiles; no CRITICAL finding |
| Integration | pass | Matches the contract `submitSignup` / `SignupSubmit` / `SignupReceived` (header `X-Signup-Token`, 201 `{email}`, 400/401/409 shapes); no contract edit, so `generate:api` has nothing to regenerate |

### Stage 1 — spec compliance

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-002.3 (at submit) | PASS | `SignupServiceImpl.java:78-79`; `submitRefusesBrokenOrReservedSiteName_AC_002_3` (ACME, Acme-co, -acme, acme_co, "", 64a → MSG126; admin, staging → MSG139; 63a → 201) |
| 2 | AC-002.5 | PASS | `:73-77`, trims ASCII spaces and counts code points; test 1 covers blank/null → MSG01, 201 code points → `COMPANY_NAME_TOO_LONG`, 200 code points with a surrogate pair → 201 stored trimmed, a duplicate company name allowed (C8) |
| 3 | AC-002.7 | PASS | `:100-101`, `:58-64`; test 3 checks every stored column, `submitted_at=NOW`, token CONSUMED, 201 `{email}` in lower case, one mail to the token's email naming the site, queued outside a transaction |
| 4 | AC-002.8 | PASS (Sign-up half) | `ux_workspace_signup_open_site/domain`; the index path is forced by the trigger fixture in `SignupHoldRaceIT`; the hold shows on `GET /site-names` (test 3); the Workspace half is an application check only, see note 6 |
| 5 | AC-002.9 | PASS | `:55` and `:71`; test 4 covers no header, unknown, `NOW-1µs`, `NOW` (boundary) and CONSUMED, each also with a bad body, all 401 `VERIFY_AGAIN` with no email or token in the body; test 10 sends the same token twice at once → one 201 and one 401 |
| 6 | AC-002.10 | PASS | `:87-91`, `:94-99`; test 5 checks the site held by PENDING, PROVISIONING or a Workspace, and the domain held by another email's PENDING or a later Workspace, with no holder data in the body and the token kept; tests 8 and 9 cover the race and the index path |
| 7 | AC-002.11 | PASS | `:83-86` under `pg_advisory_xact_lock`; test 6 covers replace, release and re-take in one transaction; test 11 sends two tokens for one email at once → two 201s, one PENDING and one REPLACED |
| 8 | AC-002.12 | PASS | `:84` before both holder checks; test 7 checks `acme-new` and `acme-p` both → 409 PROVISIONING, nothing stored, the token live |

The page halves (AC-002.6, AC-002.13, and the page parts of .9 and .10) are frontend tests that already exist; they
are out of 10b. E3 is covered by tests 8-11, E13 by test 4, E14 by tests 10 and 11.

### Concurrency and lock order (checked by reading, not only by the tests)
- Lock order is always the token row first, then the advisory lock, then any unique-index wait, so two submits cannot
  form a cycle.
- `SignupEmailCodeRepository.replaceAndInsert` (10a) takes the same advisory key, because both use
  `hashtextextended` of the lower-case email. It only updates `SENT` rows, so it never waits on the `VERIFIED` row a
  submit holds, and no deadlock is possible.
- The transaction runs READ COMMITTED (the template sets no isolation). The same-token loser re-evaluates
  `state='VERIFIED'` after the winner commits and gets an empty result, which is a 401. The same-email waiter's
  replace and holder reads take fresh snapshots after the lock, so it sees the winner's row.
- `replacePending` runs before the holder checks, so the caller's own pending Sign-up holds nothing. A later 409
  rolls that replace back, which the test proves through the `old` row that stays PENDING.
- The catalog, both repositories and the transaction manager all use `registryJdbcClient` and
  `registryTransactionManager`, so everything runs on one connection in one transaction.

### Security (STRIDE, the changed code)
- **Spoofing.** The token is a hashed lookup checked on the server, with expiry and state in the SQL. The endpoint is
  public by design: the sign-up chain permits it, with no session and no CSRF because no cookie authenticates.
- **Tampering.** Every query is parameterized. The site name is validated before it reaches the mail text. The body
  has no `email` field, and the test proves an injected one is ignored.
- **Information disclosure.** A 409 carries only `{field, code}`. A 401 carries only `reason`. No new log line was
  added, and the global handler logs only the class name of an unhandled exception.
- **Denial of service.** There is no submit rate limit, which is E7 bypass Q3, out of 10b by decision.
- **Elevation of privilege.** None: the email comes from the token row only, so one visitor cannot act for another.
- **Secrets and dependencies.** No new secret and no new dependency.

## Traceability
```
trace platform-console (STORY-002): 13/13 acceptance criteria have a test
  ✓ AC-002.3  … SignupSiteCheckIT.java, SignupSubmitIT.java
  ✓ AC-002.5  … SignupSubmitIT.java
  ✓ AC-002.7  … SignupSubmitIT.java
  ✓ AC-002.8  SignupHoldRaceIT.java, SignupSubmitIT.java
  ✓ AC-002.9  … SignupHoldRaceIT.java, SignupSubmitIT.java
  ✓ AC-002.10 … SignupHoldRaceIT.java, SignupSubmitIT.java
  ✓ AC-002.11 SignupHoldRaceIT.java, SignupSubmitIT.java
  ✓ AC-002.12 … SignupSubmitIT.java
  ! ids in tests but not in the spec: AC-013.13 (predates 10b)
```
The full output is in `task-10b-signup-submit-test-report.md`. Each test that names a criterion was read and checks
what that criterion says.

## Issues

CRITICAL (blocks pass): none.

Informational (does not block):
1. `backend/src/main/java/vn/tsolve/console/service/impl/SignupServiceImpl.java:96-98`. The index violation is
   mapped by searching the driver's message text for the constraint name. That text depends on the server's
   `lc_messages`, and a name that only contains the searched one would also match. Fix: read
   `PSQLException.getServerErrorMessage().getConstraint()` and switch on it, as `WorkspaceRules.lostRace` already
   does.
2. `SignupServiceImpl.java:60` (the open point). If the outbox fails after commit, the visitor gets a 500 while the
   Sign-up is already stored. A retry with the same token is then a 401, and after verifying again the new submit
   replaces the stored one, so the state heals itself. 10a's `sendCode` (`SignupCodeServiceImpl.java:90`) behaves the
   same way. Judgment: accept for 10b. Put the choice (201 plus a warning log, or keep the 500) in the next
   spec-change round with Q2 and Q3.
3. `backend/src/main/java/vn/tsolve/console/controller/SignupController.java:70`. A missing or unreadable JSON body
   is a 400 from Jackson before the service runs, so "401 before 400" holds only for a body that parses. Fix: none
   needed now. Note it if the spec ever requires 401 first for any body.
4. `backend/src/test/java/vn/tsolve/console/config/SignupSecurityConfigTest.java`. It probes only
   `/api/v1/signups/probe`. The new bare-root `POST /api/v1/signups` goes through the sign-up chain (no CSRF,
   base-domain guard) only because `/**` and the servlet pattern `/*` both match the root. No test covers that. Fix:
   add a probe at the root, POST without CSRF, on the base domain and on a Workspace host.
5. `SignupServiceImpl.java:89`. `catalog.findAll()` loads every Workspace on each submit while the token row lock and
   the email lock are held. This is the same pattern as 10a's `SignupCodeServiceImpl.site`. Fix later: add a lookup by
   Google domain to `WorkspaceCatalog`.
6. Spec `AC-002.8` says a *database* unique constraint stops a Workspace from sharing a site name or domain with an
   open Sign-up. The C004 indexes cover only `workspace_signup`, so the Workspace half is an application check, which
   is a known QA limit. Fix: reword AC-002.8 in the next spec-change round, or have Task 13's approve recheck it (the
   platform constraints of AC-004.6).

### Assumptions made
- Note 2 (outbox failure after commit) is a judgment call the spec does not settle. It is accepted for 10b and left
  for the next spec-change round.
- Out of 10b by the card's decisions and not raised as findings: Q2 (non-printable company name), Q3 (no submit
  rate limit), the wording of the spec Interface table token, the wording of the E14 row, the 10a nits, and the
  approve-versus-replace race (Task 13).
- Production files: 9 against the cap of 8, accepted by Q1 (a). The DTO names follow the contract schema names and
  10a's `SignupCodeSent` style rather than `<Entity>Response`.

## Test Report
- Command:
  `mvn -Dit.test=SignupSubmitIT,SignupHoldRaceIT -Dtest=SignupLogPrivacyTest,SignupCodeServiceImplTest,ConsoleOverviewServiceImplTest … verify`
  - Unit: `Tests run: 23, Failures: 0, Errors: 0, Skipped: 0`.
  - IT: `Tests run: 11, Failures: 0, Errors: 0, Skipped: 0`.
  - `spotless:check` passes. `BUILD SUCCESS`, 46 s.
- `sdd.ts trace platform-console STORY-002`: 13/13.
- The full backend suite was not run locally. It runs in CI on the PR, so read it with `gh pr checks <n>` once the PR
  exists.
- Proposed feature status: `signup-submit` → `passing`. The card does not ask for the change, so it is not applied.

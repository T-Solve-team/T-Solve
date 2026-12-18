---
module: identity
feature: quick-bug-509-jira-sync-audit
task: KAN-577 (quick change, BUG-509)
verdict: fail
attempt: 1
date: 2026-12-17
reviewer: tsolve-code-reviewer (Claude)
---

# Review: identity — KAN-577: BUG-509 Jira sync audit port

## Summary
Scope: the uncommitted diff on `fix/KAN-577-identity-jira-sync-audit` (base `e928a616`): new
`backend/src/main/java/vn/tsolve/common/audit/impl/JiraSyncAuditLogImpl.java`, new
`backend/src/test/java/vn/tsolve/identity/JiraSyncAuditLogIT.java`, `@Primary` on the test double in
`JiraUserReconciliationIT.java:1077`, and the BUG-509 row in `docs/bug-log.md`.

The production adapter is correct: it joins the caller's transaction (`Propagation.MANDATORY`), writes through the
primary `JdbcTemplate` (the tenant routing DataSource, the same one `AuditServiceImpl` uses), and uses a
parameterized insert with `actor_id = NULL`, `actor_email = 'Jira sync'`. The BUG-509 regression test is real.
The verdict is **fail** because the second new test, `recordsMappingChange_BUG_509_AC_012_7`, depends on class
order: when `JiraMappingIT` runs earlier in the same JVM (both are in CI part `it-other-b`, and "JiraM" sorts before
"JiraS"), it fails with `IncorrectResultSizeDataAccessException: expected 1, actual 9`. Reproduced locally.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | The worker path (`JiraSyncJobHandler.run` → `transactions.execute` → `reconciler.reconcile`) now finds a `JiraSyncAuditLog` bean; each audit row is written on the transaction's connection to the bound Workspace's database, so it lands in the right tenant and rolls back with the change. |
| Completeness | pass | AC-013.12 and AC-013.20 audits now have a production writer; AC-016.12 unblocked once staging runs succeed (not re-checked). No EXTRA behaviour: `recordMappingChange` is required by the interface but has no production caller. |
| Correctness | fail | CRITICAL: `JiraSyncAuditLogIT.java:90-92` order-dependent (finding 1). Developer's targeted verify passed; the order run below fails. |
| Integration | pass (with note) | Interface contract met. `common/` now imports `identity` (`JiraSyncAuditLogImpl.java:13-14`), against `backend/AGENTS.md:81`; same precedent as `TenantAuditLogImpl` importing `platform` (finding 3). |

### Stage 1 — spec compliance

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-013.20 (one ROLE_CHANGE per changed Account, actor "Jira sync") | PASS | `JiraSyncAuditLogImpl.java:30-33,40-51`; `JiraSyncAuditLogIT.recordsSyncAuditWithRealPort_BUG_509` (real port, real deactivation, asserts actor_id NULL, actor_email, action, target_type) |
| 2 | AC-013.12 (warning in the audit event) | PASS | Details map passed through unchanged (`:47`); content checked in `JiraUserReconciliationIT` via `RecordingAudit` |
| 3 | AC-012.7 (PUT mapping change audited through `AuditService`) | PASS (unchanged) | `JiraMappingServiceImpl.java:70` still uses `AuditService`; the new adapter's `recordMappingChange` is not on that path (finding 4) |
| 4 | AC-016.12 (platform: stale-sync alert) | PASS (unblocked, not proven) | Needs a SUCCEEDED staging run after deploy |

### Security review (STRIDE, scoped to the diff)
| Category | Critical | High | Medium | Low |
|----------|----------|------|--------|-----|
| Secrets | 0 | 0 | 0 | 0 |
| Dependencies | 0 | 0 | 0 | 0 (none changed) |
| Code | 0 | 0 | 0 | 0 |
| STRIDE | 0 | 0 | 0 | 0 |

- Tampering: insert is parameterized; details serialized by `ObjectMapper` and cast `?::jsonb`.
- Repudiation: this fix restores the system-actor audit trail that has been missing since 2026-12-08.
- Information disclosure: the adapter logs nothing; the row holds `actor_email = 'Jira sync'` (no person's email) and
  the details fields the interface Javadoc already defines (same fields as the reconciler produced before) — no new
  personal data.
- Elevation of privilege / tenant isolation: no endpoint; tenant comes from the bound `TenantBinding` of the
  transaction's connection (`TenantRoutingDataSource`), not from a parameter. `MANDATORY` makes a call outside a
  transaction fail instead of writing on an auto-commit connection.
- Test file holds only the dummy signing key used by the other identity ITs. No tracked `.env` files.

## Traceability
```
bun harnessclaude/hooks/sdd.ts trace identity STORY-012 STORY-013
  ✓ AC-012.7  .../JiraMappingIT.java, .../JiraSyncAuditLogIT.java
  ✓ AC-013.12 .../JiraSyncRunIT.java, .../JiraUserReconciliationIT.java
  ✓ AC-013.20 .../JiraUserReconciliationIT.java
trace identity (STORY-012, STORY-013): 35/35 acceptance criteria have a test
bun harnessclaude/hooks/sdd.ts trace platform STORY-016
  ✓ AC-016.12 infra/tests/monitoring-config.test.sh, infra/tests/monitoring.test.sh
```
Note: the `JiraSyncAuditLogIT` hit for AC-012.7 is a mis-tag (finding 4); AC-012.7 stays covered by `JiraMappingIT`.

## Issues

CRITICAL (blocks pass):
1. `backend/src/test/java/vn/tsolve/identity/JiraSyncAuditLogIT.java:90-92` — `queryForObject` expects exactly one
   `JIRA_MAPPING` row for ACME in the shared `tenant_a`, but `JiraMappingIT` (same CI part `it-other-b`, same JVM,
   no audit cleanup) leaves several. Reproduced: `-Dit.test=JiraMappingIT,JiraSyncAuditLogIT
   -Dfailsafe.runOrder=alphabetical` → `IncorrectResultSizeDataAccessException: Incorrect result size: expected 1,
   actual 9` at line 90. Same class of bug as BUG-502.
   Fix: make the assertion find only this test's row — e.g. put a random marker in the details
   (`Map.of("before", marker)`) and query `WHERE target_type = 'JIRA_MAPPING' AND target_id = ? AND
   details->>'before' = ?`, or compare counts before and after. Log it as a bug row if the team treats
   review-found test bugs that way.

Informational (does not block):
2. `JiraSyncAuditLogIT.java:63-71` — reconciling an empty snapshot in ACME deactivates every Active JIRA-source
   Account left in the shared `tenant_a` by earlier classes (and writes audit rows for them). Passed here, but it is
   a cross-class side effect. Fix: seed the snapshot with the other Active JIRA accounts, or delete the row the test
   inserted plus its audit rows in an `@AfterEach`.
3. `backend/src/main/java/vn/tsolve/common/audit/impl/JiraSyncAuditLogImpl.java:13-14` — `common/` imports
   `vn.tsolve.identity.*`, against `backend/AGENTS.md:81` ("`common/` depends on no module"). `TenantAuditLogImpl`
   already does the same with `platform`, and the diagnose hand-off left the location as NEEDS CLARIFICATION.
   Fix: either the user accepts the precedent (record it), or move the adapter under `identity/.../impl`.
4. `JiraSyncAuditLogIT.java:83-84` — the test is tagged AC-012.7, but AC-012.7 is the admin `PUT` through
   `AuditService`; `recordMappingChange` has no production caller. The tag inflates the trace. Fix: drop
   `AC_012_7` / "AC-012.7" from the name and display name (keep `BUG_509`).
5. `docs/bug-log.md` BUG-509 row — Owner changed from "TBD (ask the lead)" to "Trần Trung Hiếu (FE Lead)"; the
   diagnose hand-off listed the owner as open. PR column is "—" and must get the PR number right after
   `gh pr create` (CLAUDE.local.md §6). The optional hardening (non-`Optional` constructor so a missing bean fails at
   start-up) was not done; fine for a quick change.

## Assumptions made
- AC-013.20 says "through `AuditService`". `AuditServiceImpl` requires a signed-in user, so the adapter writes the
  same row shape directly. I read "through `AuditService`" as "into the audit trail the audit module owns", which the
  interface Javadoc ("Dashboard-audit's system-actor write contract") supports. If the team reads it literally, the
  spec wording needs a Change Mode edit, not the code.

## Test Report
See `quick-bug-509-jira-sync-audit-test-report.md`. Developer verify (uncommitted state on `e928a616`):
`mvn -B spotless:check test verify -Dit.test=JiraSyncAuditLogIT,JiraSyncRunIT,JiraUserReconciliationIT` = BUILD
SUCCESS, unit 5149/0, IT 47/0; failsafe reports dated 20:51 on 17/12, after the last file change (20:43), so the
result is current. Reviewer order run: 8 tests, 1 error (finding 1). No PR yet, so no CI result.

## Follow-up after attempt 1 (not a re-review)
The Critical finding (finding 1) and the two test findings (the AC-012.7 tag on JiraSyncAuditLogIT, and the account cleanup) were fixed by the developer. Verify after the fix: `spotless:check` plus JiraMappingIT, JiraSyncAuditLogIT, JiraSyncRunIT and JiraUserReconciliationIT run alphabetically = BUILD SUCCESS, 53 run, 0 failures. This follow-up was not re-reviewed. The `common/` importing `identity` finding is accepted, following TenantAuditLogImpl. The attempt 1 verdict above stands.

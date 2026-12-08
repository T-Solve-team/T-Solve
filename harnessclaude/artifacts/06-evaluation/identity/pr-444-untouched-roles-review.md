---
module: identity
feature: pr-444-untouched-roles
task: KAN-539 (BUG-432)
verdict: pass
attempt: 1
date: 2026-12-08
reviewer: harnessclaude-reviewer
---

# Review: PR #444, keep the Roles of untouched Accounts (BUG-432, AC-013.25)

## Summary
MERGE. `deriveProjectRoles(untouched)` now skips the Accounts AC-013.25 leaves unchanged. The `untouched` set is complete when it is passed (filled at JiraUserReconcilerImpl:130,133 for conflicts and :199 for failed link writes, before line 167). It is the same set `reconcileMemberships` already uses. No other caller of `deriveProjectRoles` exists. Tests: not re-run by the reviewer; the 51 targeted passes are the developer's, and CI runs the full suite (pr-title and gitleaks were still pending when I looked).

## Criteria
| Criterion | Result |
|---|---|
| Functionality | PASS. AC-013.25 now holds for Roles as well as memberships, status, name and Department. |
| Completeness | PASS. Conflict case and failed-link-write case (T_SOLVE and JIRA sources) both covered. |
| Correctness | PASS by reasoning (below); not re-run. |
| Integration | PASS. Other Accounts: the SQL only gains an exclusion predicate, so their behaviour is unchanged. |

## Checks asked for
- SQL, empty set: separate branch with no `NOT IN` (`NOT IN ()` would be invalid SQL), correct. Non-empty: NamedParameterJdbcTemplate expands a Collection into `?,?,...`; `user_id` is NOT NULL, so no NULL trap with NOT IN.
- BUG_432 tests fail without the fix (reasoned from the old SQL, code not reverted). Test 1: the conflicting Account has PM and TR Roles and no membership; old SQL deletes both, so `roles(conflicting)` would be empty and the audit would hold an extra event. Test 2: the T_SOLVE Account matched by email has its link write rejected, so it is untouched; old SQL deletes both unbacked Roles. The `stale` Account in test 1 shows other Accounts are still derived (Role removed, one audit event).
- The JIRA-source failed-link test asserts what it names (link, status, reason, Department, Roles, memberships, audit only for `other`). Its Role assertions would also pass on old code, because memberships back them; it guards AC-013.25 and AC-013.20, and its name does not claim BUG-432. Fine.
- Bug-log row BUG-432 follows the steps at the top of docs/bug-log.md: next id, found-by and owner by full name, Status Fixed, Jira key, Fixed in PR #444, Test column with the bug-id tests, nothing deleted.
- Commits: headers `fix(identity): ... (KAN-539)` and `docs(identity): ... (KAN-539)`, body with the STORY-013 or Quick change line, Co-Authored-By trailer. Branch `fix/KAN-539-identity-untouched-roles` matches `<type>/KAN-<n>-<module>-<desc>`.

## Traceability
`sdd.ts trace` not run; mapping read from test names.
- AC-013.25: `keepsUnbackedProjectRolesOfConflictingUser_BUG_432_AC_013_25`, `keepsUnbackedProjectRolesWhenLinkWriteFails_BUG_432_AC_013_25`, `leavesJiraAccountsUntouchedAndUnauditedWhenLinkReplacementFails_AC_013_25_AC_013_20`.
- AC-013.20: the last test (no audit event for untouched Accounts).

## Issues
Blocking: none.

Non-blocking:
1. JiraUserSyncRepository.java:169-199 — the SQL is duplicated for empty and non-empty sets. Fix: one pair using `user_id <> ALL(:excluded)` with an array parameter (also avoids one bind parameter per id, PostgreSQL limit 65535), or `NOT IN (:excluded)` with a nil-UUID sentinel when empty.
2. NotificationSenderPortsIT.java (new case `AC_001_1_AC_016_2_projectHandoverSkipsDeactivatedPreviousManager...`) — the previous Account is only `previousAccountId` and is not in `recipientAccountIds` by construction, so `doesNotContain(previous)` cannot fail. The test shows a deactivated previous Account does not break delivery; the name overstates it. Fix: rename, or drop that assertion.

## Test Report
Not re-run by the reviewer; see Summary.

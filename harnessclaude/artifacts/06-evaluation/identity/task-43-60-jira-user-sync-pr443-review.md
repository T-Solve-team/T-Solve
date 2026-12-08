---
module: identity
feature: jira-user-sync link-failure fix (KAN-539, PR #443)
task: 43-60
verdict: pass
attempt: 1
date: 2026-12-08
reviewer: harnessclaude-reviewer
---

# Review: identity - PR #443: a failed Jira link write leaves the Account unchanged

## Summary
Pre-merge review of `origin/main...HEAD` (f51b783d) against spec version beb85b49 (AC-013.25 last sentence).
Verdict **pass / MERGE once PR CI is green**. No blocking defect. Not run locally: `mvn` is not on this shell's
PATH and no Docker container is running (the ITs need one), so Correctness rests on the developer's targeted run
plus PR CI (full suite).

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-013.25 sentence 2: the failed matched user is reported `IDENTITY_CONFLICT`, keeps the earlier link (`replaceForSync` rolls its savepoint back, undoing `deleteOtherLink`), and its Account is added to `untouched` (JiraUserReconcilerImpl:198-200). |
| Completeness | pass | Every later step checked below. `sdd.ts trace identity STORY-013` shows AC-013.25 covered. |
| Correctness | pending CI | Not re-run (see Summary). |
| Integration | pass | Only the private `applyUser` signature changed; no other caller. |

## Later steps skip an `untouched` Account (read in code)
- Link failure returns `Optional.empty()` before `updateJiraFields` and `closeForAccount`, so the name, Department, source and hand-over close are not applied. An Account in `REMOVED_FROM_JIRA` also stays deactivated.
- `synchronizedAccounts` has no entry, so `reconcileMemberships` computes no desired row for it; the `untouched.forEach` puts its existing rows back, so `replaceMemberships` deletes nothing. `untouched` is the same set instance, filled before `reconcileMemberships` runs.
- `present.add(match.id())` ran in the first loop for every email match, so `deactivateMissing` skips it.
- `auditChanges` and `projectHandovers.stage` diff `before`/`after`; synchronizedAccounts omits it, so no audit event unless the row changed.
- Later eligible users cannot reach the same Account: a shared email is already `IDENTITY_CONFLICT` (emailCounts), and `byEmail` is unique per email.
- New-Account failure (`release != null`): unchanged path, `discardUnlinkedAccount` plus registry release, not added to `untouched`; the test asserts no Account, no link, one release.

## Removed `protectedLinks` branch
Old rule kept an eligible user U whose matched Account M is untouched, protected and linked to U's own account id. That needs M untouched because of a conflicting V. V's match is M means V shares U's email, so U is not eligible. V's owner is M means V.accountId equals U.accountId, i.e. the same Jira account id twice in the snapshot. `JiraDirectoryReaderImpl.readUsers` dedups with `putIfAbsent(accountId)`, and `jira_account_links` plus the `toMap` on link owners require unique ids. So unreachable in production. A hand-built snapshot with duplicate ids would now report U `IDENTITY_CONFLICT` instead of syncing it. The other AC-013.25 tests (JiraUserReconciliationIT 482, 602, 619; JiraSyncRunIT 396) use distinct ids, and none needs the branch.

## Test asserts the new sentence
`restoresEarlierLinkWhenReplacementFails_AC_001_79_AC_013_25` now gives the Account a Department, two Roles and two memberships, maps the failing user to a different Department group and a Jira role, and asserts: row unchanged (`isEqualTo(before)`), status, full name, Department, Roles, memberships in both Projects, link kept, `updated`/`deactivated` zero, new-Account discard.

## Traceability
`sdd.ts trace identity STORY-013`: AC-013.25 covered by JiraSyncRunIT and JiraUserReconciliationIT (no uncovered row for it).

## Issues (non-blocking)
1. JiraUserReconciliationIT:~200 - the Account is `T_SOLVE`, so `deactivateMissing` would skip it anyway; `deactivated()==0` does not prove the `present` guard. Fix: add a `JIRA`-source variant (also covers a REMOVED_FROM_JIRA Account staying deactivated and its hand-over staying open).
2. JiraUserSyncRepository.java:169 - `deriveProjectRoles` is global; it deletes PROJECT_MANAGER/TICKET_RESOLVER roles that no membership backs, even for an `untouched` Account. "Roles kept" holds only when roles and memberships were already consistent (the test sets them so). Same for the older conflict path. Fix: say so in the spec or exclude `untouched` ids; not needed for this PR.
3. No assertion on audit events for the unchanged Account. Fix: assert no `recordRoleChange` for `id`.

## Test Report
Not run locally (no mvn, no Docker). Relying on the developer's targeted run and PR CI.

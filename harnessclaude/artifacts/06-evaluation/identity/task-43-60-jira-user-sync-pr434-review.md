---
module: identity
feature: jira-user-sync (plan tasks 43-60, KAN-539 + KAN-529, PR #434)
task: 43-60
verdict: pass
attempt: 1
date: 2026-12-08
reviewer: harnessclaude-reviewer
---

# Review: identity - Tasks 43-60: Jira user, role and group sync (PR #434)

## Summary
Pre-merge review of `origin/main...HEAD` (head f38e8d90, main merged in) against the approved spec 4e94c990.
Verdict **pass / MERGE once the PR's CI (pending at review time) is green**. No blocking defect found in the reviewed
paths. Not run locally: `mvn` is not on this shell's PATH and CI had not finished, so Correctness rests on the
developer's last run (669 unit, 339 IT, 0 failures, per the PR body) plus PR CI, which must be green before merge.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-013.25 (every email-sharing user skipped, matched Account untouched incl. memberships/Department, links kept), AC-013.15 (reactivation closes the Account's open Space hand-overs via `closeForAccount`), AC-013.19 (`EMPTY` run: null status/times, zero counts, empty lists), AC-001.79 (`replaceForSync` under a savepoint; failure keeps earlier link and reports `IDENTITY_CONFLICT`) match the spec text. |
| Completeness | pass | `sdd.ts trace` shows AC-001.79, AC-014.*, AC-016.* covered; STORY-013 trace shows no uncovered row. |
| Correctness | pending CI | Not re-run locally (no mvn, CI pending). Changesets 061-066 read and valid. |
| Integration | pass | Merge with main clean: `070-create-notification` follows 066 in the master; numbering 061-066 unique vs main (059/060/070). Known cross-module blockers (jira-app scope, audit port, platform registry/realm secret) not counted. |

## Changesets 061-066
- Unique ids/files, all in master in order; no clash with main (main has 059, 060, 070).
- Every changeset has `--rollback` lines that reverse it (061 drops three tables, 062 drops three columns, 063-065 drop table, 066 recreates `uq_membership_one_manager`).
- No `-- Rollback` comment line: 066 has `-- Note: rolling this back ...`, which Liquibase does not parse as a rollback or changeset tag.
- FKs resolve: `space_manager (space_id, user_id)` is the composite PK since 047; `project(public_id)` is unique (008).
- 066 rollback fails if a Project already has two Project Managers; documented in the file. Acceptable.

## Traceability
AC-001.79, AC-014.1-.7, AC-016.1-.6: all covered per `sdd.ts trace identity STORY-001 STORY-014 STORY-016`
(JiraUserReconciliationIT, JiraAccountLinkRepositoryIT, UserDetailIT, ProjectHandoverIT, frontend users tests).
AC-013.*: no uncovered row.

## Issues
Blocking: none.

Non-blocking:
1. `JiraUserReconcilerImpl.java:198-206` - when `replaceForSync` fails for an existing matched Account, the user is
   reported `IDENTITY_CONFLICT` and the Account is not updated, but it is not in `untouched`, so
   `reconcileMemberships` (line 172; desired set built from `synchronizedAccounts`) deletes its `project_membership`
   rows and `deriveProjectRoles` then drops its PROJECT_MANAGER/TICKET_RESOLVER roles. The last sentence of AC-013.25
   does not require "unchanged" here, but the first sentence's intent and the failed-link test
   (`restoresEarlierLinkWhenReplacementFails_AC_001_79_AC_013_25`, which asserts only name, source and links) suggest
   it. Fix: add `match.id()` to `untouched` when the link write fails and assert memberships in that test; or settle
   it in the spec.
2. `JiraUserReconcilerImpl.java:145-156` - the second pass over `eligible` has a branch (`protectedLinks.contains &&
   accountId equals match.jiraAccountId`) that looks unreachable after the first pass; simplify or comment why.
3. PR body: `ProjectLinkRepository`/`ProjectMemberRepository` assume one PM per Project while 066 allows many;
   accepted by the lead, but give it an owner and track it before a role mapping can create two PMs.
4. `AccountFirstAdminCreator.java` reads `findById` with no explicit read-only transaction; fine today, check that
   it runs against the tenant data source (AC-010.9/.10 are covered by `AccountFirstAdminCreatorIT`).

Security: no secrets in the diff (`GRAFANA_OIDC_CLIENT_SECRET` is a `${}` placeholder in both realm files; gitleaks
passes; test strings only). Sync endpoints are `@PreAuthorize` Admin; the Jira read happens outside the transaction;
logs carry the exception class only.

Conventions: commit headers follow `type(scope): summary (KAN-539|529)`; PR title check passes. Co-Authored-By
trailers not individually checked.

## Test Report
Not run locally (mvn unavailable in this shell). PR #434 CI: changes, gitleaks, pr-title pass; backend-tests and
frontend checks pending at review time. Merge only on green.

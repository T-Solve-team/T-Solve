---
module: project-integration
feature: project-site-list-api, project-activation-api, project-detail-api, project-settings-api, jira-integration-admin-ui, project-detail-readonly-ui, project-settings-tab
task: 19-25
verdict: pass
attempt: 2
date: 2026-12-17
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: project-integration — Tasks 19-25 (PR #593, KAN-574)

Attempt 1 (verdict fail) is kept below as history; Attempt 2 follows it.

## Summary (attempt 1)
Authorization, tenant binding, validation codes and field paths, audit diffing, the Jira-outside-transaction rule and the frontend field-error mapping all match the spec. Two things block a pass: (1) an integration test in the PR fails (it orders audit rows by a random UUID key), and (2) activation never requests a real sync run, because only the logging stand-in is bound although identity's `JiraSync.requestRun()` now exists. Everything else is Minor. Status changes were not made; the proposed status is `fixing` for Tasks 20 and 20-dependent UI (23), the rest `passing` after the test fix.

## Criteria (attempt 1)

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | fail | AC-014.4 is not effective at runtime (Issue 2). All other ACs of Tasks 19-25 behave as specified. |
| Completeness | pass | 60/62 ACs traced; the 2 uncovered (AC-018.11/012) are the accepted gap. Honest in the PR. |
| Correctness | fail | `ProjectActivationIT.deactivatesAndReactivating...W_E2` fails (Issue 1). Frontend 341/341 for the module folder. |
| Integration | pass with notes | OpenAPI and generated client in sync (developer's `generate:api` no-diff not re-run). Admin menu entry still missing (spec change awaits approval). |

## Traceability
`sdd.ts trace project-integration STORY-001 013 014 016 017 018 019 020 021`: 60/62 criteria have a test. Missing: AC-018.11, AC-018.12 (in no task; accepted). The "ids in tests but not in the spec" line lists only retired AC-002..012 (Task 26 removes them).

Spec check, per area:
- Authorization: site list, activate, deactivate are `hasRole(ADMIN)` plus `isActiveAdmin` in the service (and again inside the write transaction); My Projects needs `PROJECT_MANAGER` role plus active check; Project, members and settings allow a Project Manager of the Project or an Active Admin (404 before 403, AC-001.3/001.4). PASS.
- Tenant: every service starts with `scope.currentWorkspaceId()`; two-tenant IT covers activation, deactivation and settings. PASS.
- Activation race: `ON CONFLICT DO NOTHING RETURNING`, `FOR UPDATE` on the Removed row, READ_COMMITTED pinned, loser gets MSG_NEW_PI_7; sync requested after `execute` returns (after commit); failure logged with the Project id only (no exception text). PASS.
- Settings: MSG_NEW_PI_1 on `confidenceThreshold`; MSG01/MSG44 on `reviewRange`; missing `assistEnabled` gives MSG06 with no field; MSG_NEW_PI_2 on `autoClose.reminderHours`/`closeHours`; MSG_NEW_PI_3 with `field_name/min/max`; MSG_NEW_PI_4 on `defaultResolverId` (checked before and again under lock); Jira Done read only on false-to-true, outside the transaction; 503 on any non-FOUND; 409 MSG_NEW_PI_5. Audit holds changed fields only; a no-op writes nothing. PASS.
- Frontend: field paths `autoClose.closeHours` etc. split into the antd form path; labels substituted for `field_name`; non-field errors go to `showMessage`; null name, category, jiraProjectName and department render empty or fall back to the key. PASS.
- Retired code compiles and is not shown (member write endpoints remain until Task 26; UI has no Add or Remove). PASS.

## Issues (attempt 1)

### Critical
1. `backend/src/test/java/vn/tsolve/project/ProjectActivationIT.java:288-291` — the test orders audit rows by `audit_log_entry_id`, which is `gen_random_uuid()` (`changes/018-audit-log-entry.sql:6`), so "DEACTIVATE, ACTIVATE" holds only by chance. It failed in my run: actual `["ACTIVATE","DEACTIVATE"]`. This also contradicts the developer's 539/539. Fix: order by `created_at, ` with a tie-break that is real (e.g. the test sets distinct times, or assert with `containsExactlyInAnyOrder`). Same pattern exists in older ITs (`ProjectConnectionIT:237`, `ProjectCreationIT:508`, `ProjectReconnectIT:660`); worth a bug-log row.
2. `backend/src/main/java/vn/tsolve/project/config/ProjectPortsConfig.java:12-16` with `ProjectSiteServiceImpl.java` (requestRun call) — the only `JiraSyncRequests` bean is `LoggingJiraSyncRequests`, which logs and does nothing. Identity now has `JiraSync.requestRun()` (`identity/service/JiraSync.java`, KAN-552), so AC-014.4 is unmet in the running app, and the UI's "Reading people from Jira…" waits for a run that was never queued (up to 60 s). Fix: add an adapter bean `JiraSyncRequests` delegating to `JiraSync.requestRun()` (design W2 expects the stand-in to drop out), plus a test that the adapter is the bean in use. If you keep the stand-in on purpose, say so in the PR and in line 5 of the card; do not claim AC-014.4 done.

### Important
3. `ProjectSettingsServiceImpl.java:~345-365` (`readDefaults`) — re-implements ticket-review's `NeedsUpdateDefaults` (same variables, same fallback numbers). Two copies can drift, and an invalid env value fails here with a bare `NumberFormatException` rather than the validated message. Fix: use a shared port or the existing bean through a `service/` interface; at least add a test that both agree.
4. `ProjectSiteServiceImpl.java` (`activateProject`, `toRow(saved, null, null, false)`) — the 201/200 row carries `name = null` although `jira.name()` was just read; the UI then replaces a named row with a blank name until reload. AC-014.1 says "the row of AC-013.2". Fix: pass `jira.name()` (category stays null by the accepted gap).

### Minor
5. `ProjectMemberServiceImpl.listMyProjects` — loads every Project and calls `people.isProjectManager` per row (N+1). Fine at present volumes; add a repository query when Task 26 touches the file.
6. `ProjectSettingsRequest` — `confidenceThreshold` etc. accept a JSON string such as `"0.7"` (Jackson coercion). Not in the spec; harmless.
7. `ProjectSettingsTab.tsx` resolver options — a stored default Resolver no longer among the MEMBER rows shows its raw id in the Select. Show it as an extra option or "Unknown".
8. Missing `autoClose` or `autoClose.enabled` answers MSG06 (AC-018.5 names only `assistEnabled`). Judgment call, see below.

## Test Report (attempt 1)
Commands (own logs outside the repo):
- Backend: `mvn verify -Dtest=ProjectSiteServiceImplTest,ProjectSettingsServiceImplTest,ProjectMemberServiceImplTest,ProjectSiteControllerTest,ProjectControllerTest,ProjectMemberControllerTest -Dit.test=ProjectActivationIT,ProjectSettingsIT,ProjectListIT,ProjectMembersIT`. Unit tests passed; ITs: 42 run, 1 failure (Issue 1), exit non-zero. I did not re-run the single IT to see the pass side; the failure follows from the random-UUID ordering and is not a load effect.
- Frontend: `npx vitest run src/features/jira-integration` gave 11 files, 341 tests, all passed. I did not re-run format, lint, typecheck, build or `generate:api`; I rely on the card's result, since no code changed after it ran.
- Full test report file not written separately; the figures above are the report.

## Open judgment calls (attempt 1)
- AC-018.5 with missing `autoClose`: MSG06 chosen; the spec should say so.
- Hard-coded `review_range = 3` on activation matches P9.
- Admin menu entry for `/jira-integration` not yet added (fe-foundation spec change awaits user approval): noted, not blocking.
- AC-022.9 (`firstEnabledAt` stamped on activation/settings change) is in none of Tasks 19-25 and nothing here writes it; confirm which task owns it.
- Known gaps (category name null, jiraProjectName null on getProject, AC-018.11/012) are stated honestly in the code and card.

---

# Attempt 2 (head 313c58c1, 2026-12-17)

**Verdict: pass** (frontmatter: `attempt: 2`, `verdict: pass`). Both attempt-1 Critical findings are fixed and proven. One Important finding (activation row name) is accepted with a condition, below. Proposed status: all seven features `passing`. I changed no status.

## Attempt-1 findings, one by one

| # | Finding | Result | Evidence |
|---|---------|--------|----------|
| 1 | `ProjectActivationIT` audit order by random UUID | Fixed | `ProjectActivationIT.java:288` now orders by `created_at, audit_log_entry_id`. My run: 5/5 pass. The two audit rows are written in separate transactions, so `created_at` differs. |
| 2 | Only the logging stand-in bound; AC-014.4 not effective | Fixed | New `vn/tsolve/integration/ProjectJiraSyncRequestsAdapter.java` delegates to `JiraSync.requestRun()`; `LoggingJiraSyncRequests`, its test and `ProjectPortsConfig` are gone. `ProjectPortsBootIT` (real context, no IT doubles) asserts the single `JiraSyncRequests` bean is the adapter: passes. Unit test covers delegation and failure propagation (AC-014.5). |
| 3 | `readDefaults` duplicated needs-update env parsing | Fixed | `review/service/NeedsUpdateDefaultsReader` (+ `dto/NeedsUpdateDefaultValues`; the impl wraps the existing validated `NeedsUpdateDefaults` bean). `ProjectSettingsServiceImpl` no longer touches `Environment`. One source, with a reader test. |
| 4 | Activation row has `name = null` | Accepted with a condition (Issue A) | `TrackerProjectLookup` has only outcome, key and statuses (`tracker/dto/TrackerProjectLookup.java:9`), so there is no `jira.name()`; my attempt-1 fix hint was wrong for this codebase. |
| 5 | Resolver not among Members shows raw id | Fixed | `projectSettingsForm.ts toFormValues(settings, resolverIds)` maps an unknown stored id to None (AC-020.5), also after save; new test in `ProjectSettingsTab.test.tsx`. |
| 6-8 | Minor (N+1, JSON string coercion, MSG06 for missing autoClose) | Unchanged, accepted | Not blocking; take the N+1 in Task 26. |

Also checked:
- **Adapter placement.** `vn.tsolve.integration` already holds the other cross-module adapters (`KnowledgeGapAssigneesAdapter`, `ProjectHandoverNotifier`, ...). The adapter uses only identity's `service/JiraSync` and project's `service/JiraSyncRequests` port, so the `backend/AGENTS.md` rule "another module only through `service/` and `dto/`" holds, and project does not import identity. Consistent with the OD8-A port-plus-adapter pattern.
- **Review read port.** `NeedsUpdateDefaultsReader` is a `service/` interface returning a `dto/` record; project imports only those two. An invalid env value now fails once at startup through the validated bean, not with a bare `NumberFormatException`.
- **Bug log.** After the merge renumbering, BUG-510 (TicketDetailIT, Fixed) and BUG-511 (Open, not yet reproduced) are at `docs/bug-log.md:520-521`; BUG-510's note says "See BUG-511", consistent; no id collision. `TicketDetailIT` restores ACTIVE in a `finally` and passes (9/9).
- **fe-foundation menu change vs spec.** `menu-config.ts:86` is `ADMIN: [USER_LIST, WORKSPACE_SETTINGS, JIRA_INTEGRATION, DASHBOARD, AUDIT_LOG]`, exactly AC-004.1 as changed. AC-005.1 rows 3.1 and 3.2 list Admin and Project Manager, and `jira-integration/routes.ts` has `roles: ['ADMIN','PROJECT_MANAGER']` for both. Approval recorded in `harnessclaude/approvals.json` (72b95e76) with the new spec hash. Menu test updated.
- **Merge 313c58c1** changed only the bug log (renumber); no code conflict. Head code equals what 6da6c649 tested.

## New issues

### Important (does not block pass; handle before merge)
A. `ProjectSiteServiceImpl.java:167` and `:210` — the activate (201/200) and deactivate rows carry `name = null` and `categoryName = null`. AC-014.1 and AC-016.1 say "the row of AC-013.2", and AC-013.1 gives each row the project name, so `name` is not met. In the UI `useSiteProjects.ts:22-31 replaceRow` swaps the named row for the blank one, so the name disappears until the post-sync reload (up to 60 s; deactivate refetches at once). The limit is real (the tracker port has no name), so the honest fix is small and local: in `replaceRow` use `name: updated.name ?? row.name` and `categoryName: updated.categoryName ?? row.categoryName`. Minimum: add the gap to the PR's "Known gaps" (not listed now) and to line 5 of the card.
B. The PR body still says the fe-foundation change is "pending user approval" and the menu entry is "to be added", and `fe-foundation/spec.md:14` change-log row still says "user approval pending". Both are stale; update them.

### Open from attempt 1
- AC-022.9 (`firstEnabledAt` on activation or settings change) is in none of Tasks 19-25. The lead must say which task owns it.

## Test report (attempt 2)
- Backend (own log in the scratchpad, `be2.log`). The first run failed with 16 context errors only because Docker Desktop was not running; I started Docker and re-ran: `mvn verify -Dtest=ProjectJiraSyncRequestsAdapterTest,NeedsUpdateDefaultsReaderImplTest,ProjectSettingsServiceImplTest,ProjectSiteServiceImplTest -Dit.test=ProjectPortsBootIT,ProjectActivationIT,ProjectSettingsIT,ProjectListIT,TicketDetailIT` exit 0. Failsafe XML: PortsBoot 1/1, Activation 5/5, Settings 2/2, ProjectList 7/7, TicketDetail 9/9; 0 errors, 0 failures, 0 skipped. Unit tests passed.
- Frontend: `npx vitest run src/features/jira-integration src/app/layout`: 9 files, 68 tests passed.
- `sdd.ts trace project-integration STORY-014 STORY-020`: 16/16 criteria have a test.
- Not re-run by me: full `mvn verify`, format, lint, typecheck, build, `generate:api`, and the BUG-510 reversed-order reproduction. I rely on the card evidence (577 unit + 124 IT, 0 failures; generate:api no diff), since the merge changed only the bug log.

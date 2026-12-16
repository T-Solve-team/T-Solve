---
module: project-integration
feature: project-site-list-api, project-activation-api, project-detail-api, project-settings-api, jira-integration-admin-ui, project-detail-readonly-ui, project-settings-tab
task: 19-25
verdict: fail
attempt: 1
date: 2026-12-17
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: project-integration — Tasks 19-25 (PR #593, KAN-574)

## Summary
Authorization, tenant binding, validation codes and field paths, audit diffing, the Jira-outside-transaction rule and the frontend field-error mapping all match the spec. Two things block a pass: (1) an integration test in the PR fails (it orders audit rows by a random UUID key), and (2) activation never requests a real sync run, because only the logging stand-in is bound although identity's `JiraSync.requestRun()` now exists. Everything else is Minor. Status changes were not made; the proposed status is `fixing` for Tasks 20 and 20-dependent UI (23), the rest `passing` after the test fix.

## Criteria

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

## Issues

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

## Test Report
Commands (own logs outside the repo):
- Backend: `mvn verify -Dtest=ProjectSiteServiceImplTest,ProjectSettingsServiceImplTest,ProjectMemberServiceImplTest,ProjectSiteControllerTest,ProjectControllerTest,ProjectMemberControllerTest -Dit.test=ProjectActivationIT,ProjectSettingsIT,ProjectListIT,ProjectMembersIT`. Unit tests passed; ITs: 42 run, 1 failure (Issue 1), exit non-zero. I did not re-run the single IT to see the pass side; the failure follows from the random-UUID ordering and is not a load effect.
- Frontend: `npx vitest run src/features/jira-integration` gave 11 files, 341 tests, all passed. I did not re-run format, lint, typecheck, build or `generate:api`; I rely on the card's result, since no code changed after it ran.
- Full test report file not written separately; the figures above are the report.

## Open judgment calls
- AC-018.5 with missing `autoClose`: MSG06 chosen; the spec should say so.
- Hard-coded `review_range = 3` on activation matches P9.
- Admin menu entry for `/jira-integration` not yet added (fe-foundation spec change awaits user approval): noted, not blocking.
- AC-022.9 (`firstEnabledAt` stamped on activation/settings change) is in none of Tasks 19-25 and nothing here writes it; confirm which task owns it.
- Known gaps (category name null, jiraProjectName null on getProject, AC-018.11/012) are stated honestly in the code and card.

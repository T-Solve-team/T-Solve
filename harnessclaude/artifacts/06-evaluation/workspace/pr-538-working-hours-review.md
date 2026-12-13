---
module: workspace
feature: working-hours-api, working-hours-ports, working-hours-screen
task: PR #538 (KAN-542)
verdict: pass
attempt: 1
date: 2026-12-13
reviewer: tsolve-code-reviewer
---

# Review: PR #538 Working hours (STORY-016, STORY-017, STORY-018)

Range: `git diff origin/main...HEAD` at 273f46ea (branch feat/KAN-542-workspace-working-hours-api).

## Summary

All 33 acceptance criteria of STORY-016..018 are implemented and have a test (`sdd.ts trace`: 33/33). No Critical or High finding. Four Medium/Low findings, none blocking. Verdict: pass.

## Criteria

| Criterion | Result | Evidence |
|---|---|---|
| Functionality | PASS | Rule `WorkingHoursRule` matches AC-016.3 to .7 (MSG01 on `workingHours.<field>`, 30-minute regex, `end` error on `workingHours.end`, weekday empty/unknown/duplicate, region ids only via `ZoneId.getAvailableZoneIds()`); Setup reads the hours before the site rule and the cloud id (AC-016.8, `WorkspaceServiceImpl.java:79`); update keeps hours when absent (AC-016.9); audit holds old/new hours only when changed (AC-016.12). |
| Completeness | PASS | Setup, GET, PUT, both ports, `BoundWorkspace`, changeset 081, OpenAPI, generated client, both screens, four catalog messages (AC-017.8 texts verbatim). |
| Correctness | PASS | Targeted runs below all green. |
| Integration | PASS | `WorkspaceSuspensionImpl` reads the catalog through `ObjectProvider` (absent = suspended, error log with the id only). `IssueAssistContextIT` expectations updated consistently with the new beans. |

## Checks run (this review)

| Command | Result |
|---|---|
| `npx vitest run src/features/workspace src/shared/messages` (frontend) | 11 files, 341/341 pass |
| `npm run generate:api` then `git status` | no diff in `src/shared/api/generated` (no drift from `openapi/tsolve-api.yaml`) |
| `npm run typecheck`, `npm run lint`, `npm run format:check` | all exit 0 |
| `mvn -o test -Dtest=WorkspaceOpenApiTest,WorkingHoursRuleTest,WorkspaceServiceImplTest,WorkspaceSuspensionImplTest,WorkspaceWorkingHoursTest,WorkspaceChangelogTest,WorkspaceControllerTest` | exit 0, no failures |

Not re-run (per the card): the full suite and the ITs; the lead's runs (unit 4682/4682, workspace ITs + IssueAssistContextIT 69/69, CI green on previous head) are taken as given. The frontend worktree had no `node_modules`; a temporary junction to the main checkout's was used and removed afterwards.

## Specific checks

- Changeset 081: four NOT NULL columns with the default (08:00, 17:00, Mon-Fri, Asia/Ho_Chi_Minh), `CHECK (work_start < work_end)`, full rollback in reverse order, included in the master before 082 and after 080; number 081 is unique. Existing rows get the default (AC-016.11). `weekdays` is VARCHAR(62): seven names plus six commas is 62 chars, fits.
- OpenAPI: `WorkingHours`, `DayOfWeek`, `workingHours` on the three schemas match `WorkingHoursDto`/records; `WorkspaceOpenApiTest` green; generated client regenerates identically.
- Roles/audit/tenant: controllers are unchanged, so the existing `@PreAuthorize` stays; the audit payload carries only the hours and the company name, no token; no new endpoint. `BoundWorkspace` prefers the worker binding, falls back to `TenantScope`, throws `IllegalStateException` when none (AC-018.3); both ports go through it.
- Ports: `WorkspaceWorkingHours` reads the row on every call (AC-018.9), default when no row (AC-018.2), no write, no outside call (AC-018.12). `WorkspaceSuspensionImpl`: `status != ACTIVE` equals SUSPENDED because the enum has only two values (see Low 2).
- Frontend: messages come from the catalog (`msg('MSG_NEW_WS_2')`, `MSG_NEW_WS_3`; server codes through `applyWorkspaceErrors`); the labels and help text are the literal texts of AC-017.1, so no invented text; the form `disabled` covers the new fields (AC-017.7); Cancel restores the stored hours (AC-017.6).

## Traceability

```
trace workspace (STORY-016, STORY-017, STORY-018): 33/33 acceptance criteria have a test
```
(every AC-016.1 to AC-018.12 is marked covered; full output in the test report.)

## Issues

CRITICAL: none. HIGH: none.

### Medium

1. `backend/src/test/java/vn/tsolve/tracker/IssueAssistContextIT.java` (the changed `workingHours` assertion, about line 185): `isNotEqualTo(Optional.empty())` proves almost nothing about the value and would pass for any non-empty adapter result; the neighbouring `isWorkspaceSuspended` line asserts the real behaviour (NoTenantException root cause). Fix: assert the actual outcome with no Workspace bound (the same `NoTenantException` root cause, or the default `WorkingHoursSettings`), whichever the tracker adapter is meant to do, so the AC-018.3 contract is pinned at the wiring level.

### Low

2. `backend/src/main/java/vn/tsolve/workspace/hours/WorkspaceSuspensionImpl.java:358` (`status() != WorkspaceStatus.ACTIVE`): AC-018.10 says true "exactly when" SUSPENDED or missing. Equivalent today (the enum has two values); a future third status would silently count as suspended. Fix: compare `== SUSPENDED`, or note it as intended. No change required for pass.
3. `backend/src/main/resources/db/changelog/changes/081-workspace-working-hours.sql`: only `start < end` is checked in the database. A hand-edited row with a bad weekday name or zone id makes `WorkspaceInfo.workingHours()` (`WorkspaceInfo.java:169-173`) throw `IllegalArgumentException`/`DateTimeException` on every port call. The API validates, so this is defence in depth only. Fix (optional): a CHECK on the weekday list pattern, or catch and fall back to the default with an error log.
4. `frontend/src/features/workspace/pages/WorkspaceSettingsCompanyInfo.test.tsx`: the 2.2 screen has no test for a server field error on `workingHours.*` (AC-017.5) or for the disabled Working hours during a save (AC-017.7); both are covered only on 2.1, through the shared `WorkingHoursFields`/`applyWorkspaceErrors`. Fix: one 2.2 test each, to guard the 2.2 wiring (`WorkspaceInfoForm.tsx:25`, `:40`).
5. `frontend/src/features/workspace/components/WorkingHoursFields.tsx:12` (browser zone list): a browser may list a zone the JVM rejects (very new tz ids), showing MSG_NEW_WS_4 on a value picked from the list. The backend stays the authority (AC-016.7) and the message is shown, so this is accepted; mentioned for the record.

## Assumptions made

- Judged against `spec.md` STORY-016..018 only; the plan/design were used for the edge-case ids (WH1..WH12) as cited in comments.
- `WorkingTimeCalculator` is pre-existing on main (not in this range) and was not re-reviewed.

## Test Report

See Checks run above; a separate test-report file was not written for this range review (card asked for one file).

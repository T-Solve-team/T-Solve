---
module: platform-console
feature: signups-need-action-api
task: 22
verdict: pass
attempt: 1
date: 2026-12-26
reviewer: Claude Code (tsolve-code-reviewer, for Hiếu)
iteration: 1
---

# Review: platform-console — Tasks 21, 22, 23: Sign-ups that need action (KAN-617, PR #823)

Scope: the whole PR, `756d2801..b4eb850b`. It covers the features `signups-need-action-screen` (21),
`signups-need-action-api` (22) and `console-refresh-links` (23). `92f78189`, pushed during the review, only adds the PR
number to BUG-597. Judged against STORY-004, STORY-006, AC-007.7, AC-007.9, AC-011.10, AC-011.11 and the design section
"KAN-614".

## Summary
The code meets every criterion of the three tasks. No Critical, High or Medium finding in the code, five Low ones.
**Merge condition:** CI has never run on this PR, because GitHub reports a merge conflict (Issue 1). The full suites
are therefore not proven. The verdict is on the code and the targeted tests; do not merge before CI is green.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | See "Spec compliance" |
| Completeness | pass | Nothing missing, nothing extra. AC-007.13 to AC-007.15 belong to PR 3 |
| Correctness | pass | Targeted tests: backend 89/89, frontend 47/47. Full suites not run (Issue 1) |
| Integration | pass | Java records, contract and generated client hold the same fields; nulls are written, not omitted |

## Spec compliance

| Criterion | Status | Evidence |
|---|---|---|
| AC-004.1 | PASS | `WorkspaceSignupRepository.java` `list`: marked first, then oldest, in SQL, so paging keeps the order; tested over 3 pages |
| AC-004.8 | PASS | A stuck row keeps both buttons disabled; `SignupsPage.test.tsx` |
| AC-004.11 | PASS | `acted_at < now - timeout`: not marked at 600 s, marked at 601 s; the time shown is `actedAt` |
| AC-004.12 | PASS | `failure_step` with PENDING_APPROVAL only; "timeout", "3" and "0" tested; "0" reads "checks before creation" |
| AC-006.1 | PASS | `countNeedingAction` shares the CASE of the list; a failed one is in both counts; the card opens `/signups` |
| AC-006.2 | PASS | `failing` null, the other counts still given |
| AC-006.3 | PASS | `OverviewCounts.tsx`: an error shows only when there is no data at all |
| AC-007.7 | PASS | Same interval, hidden-tab pause and Refresh button for the table and the counts |
| AC-007.9 | PASS | `WorkspaceTable.tsx`: the Grafana column stands right after Health, new tab |
| AC-011.10 | PASS | Scheme, host and port of the configured URL; the dashboard uid `tsolve-platform` exists in `infra/monitoring` |
| AC-011.11 | PASS | Null, so no link, when the URL is unset, blank, without `{siteName}`, without a host or malformed |

## The points the developers noted

| Point | Judgement |
|---|---|
| No test shows the list uses a non-default timeout | Low (Issue 4). The setting itself is tested at 20 minutes through the count, and the code of the list is right |
| `ProvisioningTimeoutJob` computes its own cut-off | Low (Issue 5). Same rule today |
| Counts refresh only on the Workspaces screen | Correct: the counts are shown only there |
| An old Workspace list test can exceed 30 s | Not seen: the four files together took 33 s. Watch it in CI |
| The Grafana address tests are in `ConsoleOverviewServiceImplTest` | Accepted: they test the answer the Console gets, and `trace` finds them |

## Traceability
`sdd.ts trace platform-console STORY-004 STORY-006 STORY-007 STORY-011`: 38/41. AC-007.13, AC-007.14 and AC-007.15 have
no test; they are Tasks 24 and 25 (PR 3), so they are not a finding here.

## Issues

Issues 2 to 6 do not block. Issue 2 is read from the code, not reproduced.

1. **Blocks the merge, not a code defect** · `harnessclaude/events/events.jsonl` — PR #823 is CONFLICTING and has 0 check
   runs. Locally the merge with `origin/main` is clean, because `.gitattributes` sets `merge=union` for this file.
   Without that driver it is the only one of the five files changed on both sides that conflicts.
   Fix: merge `origin/main` into the branch locally, push (no force), wait for CI.
2. **Low** · `frontend/src/features/platform-console/components/ConsoleLayout.tsx:23` — Sign-ups and Operator Audit now
   send two requests at once. When the Operator's email has left the allow-list, the first request ends the session and
   answers 401 MSG135 (`WebSessionFilter`); the second can then get a plain 401. `useConsoleSignInGuard` navigates for
   each one, so `/login` can open without the MSG135 message (AC-011.8). Workspaces already had this race.
   Fix: in the guard, do not let a later plain 401 replace a MSG135; log it as a bug if not fixed here.
3. **Low** · `ConsoleLayout.tsx:23` — opening any Console page now runs the whole load read (10 Prometheus queries, up to
   5 s) to get two fixed addresses. With Prometheus down, "Platform status" can appear only after that wait.
   Fix: accept it for now; if it is felt, give the addresses in an answer that reads no load.
4. **Low** · `backend/src/test/java/vn/tsolve/console/service/impl/SignupReviewServiceImplTest.java:130` — the stub gives
   exactly 600 s, the default, so a list with a fixed 10 minutes would pass. Fix: use another value, such as 1234 s.
5. **Low** · `backend/src/main/java/vn/tsolve/console/service/impl/ProvisioningTimeoutJob.java:38,45` — a second copy of
   the cut-off; the mark and the job must agree (AC-004.7, AC-004.11). Fix: use `settings.stuckBefore(clock.instant())`.
6. **Low** · `frontend/src/features/platform-console/mocks/data.ts:273` — the mock step "migrate" is never sent. The
   backend sends a step number, "timeout" or "unknown", so the real mark reads for example "Last approval failed (3)".
   `tsolve-api.yaml:5725` does not list the values. Fix: use "3" in the mock and list the values in the contract.

## Security Review

| Category | Critical | High | Medium | Low |
|----------|----------|------|--------|-----|
| Secrets | 0 | 0 | 0 | 0 |
| Dependencies | 0 | 0 | 0 | 0 |
| Code | 0 | 0 | 0 | 0 |
| STRIDE | 0 | 0 | 0 | 1 |

- **Access:** no new endpoint; both answers stay behind the Operator session, and the access test of the overview still
  passes. The Low is Issue 2: a lost message, not a lost check.
- **Session:** the 30-second refresh of the counts carries `X-TSolve-Background: 1` (`withBackgroundMarking`), so it does
  not keep an idle Operator session alive (identity AC-001.25).
- **Personal data:** the new fields are a mark, a step and a count. No new email or name, and no new log line.
- **Injection:** the SQL parts put together are constants; the time and paging values are parameters.
- **Links:** the addresses come from the server's configuration, need a host (so no `javascript:`), and open with
  `rel="noreferrer"`.
- No dependency changed, so no dependency audit was run.

## Assumptions made
- "Longer than" the timeout is strict: exactly 10 minutes is not stuck.
- A step number in the mark, such as "(3)", is what AC-004.12 asks for; only "0" has words.

## Test Report
See `task-22-signups-need-action-api-test-report.md`.

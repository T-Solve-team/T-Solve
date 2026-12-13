# Test Report: dashboard-audit — Task 12: issue-assist-figures

**Date:** 2026-12-13
**Range:** `2c7767fc^..2c7767fc` (squash commit of PR #517, KAN-549). No later commit on `main` touches
`backend/src/{main,test}/java/vn/tsolve/analytics`.
**Reviewer:** harnessclaude-reviewer subagent (independent; inputs: spec, design, commit range)
**Local runs:** none. The dispatcher said not to run tests, `mvn` or `npm` locally. The evidence is CI, the trace and
code reading.

## Results

| Check | Result | Evidence |
|-------|--------|----------|
| `gh pr checks 517` (run 48960339891) | PASS | `backend`, `backend-tests (unit)` 3m51s, `(it-other-a)` 3m46s, `(it-other-b)` 6m47s, `(it-keycloak-a)` 3m21s, `(it-keycloak-b)` 4m4s, `changes`, `frontend`, `frontend-checks` 1m10s, `frontend-tests (1/4..4/4)`, `gitleaks`, `pr-title` pass; `infra` skipping. |
| `sdd.ts trace dashboard-audit STORY-006` | PASS | 21/21 acceptance criteria have a test. |
| Unit: `DashboardIssueAssistTest` (AC-006.1–006.21) | PASS in CI (unit shard) | Mocked repository, `StaticListableBeanFactory` ports, fixed clock. |
| Unit: `DashboardControllerTest.rendersSourceFailureAsMsg06_AC_006_19` | PASS in CI | 500, `code` MSG06, no `issueAssist` in the body. |
| IT: `DashboardReuseGapsIT` AC-006.2–006.5 (real PostgreSQL) | PASS in CI | Seeds `suggestion_result` with `commented_at` only. `countdown_from` is never set, so the branch that tracker-written rows take is not exercised (review Issue 1). |
| IT: `DashboardOutcomesIT` AC-006.14 | PASS in CI | Needs update counted from current ticket status. |
| IT: `DashboardReadModelIT` dashboard reads | PASS in CI | `findDeflection` against real `dashboard_chatbot_day` for one Department, another Department and the whole Workspace (lines 148, 164-170). Also checked: `findFreshness`, `findCountedThrough`, and `findResolvedIssues` (projectId only, lines 189, 202). |

## Trace output

```
  ✓ AC-006.1  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.2  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java, backend/src/test/java/vn/tsolve/analytics/DashboardReuseGapsIT.java
  ✓ AC-006.3  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java, backend/src/test/java/vn/tsolve/analytics/DashboardReuseGapsIT.java
  ✓ AC-006.4  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java, backend/src/test/java/vn/tsolve/analytics/DashboardReuseGapsIT.java
  ✓ AC-006.5  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java, backend/src/test/java/vn/tsolve/analytics/DashboardReuseGapsIT.java
  ✓ AC-006.6  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.7  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.8  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.9  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.10  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.11  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.12  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.13  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.14  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.15  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.16  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.17  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.18  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.19  backend/src/test/java/vn/tsolve/analytics/DashboardControllerTest.java, backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.20  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.21  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
trace dashboard-audit (STORY-006): 21/21 acceptance criteria have a test
```

## Coverage notes

- No coverage figure: there was no local run, and CI publishes no coverage for this module.
- Gaps found by reading the tests:
  - `countdown_from` is never set in any real-DB test (review Issue 1).
  - The `findResolvedIssues` join fields `outcome` and `best_ticket_id` are never checked against PostgreSQL
    (review Issue 3).
  - Deflection is checked only over single-day ranges, never a multi-day sum.

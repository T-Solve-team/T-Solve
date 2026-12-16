# Task 42: Read an issue's security level; the submission carries the scope

**Module:** ticket-repository
**Assignee:** Claude (for Đặng Nhật Minh)
**Status:** evaluating
**Code commit:** default@0dcefb76
**Iteration:** 1

---

## Session 2026-12-16

### Working on: solution-form-scope

- `IssueSecurityLevels` and `JiraRestIssueSecurityLevels` read one issue's `security` field (V1, V2): level, no level, or empty when Jira cannot tell. 2 s to connect and 3 s to read, no retry; the log holds the issue key and the status or error type only.
- `SolutionFormSubmission` carries `solutionScope`; null and COMPANY are refused. The insert stores it and the resubmit `UPDATE` only narrows it to PROJECT (V3; AC-011.3, AC-011.7).
- AC-011.4 needed no code: `Ticket.widenScope` refuses every PROJECT ticket, and `ReviewWholeCompanyIT` covers the approval for the whole company.
- `JiraAppSolutionServiceImpl` passes DEPARTMENT, as before. BUG-495 stays open until jira-app Task 42.

### Deviations from the plan

- The integration test is `SubmittedSolutionScopeIT`, not `SolutionFormScopeIT`: jira-app's `paths` claim `ticket/**/SolutionForm*`, so `trace` found AC-011.7 ambiguous.
- The branch is `fix/KAN-537-jira-app-solution-security-level` (team rule), not `feat/ticket-repository`.

### Verification

- Before the change: 4 of 6 cases of the integration test failed (DEPARTMENT stored, PROJECT expected), and 11 of 23 reader tests.
- First full `mvn verify`: 1 failure, `HttpMetricsLabelIT`, not caused by this task. Logged and fixed as BUG-496 (default@03a3c017).
- Second full run: 151 errors, because Docker Desktop was not running.
- Third full run: `mvn -B -Dapi.version=1.44 clean verify` with `FILE_STORAGE_ENDPOINT=` — 5,087 unit and 1,595 integration tests, 0 failures, `spotless:check` passed, BUILD SUCCESS.
- `sdd.ts trace ticket-repository STORY-011`: AC-011.3, AC-011.4 and AC-011.7 have a test. The command still exits 1 for AC-011.8 to AC-011.10, which are Task 43's.

### Next up

jira-app Task 42 (`finish-security-level`), then Task 43 (`solution-scope-correction`).

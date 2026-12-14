# Task 40: Store the Reporter's email; ReportedIssues for triage

**Module:** tracker
**Assignee:** Đặng Tấn Bình (KAN-543)
**Status:** evaluating
**Iteration:** 3

---

## Session 2026-12-14

### Working on: reporter-email
- `TicketTrackerClient.userEmail` / `JiraClient`: `GET /rest/api/3/user?accountId=…`, `emailAddress`; blank or
  missing, 403, 404 → empty. **Deviation:** 5xx throws `JiraUnavailableException` (as every client read) instead of
  answering empty; `ReporterEmailReader` swallows it, so the job still goes on (AC-011.12).
- `ReporterEmailReader` (job, before search, only while `reporter_email` is null): service account →
  `issueState` reporter → `userEmail` → `storeReporterEmail`. Never throws; logs key and outcome only.
- **Deviation:** `ReportedIssuesAdapter` (integration) delegates to a new tracker service `IssueReporters`
  (`IssueReportersImpl`, repository `findIssueKeysByReporterEmail`, `lower()` both sides) instead of reading the
  tracker repository from `integration` — module boundary, as `KnowledgeGapSolutionLinksAdapter`.
- **No manifest change:** `main` already has `read:email-address:jira`; the local change in the main checkout is
  only the `baseUrl`, which must never be committed.
- Tests: `JiraClientUserEmailTest`, `ReporterEmailReaderTest`, `ReportedIssuesAdapterTest` (new);
  `SuggestionJobServiceImplTest` (+2), `SuggestionResultRepositoryIT` (+1).
- Commit: default@4f99a245.

### Verification
- No local `mvn` (user, 14/12): left to the PR's GitHub CI.

### Blockers
none

### Next up
Task 41: issue-assist-routing

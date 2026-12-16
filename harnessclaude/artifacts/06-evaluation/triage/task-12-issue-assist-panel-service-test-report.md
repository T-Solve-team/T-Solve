# Test Report: triage — Task 12: issue-assist-panel-service

**Date:** 2026-12-15

**Attempt:** 2

**Commands:** `mvn -q test -Dtest='IssueAssistPanelImplTest,IssueAssistServiceImplTest,IssueAssistControllerTest'` in `backend/` · `bun harnessclaude/hooks/sdd.ts trace triage STORY-012` at the project root

## Results
- Total: 36 · Passed: 36 · Failed: 0 · Errors: 0 · Skipped: 0 · Duration: 10.460 s (sum of Surefire suite times).
- Maven exited 0. The selected suites ran 6 panel, 20 shared service and 10 controller cases.
- Typecheck: Maven compilation passed. Lint: Spotless was outside this run because it reads Git history (`backend/pom.xml:239`).

## Coverage
| Metric | Value | Target (from spec) |
|--------|-------|--------------------|
| Traced criteria | 3/3 for the part 1 scope | A named behavior test for every assigned criterion |
| Line and branch coverage | Unmeasured in the targeted test phase | No numeric target specified |

Docker was unavailable. No `*IT` ran locally and **no Task 12 part 1 criterion depends exclusively on an IT**. There is no direct panel IT. `IssueAssistQueryIT` covers the shared visibility predicate, including another reporter’s key (AC-009.5). `WorkspaceJiraSiteIT` covers the shared site lookup and `SuggestionWrongMarkRepositoryIT` checks web mark persistence. These suites provide supporting coverage only. Real database mapping and filtering remain CI checks.

## Acceptance Criteria → Tests
`bun harnessclaude/hooks/sdd.ts trace triage STORY-012` exited 0.

```
  ✓ AC-012.1  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistPanelImplTest.java
  ✓ AC-012.2  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistPanelImplTest.java, backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistServiceImplTest.java
  ✓ AC-012.3  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistPanelImplTest.java
  ! ids in tests but not in the spec: AC-004.5
trace triage (STORY-012): 3/3 acceptance criteria have a test
```

All three IDs have behavior checks within the agreed part 1 scope. No MISSING finding. BUG-472 is Won’t fix by decision. This result does not certify the later STORY-012 actions or extended response. The AC-004.5 warning refers to fe-foundation in `frontend/src/features/triage/pages/TriageHistoryPage.test.tsx:10` and falls outside this review.

- **AC-012.1, AC-012.3** — `IssueAssistPanelImplTest.java:56–88` checks the projected values, absent fields and `/issue-assist/SAM%201%2F2`. Both invocations of `AC_012_1_assistOffPreservesStoredAskedFirst_BUG_474` passed with ASSIST_OFF held constant.
- **AC-012.2** — `IssueAssistPanelImplTest.java:49–54,90–102` checks absence and suppression of a restricted best Ticket. `IssueAssistServiceImplTest.java:223–253` verifies the visible row is reused and both hidden and missing lookups return empty and commit through Spring proxies. All three BUG-473 cases passed. The repository and JDBC connection were mocked.
- `IssueAssistServiceImplTest.java:175–221,264–298` covers the web 404, source filtering and absent-provider default. `IssueAssistControllerTest` adds ten regression cases for the existing web endpoints.

## Failures
No failures or errors in the selected suites.

## Notes
Counts include the shared service and controller suites once. No Jira App tests are counted. Spring started the web test context successfully. Classpath and agent-loading warnings had no effect on the result.

No individual test exceeded five seconds. The local run covered the requested backend classes only. The full suite and JaCoCo verify profile were outside this run. CI results were not inspected.

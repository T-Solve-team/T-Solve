# Test Report: triage — Task 12: issue-assist-panel-service

**Date:** 2026-12-15

**Commands:** `mvn -q test -Dtest='IssueAssistPanelImplTest,IssueAssistServiceImplTest'` · `mvn -q test` (backend) · `bun harnessclaude/hooks/sdd.ts trace triage STORY-012` (root)

## Results
- Total: 21 · Passed: 21 · Failed: 0 · Errors: 0 · Skipped: 0 · Duration: 3.326 s (sum of targeted Surefire suite times).
- 21 passed (4 panel, 17 shared web service). Targeted Maven exit 0. All 10 `IssueAssistControllerTest` regression cases also passed in the wider run.
- Typecheck: Maven compilation passed. Spotless was omitted because its ratchet uses Git (`pom.xml:239`).
- The separate `mvn -q test` run exited 1 after 405.46 s. Surefire reported 5,026 tests, 4,875 passed, 0 assertion failures, 151 errors and 0 skipped. All 102 cases in `vn.tsolve.triage` and the four common configuration cases passed. The totals overlap the targeted run.

## Coverage
| Metric | Value | Target (from spec) |
|--------|-------|--------------------|
| Traced criteria | 3/3, partial behavior for two | Every criterion has a behavior test |
| Line and branch coverage | Unmeasured. The JaCoCo profile reports at verify and was not run. | No numeric threshold specified |

Docker was unavailable. No Failsafe `*IT` classes ran. No AC is IT-only. There is no panel IT. `IssueAssistQueryIT` covers underlying web visibility and `SuggestionWrongMarkRepositoryIT` covers web mark persistence. Neither exercises the panel transaction or its missing actions.

## Acceptance Criteria → Tests
`bun harnessclaude/hooks/sdd.ts trace triage STORY-012` exited 0.

```
  ✓ AC-012.1  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistPanelImplTest.java
  ✓ AC-012.2  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistPanelImplTest.java
  ✓ AC-012.3  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistPanelImplTest.java
  ! ids in tests but not in the spec: AC-004.5
trace triage (STORY-012): 3/3 acceptance criteria have a test
```

All three IDs occur in the panel test. AC-012.1 and AC-012.2 have only partial behavior checks. No test invokes the account-id contract, verifies the full result and both flags, or exercises panel actions and their refusals. The AC-004.5 warning comes from a fe-foundation reference in `frontend/src/features/triage/pages/TriageHistoryPage.test.tsx:10`.

- `IssueAssistPanelImplTest:50–55` stubs a web 404 and checks an empty result. A mock cannot mark a shared transaction rollback-only. The actual boundary needs a Spring integration test.
- Lines 57–79 check the projected fields, empty comment and Ticket, and `/issue-assist/SAM%201%2F2`. Lines 81–93 check suppression of a restricted Ticket. The tests never supply a stored Ask flag independent of the reason.
- The 17 `IssueAssistServiceImplTest` cases cover shared visibility, sources, permissions and web duplicate decisions. They cannot exercise missing methods on `IssueAssistPanel`. AC-012.1 and AC-012.2 remain partially MISSING even with a clean trace.
- The related `IssueAssistQueryIT` and `SuggestionWrongMarkRepositoryIT` require Docker. Neither calls the panel. CI running the existing ITs cannot resolve the missing transaction or contract coverage. `WorkspaceJiraSiteIT` covers the shared site lookup, outside the panel contract.

## Failures
No targeted failures. The wider run reported `Could not find a valid Docker environment` and subsequent Testcontainers initialization or cached Spring context errors. These 13 classes use Docker even though Surefire selects them as `*Test`. Run them in a Docker-enabled CI environment. None of these errors establishes a defect in this feature.

| Affected classes | Setup errors by class |
|---|---|
| `SecurityConfigCsrfOrderTest`, `DevSessionWhoAmITest` | 1, 1 |
| `LogoutControllerTest`, `OperatorSessionTest`, `RoleChangeTest` | 13, 18, 4 |
| `SessionAsyncDispatchTest`, `SessionEndedEventTest`, `SessionRedisDownTest` | 1, 4, 3 |
| `WebSessionFilterTest`, `WorkspaceBindingTest` | 36, 9 |
| `OperatorSignInTest`, `SessionCreationTest`, `SessionReplacedEventTest` | 38, 15, 8 |

## Notes
No targeted case took over five seconds. Counts distinguish the four direct panel checks from shared service regression tests. No Jira App test is counted as triage coverage.

The review uses the checked-out source and the supplied feature scope. No Git operation or independent CI lookup was performed.

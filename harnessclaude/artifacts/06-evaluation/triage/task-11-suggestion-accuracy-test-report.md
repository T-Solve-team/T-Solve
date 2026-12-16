# Test Report: triage — Task 11: suggestion-accuracy

**Date:** 2026-12-15

**Commands:** `mvn -q test -Dtest='SuggestionAccuracyServiceImplTest,SuggestionAccuracyControllerTest'` · `mvn -q test` (backend) · `bun harnessclaude/hooks/sdd.ts trace triage STORY-010` (root)

## Results
- Total: 8 · Passed: 8 · Failed: 0 · Errors: 0 · Skipped: 0 · Duration: 10.692 s (sum of targeted Surefire suite times).
- 8 passed (6 service, 2 controller). Targeted Maven exit 0.
- Typecheck: Maven compilation passed. Spotless was omitted because its ratchet uses Git (`pom.xml:239`).
- The separate `mvn -q test` run exited 1 after 405.46 s. Surefire reported 5,026 tests, 4,875 passed, 0 assertion failures, 151 errors and 0 skipped. All 102 cases in `vn.tsolve.triage` and the four common configuration cases passed. The totals overlap the targeted run.

## Coverage
| Metric | Value | Target (from spec) |
|--------|-------|--------------------|
| Traced criteria | 4/4 | Every criterion has a behavior test |
| Line and branch coverage | Unmeasured. The JaCoCo profile reports at verify and was not run. | No numeric threshold specified |

Docker was unavailable. No Failsafe `*IT` classes ran. No AC relies solely on an IT. There is no STORY-010 IT. `ManagedProjectRepositoryIT` and `SuggestionResultRecordRepositoryIT` cover related access and history queries only. Neither exercises the accuracy projection.

## Acceptance Criteria → Tests
`bun harnessclaude/hooks/sdd.ts trace triage STORY-010` exited 0.

```
  ✓ AC-010.1  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionAccuracyServiceImplTest.java
  ✓ AC-010.2  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionAccuracyServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/controller/SuggestionAccuracyControllerTest.java
  ✓ AC-010.3  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionAccuracyServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/controller/SuggestionAccuracyControllerTest.java
  ✓ AC-010.4  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionAccuracyServiceImplTest.java
  ! ids in tests but not in the spec: AC-004.5
trace triage (STORY-010): 4/4 acceptance criteria have a test
```

All four criteria have behavior checks. AC-010.4 verifies the selected Spring Data method and Project argument. The database predicate itself has no dedicated integration test. The AC-004.5 warning comes from a fe-foundation reference in `frontend/src/features/triage/pages/TriageHistoryPage.test.tsx:10`.

- `SuggestionAccuracyServiceImplTest:46–69` checks all ten points, equality and the rounded two-of-three share. Lines 71–80 check E25. Lines 82–93 verify 403 MSG08 with no results query. Lines 95–104 verify the Project and the two non-null restrictions in the selected repository method. Lines 106–119 cover E26.
- `SuggestionAccuracyControllerTest:39–58` checks the insufficient-data response and rejects a non-manager before service invocation. The service tests cover a manager who does not manage the requested Project.
- `ManagedProjectRepositoryIT` exercises the common manager lookup. `SuggestionResultRecordRepositoryIT` covers history filtering and detail access. Both require Docker. AC-010.4's database behavior remains a test gap even if those ITs pass.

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
No targeted test case took over five seconds. The controller suite includes Spring context startup. The unit results establish service and MVC behavior with a mocked repository.

The review uses the checked-out source and the supplied feature scope. No Git operation or independent CI lookup was performed.

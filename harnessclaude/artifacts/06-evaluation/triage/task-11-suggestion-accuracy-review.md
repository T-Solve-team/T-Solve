---
module: triage
feature: suggestion-accuracy
task: 11
verdict: pass
attempt: 1
date: 2026-12-15
reviewer: "OpenAI Codex gpt-6.3-astra"
iteration: 1
---

# Review: triage — Task 11: Suggestion accuracy by threshold (backend)

## Summary
The checked-out implementation associated with `d7824bce` (PR #526) meets STORY-010. The design at lines 571–576 and 584 resolves the 30-issue minimum by counting only rows with both an answer and a recorded confidence. Both edge cases pass. The hard-coded answer value still agrees with the tracker.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | **AC-010.1** passes. `SuggestionAccuracyServiceImpl.java:21–24,52–76` produces ten exact BigDecimal thresholds from 0.50 through 0.95, includes equality and divides Solved by answered at each threshold with HALF_UP to three decimals. E26 returns zero answered and a null share. **AC-010.2** passes. Lines 46–50 return false with an empty list below 30 eligible rows. E25 checks 29 and 30. |
| Completeness | pass | **AC-010.3** passes. `SuggestionAccuracyController.java:28–35` requires the Project Manager role. The service checks managed public ids before querying, with 403 MSG08 for a non-match. **AC-010.4** passes. `SuggestionResultRecordRepository.java:29–35` restricts the projection to this Project, non-null Reporter answers and non-null confidence. Both the minimum and the figures use that set. |
| Correctness | pass | All eight focused tests passed. The service uses a read-only transaction, carries out the membership check before reading the data and logs no answer or user content. It counts the projected rows in memory as planned. No blocking arithmetic, error handling or data exposure issue found. |
| Integration | pass | The endpoint and DTO match `frontend/openapi/tsolve-api.yaml:3840–3864,6048–6068` and the generated triage client. The tracker stores YES and NO per `AnswerKind.java:10–22` and changeset 087. The shared membership query checks active account, role, Project, Department and manager membership. |

## Traceability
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

## Issues
1. **Low · tracker answer mapping.** `backend/src/main/java/vn/tsolve/triage/service/impl/SuggestionAccuracyServiceImpl.java:25–27,68` uses the literal `"YES"` and says the tracker has no enum. `AnswerKind.SOLVED.storedAnswer()` now exists and returns the same value. Use it and remove the stale comment so the two readers cannot drift.
2. **Low · database test gap.** `backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionAccuracyServiceImplTest.java:95–104,121–124` verifies delegation to the correct derived query using prefiltered rows. Add a repository IT with another Project, a null answer and a null confidence alongside 29 qualifying rows. Confirm those exclusions and the 30th qualifying row against the real schema.

## Test Report
`mvn -q test -Dtest='SuggestionAccuracyServiceImplTest,SuggestionAccuracyControllerTest'` in `backend/` exited 0. 8 passed (6 service, 2 controller), 0 failures, 0 errors, 0 skipped. No AC relies solely on an IT. There is no STORY-010 IT. `ManagedProjectRepositoryIT` and `SuggestionResultRecordRepositoryIT` cover related access and history queries only. Neither exercises the accuracy projection. The broader `mvn -q test` run had 151 Docker setup errors outside triage, with all 102 triage-package cases passing. See the [test report](task-11-suggestion-accuracy-test-report.md).

# Test Report: knowledge-gap — Task 7: kg-list-api

**Date:** 2026-12-10
**Commands:** `D:\apache-maven-3.9.9\bin\mvn.cmd -B verify` in `backend/` (surefire, failsafe, spotless:check)

## Results
- Unit (surefire): 4037 run, 0 failed, 0 skipped. IT (failsafe): 1352 run, 0 failed, 0 skipped.
- Spotless: pass. Build: SUCCESS (exit 0).
- Task 7 classes: KnowledgeGapQueryServiceImplTest 23, KnowledgeGapControllerTest 23, KnowledgeGapListIT 7 — all pass.

## Coverage
Not measured (no coverage command in the card; the spec sets no threshold).

## Acceptance Criteria → Tests
`sdd.ts trace knowledge-gap STORY-003`: 8/11. Covered: AC-003.1, .2, .3, .4, .6, .7, .8, .10. Uncovered AC-003.5, .9,
.11 are Task 8.

## Failures
None.

## Notes
- The scope and filter JPQL is proven only by KnowledgeGapListIT; `departmentId=<uuid>` is not exercised there (review
  Issue 2).
- No flaky or skipped tests seen.

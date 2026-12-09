# Test Report: knowledge-gap — Task 6: kg-grouping

**Date:** 2026-12-10
**Commands:** `mvn -B spotless:check verify -Dtest=GapGroupJobHandlerTest,GapGroupingServiceImplTest,GapTitleTest -Dit.test=GapGroupingIT -Djacoco.skip=true` (in `backend/`, Maven 3.9.9; log outside the repo)

## Results
- Spotless: pass.
- Unit: `GapGroupingServiceImplTest` 5, `GapGroupJobHandlerTest` 3, `GapTitleTest` 4 = 12 run, 0 failures, 0 errors.
- IT: `GapGroupingIT` 9 run, 0 failures, 44 s. BUILD SUCCESS (exit 0, 1 min 10 s).
- Full suite not re-run: the card gives the developer's local result and PR CI runs `mvn verify`. The worktree was clean at `2a7f9ea6`.

## Acceptance Criteria -> Tests
`sdd.ts trace knowledge-gap STORY-002`: 9/9 covered (AC-002.1 to .9). Edge 5, 6, 7, 8, 9, 10, 11, 12, 13, 39, 40 have named tests.

## Failures
None.

## Notes
- `GapGroupingIT` is slow (JobRunr retry timing, awaits of 45 s and 75 s); passed in one run, no flip seen.
- The developer reported "IT 13"; the class I ran has 9 tests (the 13 probably counts other IT classes).
- No skipped tests. Coverage not measured (spec sets no threshold).

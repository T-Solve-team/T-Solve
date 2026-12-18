# Test Report: project-integration — Task 26: project-retired-code-removal

**Date:** 2026-12-17
**Commands:** `mvn -o verify` (project, tracker, chatbot unit tests plus project ITs) · `npm run typecheck` · `npm run lint` · `npm run generate:api` · `npx vitest run src/features/jira-integration src/features/audit-log src/shared`

## Results
- Backend: surefire 1257 passed, failsafe 59 passed, 0 failed, 0 skipped. BUILD SUCCESS.
- Frontend: typecheck pass, lint pass, `generate:api` leaves no diff.
- Vitest: 28 files passed; `catalog.test.ts` and `wordDiff.test.ts` hit the 10 s `beforeAll` timeout under Maven load. Both pass on a rerun (244 tests).

## Acceptance Criteria → Tests
`sdd.ts trace project-integration STORY-001`: 7/7 acceptance criteria have a test.

## Notes
The `beforeAll` timeout comes from importing all MSW handlers while Maven used the CPU. It is the same unrelated timeout the developer saw.
Coverage was not run; the spec sets no threshold for this deletion task.

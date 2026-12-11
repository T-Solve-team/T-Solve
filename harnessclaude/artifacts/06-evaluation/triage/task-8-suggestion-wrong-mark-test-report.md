# Test Report: triage — Task 8: suggestion-wrong-mark (attempt 1)

**Date:** 2026-12-11
**Range:** monorepo, squash commit `63e6137e` (PR #468), `63e6137e^..63e6137e`. Current `main` (`2a667571`) was read for later changes to the same files.
**How verified:** per the team rule "verify through CI, not locally" (dispatcher instruction), the reviewer did **not** run Maven or npm locally. The evidence is GitHub CI plus the reviewer's trace run.

**Commands run by the reviewer:**
- `bun harnessclaude/hooks/sdd.ts trace triage STORY-008` (exit 0, 7/7)

## Results

| Run | Result |
|-----|--------|
| PR #468 CI (head before squash) | 15 checks SUCCESS, 1 skipped, 0 failed. Covers backend `mvn verify` (Surefire unit part, Failsafe/Testcontainers IT parts, `spotless:check`) and the frontend checks (`format:check`, `lint`, `typecheck`, `test`, `build`, `generate:api` with no diff) |
| `main` CI after #511 | green |
| Trace `triage STORY-008` | 7/7 acceptance criteria have a test |

Feature tests in the range (counted by reading the code; they are part of the CI runs above):

| Class | Kind | Tests | Criteria / edge cases named |
|-------|------|-------|-----------------------------|
| `triage/service/impl/WrongMarkServiceImplTest` | unit (Mockito) | 13 | AC-008.1, 008.2, 008.4, 008.5, 008.6; E13, E14, E15, E16 |
| `triage/controller/IssueAssistControllerTest` (wrong-mark cases) | `@WebMvcTest` | 5 | AC-008.1, 008.4, 008.5, 008.6; E13; 401 without a session |
| `triage/repository/SuggestionWrongMarkRepositoryIT` | IT (`TwoTenantDatabases`) | 5 | AC-008.1, 008.3, 008.4, 008.6; E13, E14, E16; BUG-437 |
| `review/service/impl/NeedsUpdateSignalServiceImplTest` (modified) | unit | 1 changed | stand-in replaced by a lambda after the class was deleted |

## Traceability

```
  ✓ AC-008.1  backend/src/test/java/vn/tsolve/triage/service/impl/WrongMarkServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/controller/IssueAssistControllerTest.java, backend/src/test/java/vn/tsolve/triage/repository/SuggestionWrongMarkRepositoryIT.java
  ✓ AC-008.2  backend/src/test/java/vn/tsolve/triage/service/impl/WrongMarkServiceImplTest.java
  ✓ AC-008.3  backend/src/test/java/vn/tsolve/triage/repository/SuggestionWrongMarkRepositoryIT.java
  ✓ AC-008.4  backend/src/test/java/vn/tsolve/triage/service/impl/WrongMarkServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/controller/IssueAssistControllerTest.java, backend/src/test/java/vn/tsolve/triage/repository/SuggestionWrongMarkRepositoryIT.java
  ✓ AC-008.5  backend/src/test/java/vn/tsolve/triage/service/impl/WrongMarkServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/controller/IssueAssistControllerTest.java
  ✓ AC-008.6  backend/src/test/java/vn/tsolve/triage/service/impl/WrongMarkServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/controller/IssueAssistControllerTest.java, backend/src/test/java/vn/tsolve/triage/repository/SuggestionWrongMarkRepositoryIT.java
  ✓ AC-008.7  frontend/src/features/triage/pages/IssueAssistPage.test.tsx
  ! ids in tests but not in the spec: AC-004.5
trace triage (STORY-008): 7/7 acceptance criteria have a test
```

The `AC-004.5` warning comes from `ai/service/impl/SolutionAiServiceImplTest.java`, which belongs to another module and is outside this task. AC-008.7 belongs to Task 10 (issue-assist-screen).

## Coverage

No coverage tool is configured (no JaCoCo). By reading the code, the tests exercise every branch of `WrongMarkServiceImpl.mark`:
- the reason missing, empty or unknown
- OTHER with null, empty or blank text
- 500 and 501 characters
- no result row
- a non-UUID user
- a caller who is not a Resolver
- a null solution
- an earlier mark
- the unique-key race
- the success path with two Tickets and one Wiki page

The IT also covers the database checks: the unique key and the OTHER-without-text check constraint.

Not exercised:
- **Text length with supplementary characters.** No test sends emoji or other characters outside the BMP (review Issue 1).
- **E17 in triage.** No triage test runs a real after-commit listener for the event. ticket-review's `NeedsUpdateSignalIT` covers the `AFTER_COMMIT` handling of `SuggestionMarkedWrongEvent` (review Issue 3).
- **Sources with no usable Ticket.** No test has a solution present but no Ticket UUID in `sources_used`, for example only Wiki sources or non-UUID ids. The code answers 409 MSG06.

## Defects

- **BUG-437** (High, Fixed in PR #468): `SuggestionWrongMarksImpl` compared ticket-review's internal `ticket_id` with the stored `public_id`. Regression test: `SuggestionWrongMarkRepositoryIT.countsMarksByTheTicketsInternalIdAsReviewPassesIt_AC_008_3_BUG_437`.
- No new defect is logged by this review. Review Issue 1 (the UTF-16 length check) is a candidate bug against AC-008.5 if the owner decides to fix it.

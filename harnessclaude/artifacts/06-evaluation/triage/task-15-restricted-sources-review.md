---
module: triage
feature: restricted-sources
task: 15
verdict: pass
attempt: 1
date: 2026-12-22
reviewer: "Claude Opus 5.6 (inline review)"
iteration: 1
---

# Review: triage — Task 15: Keep restricted Solutions out of the answer (KAN-538, BUG-485, BUG-486)

## Summary

Squash commit `d6b7775c` (PR #576) does what AC-005.15 and AC-009.12 ask for. A PROJECT-scope Ticket is dropped before the prompt is built unless the best Ticket is itself PROJECT, and Issue Assist returns a null suggested solution to a viewer who is neither a Resolver nor a Project Manager of the Project. The same PR closes the older-data path (BUG-527): the tracker checks the stored sources again before it posts. No critical or major issue.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-005.15: `SuggestionGenerator.sources` filters before both the prompt and the returned sources, so neither the model nor the `IssueSuggestion` gets the text. A dismissed Possible duplicate therefore holds no restricted text either. With a restricted best Ticket the sources stay and the reason is RESTRICTED_SOURCE, so nothing is posted. AC-009.12: `canReadSolution` hides the text by the Tickets' current scope and the viewer's Project roles. |
| Completeness | pass | Both criteria have tests that name them; BUG-485, BUG-486 and BUG-527 each have a test. |
| Correctness | pass | CI run 50500499314 of PR #576 is green; see the test report. |
| Integration | pass | A Published PROJECT Ticket opens only for a Resolver or Project Manager of its Project (ticket-repository AC-008.1), and retrieval offers one only to its own Project, so a viewer refused the text also gets the Ticket counted as restricted. The Issue Panel detail does not carry the text. The screen already shows "—" for a null solution. |

## Traceability

```
  ✓ AC-005.3  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java
  ✓ AC-005.4  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java
  ✓ AC-005.5  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java
  ✓ AC-005.6  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java
  ✓ AC-005.7  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java
  ✓ AC-005.8  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java
  ✓ AC-005.11  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java, backend/src/test/java/vn/tsolve/common/config/TriagePropertiesTest.java
  ✓ AC-005.12  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java
  ✓ AC-005.13  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java
  ✓ AC-005.14  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java
  ✓ AC-005.15  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java
  ✓ AC-009.1  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/controller/IssueAssistControllerTest.java, backend/src/test/java/vn/tsolve/triage/repository/IssueAssistQueryIT.java
  ✓ AC-009.2  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/repository/IssueAssistQueryIT.java
  ✓ AC-009.3  backend/src/test/java/vn/tsolve/triage/repository/IssueAssistQueryIT.java
  ✓ AC-009.4  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/controller/IssueAssistControllerTest.java, backend/src/test/java/vn/tsolve/triage/repository/IssueAssistQueryIT.java
  ✓ AC-009.5  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/repository/IssueAssistQueryIT.java
  ✓ AC-009.6  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/controller/IssueAssistControllerTest.java
  ✓ AC-009.7  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/controller/IssueAssistControllerTest.java
  ✓ AC-009.8  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistServiceImplTest.java
  ✓ AC-009.9  frontend/src/features/triage/pages/IssueAssistPage.test.tsx, frontend/src/features/triage/hooks/issue-assist-filters.test.ts
  ✓ AC-009.10  frontend/src/features/triage/pages/IssueAssistPage.test.tsx
  ✓ AC-009.11  frontend/src/features/triage/pages/IssueAssistPage.test.tsx
  ✓ AC-009.12  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/repository/IssueAssistQueryIT.java
  ! ids in tests but not in the spec: AC-004.5
trace triage (STORY-005, STORY-009): 23/23 acceptance criteria have a test
```

## Issues

None blocks the verdict.

1. **Low: dropped Tickets are not replaced.** `SuggestionGenerator.java` takes the nearest `MAX_SOURCES` hits first and removes the restricted ones after. An answer can then use fewer Tickets than are available. AC-005.15 does not ask for a refill, so this is a note, not a defect.
2. **Low: the viewer is not told why the solution is empty.** The screen shows "—" plus the restricted source count. Task 15 states that the screen does not change.

## Assumptions made

- CI is the test evidence (project rule); nothing was run locally.
- The review was written inline, not by the separate reviewer subagent. It judges from the spec, the code and the CI logs.
- Comments already posted to Jira before the fix are out of scope, as the BUG-527 row says.
- `artifacts/05-implementation/triage/` has no session log for this task; the commit and PR #576 were used instead.

## Test Report

See `task-15-restricted-sources-test-report.md`.

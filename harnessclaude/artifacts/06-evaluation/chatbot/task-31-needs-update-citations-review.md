---
module: chatbot
feature: needs-update-citations
task: 31
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 4
currentIteration: 4
---

# Review: chatbot — Task 31: Solutions in Needs update with a warning (STORY-019, search STORY-010)

## Summary
Squash `97548fa3` (PR #432, KAN-504), judged against the current code on `chore/KAN-504-chatbot-evaluate`
(= origin/main) and the current spec. Every covered criterion (chatbot AC-019.1-019.6, search AC-010.2 and AC-010.3)
is implemented and has a test that names it. No Critical or High finding. Tests were not run locally (user rule);
verified on CI (see Test Report).

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `SolutionRetrievalRepository.nearest` now selects `t.status` and filters `t.status IN ('PUBLISHED','NEEDS_UPDATE')`; `nearestInProjectDepartment` still `t.status = 'PUBLISHED'` (AC-019.5). `RetrievedSolution.status` -> `ChatbotSource.of` -> `CitedSolution.status` (AC-019.1). `ChatbotSource.of(RetrievedTicketSolution)` sets `"PUBLISHED"`. The prompt text built in `ChatbotSource.of` has no status mark (AC-019.2). `chat_message.citations` stores the status as at answer time and `ChatbotConversationServiceImpl.readCitations` reads it back as stored, not from the live ticket (AC-019.3). A stored citation without `status` gets `PUBLISHED` from the `CitedSolution` compact constructor (AC-019.4). |
| Completeness | pass | 15/15 criteria of STORY-019 (chatbot) and search STORY-010 have tests. The Solution scope filter (`t.solution_scope <> 'PROJECT'`, search AC-010.3) is present on current main and tested. |
| Correctness | pass | CI green on PR #432 and on main. Dedupe key (`ChatbotRetrieval.key`) ignores status, so a Needs update duplicate of a Published Solution is dropped by rank order only; consistent with AC-005.2. `TicketSolution.tsx` renders the tag as an inline span right after "Solution from a ticket" and the warning `Alert` above the `<dl>` sections; `PUBLISHED` renders neither. |
| Integration | pass | `CitedSolution.status` is required with enum `PUBLISHED | NEEDS_UPDATE` in `tsolve-api.yaml`; generated client and MSW data carry it. Jira App path unchanged (Published only). |

## Traceability
```
chatbot STORY-019:
  AC-019.1  ChatbotRetrievalTest, CitationsTest
  AC-019.2  CitationsTest
  AC-019.3  ChatbotConversationStoreIT
  AC-019.4  CitationsTest, ChatbotConversationStoreIT
  AC-019.5  CitationsTest
  AC-019.6  frontend/src/features/chatbot/components/TicketSolution.test.tsx
search STORY-010:
  AC-010.1-010.5 all covered (SolutionRetrievalRepositoryIT, SolutionRetrievalImplTest)
trace search (STORY-010): 5/5 acceptance criteria have a test
trace chatbot (STORY-019): 6/6 (the combined run reported 15/15 with chatbot STORY-010)
note: "ids in tests but not in the spec: AC-001.79" (a test id with no spec criterion; not part of this task)
```

## Issues
No blocking issue. Non-blocking:
1. `CitedSolution.status` is a free `String`, not an enum (`CitedSolution.java`). A stored citation with an unknown
   status would reach the client against an enum contract. Only the code writes it, so no real path today; an enum
   with a `PUBLISHED` default would close it.
2. AC-019.6 tests check the tag and warning in the `TicketSolution` unit; no test checks the tag sits on the
   "[n] Solution from a ticket" line inside `CitationList`. By reading the markup (inline span after the line text)
   it does.

## Test Report
Not run locally. Verified on CI: PR #432 all checks SUCCESS (backend unit, it-keycloak-a/b, it-other-a/b,
frontend-tests 1-4/4, frontend-checks); main CI at `d9416c81` SUCCESS. See `task-31-needs-update-citations-test-report.md`.

## Assumptions made
- Judged search AC-010.3 against the current spec and code, where the Solution scope filter now exists (the task text
  said it waited for ticket-repository STORY-011).
- Treated the free-string `status` as acceptable because the spec fixes the values but not the Java type.

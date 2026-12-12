---
module: knowledge-gap
feature: kg-adapter-solution-links
task: 23
verdict: pass
attempt: 1
date: 2026-12-11
reviewer: Claude (harnessclaude-reviewer)
iteration: 1
---

# Review: knowledge-gap — Task 23: Adapter — Solution links (with BUG-444)

Range: `origin/main...HEAD` of `feat/KAN-552-knowledge-gap-solution-links-adapter` (PR #518, commit 41536114).

## Summary
The port moves out of ticket into `vn.tsolve.integration.KnowledgeGapSolutionLinksAdapter`. Ticket's read is renamed
`SolutionUses.publishedTitle(accountId, ticketId)`. The body is unchanged: `findForReviewDetail` (internal or public id),
then Published only, then `openAccess.mayOpen`. Verdict is APPROVE: no blocking finding. One Medium, a stale ticket-repository
spec, needs a follow-up. It does not block this PR.

Checks I ran:
- `grep vn.tsolve.knowledgegap` under `vn.tsolve.ticket` (main): 0 hits. The ticket → knowledge-gap edge is gone, so the
  ticket → knowledge-gap → chatbot → ticket cycle is broken (backend/AGENTS.md "No cycles between modules").
- `GapSolutionLinks` implementers in main: only `KnowledgeGapSolutionLinksAdapter` (`@Component`). It takes the single
  `SolutionUses` bean, and `SolutionUseServiceImpl` is its only implementer. `GapPorts` reads it through `ObjectProvider`
  (`GapPorts.java:62`). So there is exactly one production bean. `GapPortsBootIT` asserts `singleElement` is the adapter.
- Old `solution(...)` callers on ticket: none. The only callers are `GapPorts:63` and `KnowledgeGapCommandServiceImpl:166`, and both go
  through the knowledge-gap port. The only `SolutionUses` users are the adapter and `SolutionUseIT`.
- The body diff is a rename of the method and its parameter only. The Published and `mayOpen` filters are untouched.
- The adapter sits in `integration/` beside the other adapters. It is the one place allowed to import both modules (OD7-A, OD8-A).
- The BUG-444 row in `docs/bug-log.md` has 14 cells matching the header (ID … Notes). It has Status Fixed, Jira KAN-552, Fixed in
  branch, and a Test named with the bug id. The note says no architecture test catches cycles yet, which is honest.
- tasks.md Task 23 carries the "Update 11/12" note. `progress.json` has the feature at `evaluating`.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-005.1 title of an openable Published Solution and AC-005.3 empty otherwise, both through the adapter |
| Completeness | pass | Task 23 files exist (adapter and test). OD7/OD8-A met. BUG-444 logged |
| Correctness | pass | Unit run 46/46. The author reports 12/12 ITs locally. CI ITs were pending when I looked |
| Integration | pass with Medium | Wiring proven by `GapPortsBootIT`. ticket-repository spec still names the old method (finding 1) |

### Stage 1: spec compliance
| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | knowledge-gap AC-005.1 (title of a Solution the Account may open) | PASS | Adapter `:24-26`; `KnowledgeGapSolutionLinksAdapterTest.returnsTheTitleOf…_AC_005_1`; `SolutionUseServiceTest` |
| 2 | knowledge-gap AC-005.3 (empty for one it cannot open) | PASS | `…returnsEmptyForASolutionTheAccountCannotOpen_AC_005_3`; `omitsAnInaccessible…_AC_014_6`; `GapPortsBootIT` |
| 3 | ticket-repository AC-014.6 (Published and openable only; internal or public id) | PASS | `SolutionUseServiceImpl.publishedTitle`; `SolutionUseIT.returnsScopedPublishedTitlesForEitherId_AC_014_6` |
| 4 | ticket-repository AC-008.1 (openable rule) | PASS | Unchanged `openAccess.mayOpen` |

## Traceability
`sdd.ts trace knowledge-gap STORY-005`: AC-005.1 and AC-005.3 are both covered (✓), including the new
`integration/KnowledgeGapSolutionLinksAdapterTest.java`.

## Issues

Medium
1. `harnessclaude/artifacts/03-modules/ticket-repository/spec.md:335` (AC-014.6) and `:425-426` (Interface Contracts) still say
   `GapSolutionLinks.solution(accountId, solutionId)` is exposed by ticket. The code now exposes `SolutionUses.publishedTitle`.
   The tests keep the `AC_014_6` tag, so the contract and the code have drifted. Fix: a spec change by the ticket-repository owner (Đặng Nhật Minh)
   through plan Change Mode. Reword AC-014.6 and the interface block to `SolutionUses.publishedTitle`, read by the knowledge-gap adapter,
   then re-approve. This cannot be done in this PR without relocking ticket-repository's code. I did not make this a blocker because behaviour
   is unchanged and the knowledge-gap plan already records the move.

Low
2. `KnowledgeGapSolutionLinksAdapterTest.java:42-50` (`…_BUG_444`) checks only the interfaces that `SolutionUseServiceImpl` implements. It would
   not catch a knowledge-gap import added elsewhere in ticket, which is the actual cycle. Fix (optional, own task): a small ArchUnit or
   source-scan rule for ticket → knowledge-gap, as the BUG-444 note already suggests.
3. `SolutionUses.java` (`publishedTitle` Javadoc) says "internal or public UUID", but the parameter is named `ticketId`. This is clear enough. No change needed.

## Test Report
Command: `D:\apache-maven-3.9.9\bin\mvn -q -o test -Dtest=KnowledgeGapSolutionLinksAdapterTest,SolutionUseServiceTest,GapPortsTest`
(spotless skipped for the unit run; I ran no ITs, as instructed).
Result: exit 0. `KnowledgeGapSolutionLinksAdapterTest` 3/3, `SolutionUseServiceTest` 31/31, `GapPortsTest` 12/12, no failures.
CI on PR #518: `frontend`, `changes`, `gitleaks` and `pr-title` pass. The backend-tests jobs were pending at review time, so confirm they are green before merge.
Status: I propose `passing` for `kg-adapter-solution-links`. I did not change it, because the card did not ask me to.

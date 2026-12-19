---
module: tracker
feature: answer-tokens
task: 42
verdict: pass
attempt: 1
date: 2026-12-16
reviewer: harnessclaude-reviewer
iteration: 3
---

# Review: tracker — Task 42: Answer tokens and links

## Summary
Independent evaluation of KAN-543 (PR #556, squash commit 99e295df on main) against `artifacts/03-modules/tracker/spec.md`. The edge rows come from `04-plans/tracker/iteration-3/design.md`. I judged from the spec, the diff, the tests and CI only. `AnswerTokens.issue` creates two tokens from 32 `SecureRandom` bytes each (base64url, no padding, 43 chars) and stores only their SHA-256 hex. It replaces a leftover pair only while no comment exists. `find` rejects a malformed token without a database read. `claim` marks the token used and expires its sibling. `expireAll` expires all unused tokens. `Issued.toString` hides the tokens, and no exception carries one. `AnswerLinkBuilder` builds `<site origin>/answer/<token>` from `TSOLVE_SITE_ORIGIN_TEMPLATE` and the bound Workspace's site name. A missing template fails and is logged once (E119). This meets TR3 and AC-017.5. Verdict: pass, with one informational concurrency finding.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | TR3 (≥128-bit random, hashed, single use, both expire) and AC-017.5 (hash only, never logged) hold |
| Completeness | pass | AnswerTokensTest (5 methods / 11 runs) and AnswerLinkBuilderTest (5). Trace: STORY-016 + STORY-017 12/12 |
| Correctness | pass | CI green. One informational race finding (below), which does not corrupt data |
| Integration | pass | Used by the poster (Task 43), the answer service (Task 44) and status changes (Task 47) |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace tracker STORY-016 STORY-017`:
```
trace tracker (STORY-016, STORY-017): 12/12 acceptance criteria have a test
  ✓ AC-016.1 … AC-016.6 (as for STORY-016)
  ✓ AC-017.1  IssueAnswerServiceImplTest, IssueAnswerControllerTest, SuggestionResultRepositoryIT
  ✓ AC-017.2  IssueAnswerServiceImplTest
  ✓ AC-017.3  IssueAnswerReasonTest, IssueAnswerControllerTest, SuggestionResultRepositoryIT
  ✓ AC-017.4  IssueAnswerServiceImplTest, IssueAnswerControllerTest, SuggestionResultRepositoryIT
  ✓ AC-017.5  AnswerTokensTest, IssueAnswerServiceImplTest, IssueAnswerControllerTest, IssueAnswerTokenRepositoryIT
  ✓ AC-017.6  IssueAnswerServiceImplTest
```
Ids in tests but not in the spec (outside these tasks): AC-001.72, AC-002.13, AC-002.16, AC-005.11, AC-010.13, AC-022.5, AC-022.7.

## Issues
1. **Informational**: two tabs at the same moment can deadlock, and the losing request gets a 500, not "the earlier answer" (edge row 109).
   - Where: `backend/src/main/java/vn/tsolve/tracker/service/impl/AnswerTokens.java:88-94`.
   - What happens: tab A claims SOLVED (row lock on SOLVED) while tab B claims NOT_SOLVED (row lock on NOT_SOLVED). Each then runs `expireSiblings` on the row the other has locked, so PostgreSQL aborts one transaction (40P01). Data stays correct (one answer, nothing recorded by the loser), but the loser's `answer()` propagates a lock exception, so the page shows an error, not the earlier answer. `claimsATokenOnceAndExpiresItsSibling_E109` and `theSecondTabGetsTheEarlierAnswer_E109` are sequential or mocked.
   - Suggested fix: serialize on the suggestion row first. For example, run the conditional `recordAnswer` (where `reporter_answer is null`) before the token claim and treat 0 as "already answered". Or lock both tokens in a fixed order (`select … for update order by id`). Optionally map a lock failure to the earlier-answer view.

## Assumptions made
- Test evidence is the CI of PR #556 (the project rule forbids a local Maven build). The code of these files is the same on the evaluated checkout as in 99e295df.
- Coverage: the spec sets no threshold. CI publishes none, so none is reported here. The developer's commit message claims 98% instruction and 100% branch unit coverage of the changed lines; I did not verify this. Open judgment call: is that acceptable without a measured report?
- Task 46 (web answer page) is out of scope. The page parts of AC-017.3 and AC-017.4 ("the answer page SHALL show …") are judged only as far as the API supports them.

## Test Report
CI run 49369981732: every backend job passed (unit 5003/0, IT shards 37 + 31 + 438 + 1067 / 0 failures, spotless clean), and frontend and gitleaks passed. See `task-42-answer-tokens-test-report.md`.

# platform-console Task 10 (10a): Sign-up site-name check (KAN-590)

Story: STORY-002. Branch: `feat/KAN-590-platform-console-signup-site-check`. PR #632. Review: APPROVE (0 blockers).

## Hand-off (Task 10a)
1. done: site-name check endpoint + `SiteNameRule` + limiter + index C006, tests 4+3+1+1, review APPROVE, CI green.
2. open: Task 10b (KAN-592) submit and hold; spec table wording follow-up (token in header `X-Signup-Token`, not body); review nits left (second `WorkspaceSignupRepository` bean in `SignupCodeConfig`, `@Size(max=100)` 400 not in contract, limiter-mock comment, dto vs schema name).
3. next: 10b after merge, branch from main.
4. branch: `feat/KAN-590-platform-console-signup-site-check`.
5. PR: #632.

## Hand-off (Task 10b, KAN-592)
1. done: Task 10b submit and hold (POST /api/v1/signups, 11 tests), review pass with notes, 9 production files accepted; feature `signup-submit` passing.
2. open: reviewer's non-blocking findings 2-6 and Q2, Q3, Q9 wording, E14 row wording, AC-002.8 wording go to the next spec-change round; approve-vs-replace race goes to Task 13.
3. next: Task 11 (emails; swaps the stand-in received mail in `SignupServiceImpl` with a one-line change), then Task 12/13.
4. branch: `feat/KAN-592-platform-console-signup-submit`.
5. PR: not opened yet.

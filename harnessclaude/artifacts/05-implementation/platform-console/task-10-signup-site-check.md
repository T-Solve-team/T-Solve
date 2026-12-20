# platform-console Task 10 (10a): Sign-up site-name check (KAN-590)

Story: STORY-002. Branch: `feat/KAN-590-platform-console-signup-site-check`. PR #632. Review: APPROVE (0 blockers).

## Hand-off (Task 10a)
1. done: site-name check endpoint + `SiteNameRule` + limiter + index C006, tests 4+3+1+1, review APPROVE, CI green.
2. open: Task 10b (KAN-592) submit and hold; spec table wording follow-up (token in header `X-Signup-Token`, not body); review nits left (second `WorkspaceSignupRepository` bean in `SignupCodeConfig`, `@Size(max=100)` 400 not in contract, limiter-mock comment, dto vs schema name).
3. next: 10b after merge, branch from main.
4. branch: `feat/KAN-590-platform-console-signup-site-check`.
5. PR: #632.

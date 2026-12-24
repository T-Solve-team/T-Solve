# platform-console Task 13 — Review Sign-ups API (KAN-596)

STORY-004, STORY-005 · Iteration 1 · `feat/KAN-596-platform-console-signup-review` · `signup-review-api` in-progress

## Hand-off (Task 13)
1. `SignupReviewServiceImpl.approve` claims in one transaction, calls `WorkspaceProvisioning.create` with none open, then settles. A claim or a restore each raises `version`, so a client must reload after a 502 (BUG-541, fixed in `SignupsPage`).
2. If the timeout job restored the claim while `create` was still running, a late success still approves the Sign-up, so the Workspace is not lost.
3. `params.step` is the platform step as text, `0` for a refused rule, `unknown` for any other failure. `params.taken` comes from a catalog lookup.
4. `POST /signups/{id}/reject` now answers 200 `{emailQueued}` instead of 204, so the Console can show "The email could not be queued." (AC-003.4).
5. `ConsolePaths` entries may hold a `{name}` segment. The three Sign-up routes are listed; the Workspace action routes of BUG-539 are not.
6. The planned `ConflictException` was not needed: `SignupProblem` holds the 409 and 502.

## Open
- BUG-542: the 409 text has no wording for a replaced or again pending Sign-up; the spec must give it.
- A `create` that runs past the timeout after its catalog row exists, and then fails, leaves the Sign-up APPROVED without a Workspace: the job approved it as AC-004.7 says.

## Checks (2026-12-22)
- `npm run generate:api`, `npm run typecheck`, `mvn spotless:apply` ran locally. Tests run in CI.

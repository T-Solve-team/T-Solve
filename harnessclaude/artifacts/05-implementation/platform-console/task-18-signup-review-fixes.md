# platform-console Task 18 — Sign-up review fixes (KAN-601)

STORY-004 · Iteration 1 · `fix/KAN-601-platform-console-signup-review` · `signup-review-fixes` in-progress

## Hand-off (Task 18)
1. Code written: `SignupReviewServiceImpl` keeps an unfinished Workspace provisioning, and the timeout run restores the Sign-up (not a missing Workspace row); `SignupProblem` names the refused fields; the Console shows the 409 texts (`signupDecisionConflictResponse.ts`, `SignupsPage.tsx`). BUG-542 row set to Fixed. All Task 18 tests pass; trace covers AC-004.4, .5, .6, .7, .10 (90/90). Nothing committed or pushed.
2. Files: 16 changed (+367 / -45), main ones `SignupReviewServiceImpl`, `SignupProblem`, `SignupReviewServiceImplTest`, `tsolve-api.yaml`, `signup-review.ts`, `SignupsPage.tsx`, `mocks/handlers.ts`, `catalog.ts`, `docs/bug-log.md`, plus six QA test files.
3. Checks: `mvn spotless:check test` 5498 / 0 failures; area ITs 36 / 0 (run with `-Dtest=NONE`, combined `mvn verify` stopped for low memory); format:check, lint, typecheck, vitest 306 passed, build, generate:api no diff all clean; trace platform-console 90/90. Full suites: CI on the PR.
4. NEEDS CLARIFICATION: none.
5. Reviewer to check: PR #686 is open (CI running) and BUG-542 "Fixed in" names it; a refusal code the web catalog lacks falls back to the rule sentence or MSG06 (no test); trace warns about ids in tests but not in the spec: AC-001.61, AC-013.13, AC-013.20, AC-013.6. Accepted by Hiếu (not a design edge): a late `create` failure leaves the Sign-up APPROVED only if it happens after the first Admin is recorded; AC-004.7 does not say this. The rare window: create records the first Admin, then fails while the timeout check approves; the Sign-up stays APPROVED with a removed Workspace.

## Proposed commits
1. `test(platform-console): cover unfinished workspaces, field refusals and 409 texts (KAN-601)`, body `STORY-004`, QA tests only.
2. `fix(platform-console): keep unfinished workspaces provisioning and name refused fields (KAN-601)`, body `STORY-004`, the rest. Commit 1 alone has failing tests until commit 2.

## Notes
- If the Workspace row disappears between the two catalog reads of `reconcile`, the empty `find` counts as "not approved": the run logs the ERROR and leaves the row; the next run restores it.
- The short window from the QA hand-off ("create records the first Admin, then fails and undoes while the check approves") is unchanged; the spec does not name it.

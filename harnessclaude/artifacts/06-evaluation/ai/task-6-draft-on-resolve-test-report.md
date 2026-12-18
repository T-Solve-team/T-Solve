# Test report: ai — Task 6: draft-on-resolve (attempt 1, 2026-12-09)

No test was run locally (user rule: tests are verified on CI).

## Evidence
- PR #450, squash `a07d2f33`: CI passed. `gh pr checks 450`: backend-tests `unit` 2m49s, `it-keycloak-a`, `it-keycloak-b`, `it-other-a`, `it-other-b` all pass; gitleaks and pr-title pass.
- `main` CI at `35c1ae83` (current origin/main, includes the squash): success.
- Later commits to `backend/src/{main,test}/java/vn/tsolve/ai` after a07d2f33: none.

## Tests for this task
- `DraftOnResolveTest` (4 test methods, the second parameterised over 3 outcomes): `AC_006_1_...`, `AC_006_2_...` (x3), `AC_006_3_...`, `AC_006_4_...`.
- Run in the `unit` part (`*Test`, no Docker).

## Coverage
Not measured in this review (no local run). Every branch of `draftOnResolve` is asserted: null outcome, `RESOLVED_BY_PERSON`, the three empty outcomes (read from the code, lines 139-148).

## Traceability
4/4 criteria have a test (see the review).

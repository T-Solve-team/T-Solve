# Test report: ai — Task 8: sensitive-data-scan (attempt 1, 2026-12-09)

No test was run locally (user rule: tests are verified on CI).

## Evidence
- PR #450, squash `a07d2f33`: CI passed (backend `unit` 2m49s, `it-keycloak-a/b`, `it-other-a/b` all pass; gitleaks, pr-title pass).
- `main` CI at `35c1ae83`: success.
- Later commits to `ai` main/test sources after a07d2f33: none.

## Tests for this task
- `SensitivePatternsTest`: `AC_008_1_detectsWholeS1MatchesAndRejectsNearMisses` parameterised over 27 rows (each S1 kind: whole-match text asserted by offsets, and a near-miss with no finding; includes Luhn pass/fail, 172.16/172.31 edges, 13-19 digit boundary) plus `AC_008_1_keepsTwoKindsForTheSameDigitRun`.
- `SensitiveDataScannerImplTest` (stubbed `LlmClient`, logback `ListAppender` for the log checks): `AC_008_1` ... `AC_008_8` (AC-008.2 x2, AC-008.3 x3 incl. 11 malformed-answer rows, AC-008.5 x2 for code points and label echo).
- All `*Test`, run in the `unit` part without Docker; no timing or network dependence.

## Coverage
Not measured (no local run). By reading: every rule of `SensitivePatterns` has a match and a near-miss; scanner branches asserted: no sections, pattern-only, AI added, AI dropped (absent text / other section / overlap), LLM exception, schema failures, masking at 6, 7-39 and 40+ code points, ordering. Not asserted: `client_secret=`-style names (review issue 1), NFD Vietnamese (issue 2).

## Traceability
8/8 criteria have a test (see the review).

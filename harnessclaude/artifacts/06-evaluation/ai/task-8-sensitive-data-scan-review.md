---
module: ai
feature: sensitive-data-scan
task: 8
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 2
currentIteration: 2
---

# Review: ai — Task 8: Sensitive-data warning by patterns and the LLM

## Summary
PASS. `SensitivePatterns` (107 lines) holds the ten kinds of table S1 with Luhn and IP-range checks in code, and `SensitiveDataScannerImpl.scan` runs the patterns, then one `LlmClient.chat` with the findings schema and `<section name="...">` tagged, HTML-escaped data (so a section cannot close its own tag), validates the answer strictly (whole answer rejected on any wrong shape, unknown section, blank text, extra key, duplicate key, trailing tokens), drops AI findings absent from their section or overlapping a pattern match, falls back to `PATTERN` only with `aiChecked=false` on any `RuntimeException` or parse failure, masks by code point (2 + stars + 2, all stars at 6 or fewer, 40 max), skips the LLM when every section is empty, never changes its input and sorts by section, position, source, kind. The one log line holds counts and, on failure, the error class only. All 8 criteria have named tests with exact-value assertions; edges 34-38 are covered. Findings are low or judgement calls.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-008.1 one finding per match per kind (a 12-digit run starting 84 gives `PHONE_NUMBER` and `NATIONAL_ID`, as the design says); AC-008.2 one call, system prompt tells the model to ignore instructions in the data, label cut to 80 code points, kind `OTHER`; AC-008.3 and AC-008.4 as above; AC-008.5 masking by code point; AC-008.6 empty gives no call and `aiChecked` true; AC-008.7 no mutation, no state between scans; AC-008.8 order verified with mixed `PATTERN`/`AI` findings. |
| Completeness | pass | 8/8 criteria traced. Each S1 kind has a match and a near-miss in `SensitivePatternsTest`; edges 34 (log has counts only, masked excerpt only), 35 (near-misses), 36 (unknown section rejected, absent text dropped), 37 (injection text sent as data), 38 (Vietnamese and emoji, code points) have tests. |
| Correctness | pass | Tests verified on CI (PR #450 backend parts all green; main CI green on 35c1ae83). Not run locally, by rule. Regexes read for catastrophic backtracking: every rule is anchored by a lookbehind or `\b` so a start position is tried once per run, `{12,}+` is possessive, and the label sub-pattern cannot nest ambiguously; no quadratic case found. |
| Integration | pass | `SensitiveDataScanner.scan(SolutionSections)`, `ScanResult`, `SensitiveFinding(kind, source, section, maskedExcerpt, label)`, `SolutionSection` and `SensitiveKind` match the spec. Only `LlmClient` and `ObjectMapper` are collaborators; the scanner is a `@Service` and is injected into `SolutionAiServiceImpl` (Task 9). Nothing is stored, no repository. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace ai STORY-008`:
```
  ✓ AC-008.1  .../SensitiveDataScannerImplTest.java, .../SensitivePatternsTest.java
  ✓ AC-008.2  .../SensitiveDataScannerImplTest.java
  ✓ AC-008.3  .../SensitiveDataScannerImplTest.java
  ✓ AC-008.4  .../SensitiveDataScannerImplTest.java
  ✓ AC-008.5  .../SensitiveDataScannerImplTest.java
  ✓ AC-008.6  .../SensitiveDataScannerImplTest.java
  ✓ AC-008.7  .../SensitiveDataScannerImplTest.java
  ✓ AC-008.8  .../SensitiveDataScannerImplTest.java
trace ai (STORY-008): 8/8 acceptance criteria have a test
```
(all paths under `backend/src/test/java/vn/tsolve/ai/service/impl/`)

## Issues
No blocking issue (no Critical, no High security finding: no log line, return value or label carries the found text; verified by the tests of edges 34 and AC-008.5 and by reading `result`, `maskAndCutLabel`, `mask`). Non-blocking:

1. SensitivePatterns.java:22 (and :14), medium, judgement call: the `key|token|secret|api_key` and `password` rules start with `\b`, and `_` is a word character, so `client_secret=...`, `access_token=...`, `SECRET_KEY=...`, `AWS_SECRET_ACCESS_KEY=...` and `db_password: x` are not found by the patterns (`SensitivePatternsTest` pins only `notpassword:` and `secret=` with 15 characters as near-misses). Spec table S1 says the word, then `:` or `=`; it does not say whole-word. These are the most common real secret names, so a pattern miss is likely; the LLM pass (AC-008.2) can still list them as `OTHER`, but only when it is up. Not a contradiction of the spec, so no fail. Fix if the owner agrees: allow an identifier prefix (`[A-Za-z0-9_-]*` before the word) for the `key|token|secret` rule and add test rows; or add one line to the spec saying whole word only.
2. SensitivePatterns.java:14, low: `(?iU)` matches `mật khẩu` only in the composed (NFC) form. Text typed or pasted in NFD (decomposed accents) is not found. Fix: `Normalizer.normalize(text, NFC)` is not possible without moving offsets; either accept, or match with `\p{M}*` after each base letter.
3. SensitiveDataScannerImpl.java:140-141, low (pinned by design and a test): an AI finding is placed at the first `indexOf(text)` and dropped when that occurrence overlaps a pattern match. If the same text occurs again elsewhere uncovered (test `AC_008_8_...`, "shared-code" at line 280), the later copy is not reported. The pattern finding already warns about the text, so the Resolver is not left unwarned; recorded as the design says.
4. SensitiveDataScannerImpl.java:202-216, low: `maskAndCutLabel` replaces every matched text found inside the model's label with stars. For a very short matched text (for example an AI finding `"a"`) this mangles ordinary labels. It guards AC-008.5 against the model echoing the secret, which matters more; keep.
5. SensitiveDataScannerImpl.java:31-38, info: design (line 208) says temperature 0 for the scan call; `LlmClient.chat` has no options parameter, so none is sent (the draft carries a `ponytail:` note about it). Behaviour of the scan does not depend on it.
6. SensitiveDataScannerImplTest.java:53-86, info (good): exact-value assertions on kind, source, section and masked text for every finding; no `contains`-only weakness.

Defects to log in docs/bug-log.md: none.

## Assumptions made
- Read table S1 as not requiring whole-word matching (issue 1); judged neither a spec violation nor a failing defect. Open judgement call for the owner.
- LLM output quality on real data is out of scope (brief); judged code paths and tests only.

## Test Report
Verified on CI, not locally (user rule). See `task-8-sensitive-data-scan-test-report.md`.

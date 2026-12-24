# Test Report: platform-console — Task 9: signup-email-code

**Attempt:** 1 · **Date:** 2026-12-22 · **Code:** `main` at `b990c283`

No test was run locally. The results below are read from the CI logs of `main` at `da50fb68` (run 50815990637), the latest run of `main` read here whose backend tests were not skipped.

| Check | Result |
|---|---|
| `SignupCodeServiceImplTest` | 17/17 |
| `SignupLogPrivacyTest` | 4/4 |
| `ConsolePropertiesTest` | 7/7 |
| `ConsoleCatalogConfigTest` | 2/2 |
| `BaseDomainOnlyFilterTest` | 3/3 |
| `SignupCodeIT` | 7/7 |
| `SignupRateLimiterIT` | 4/4 |
| `EmailOutboxIT` (worker) | 15/15 |
| All tests of the 5 backend jobs | 7259/7259 (unit 5373, integration 105 + 190 + 535 + 1056) |

All five jobs ended with BUILD SUCCESS.

`git diff da50fb68 b990c283` is empty for the `console` main and test packages, the `worker` main package and the backend resources, so these results apply to the reviewed code.

`bun harnessclaude/hooks/sdd.ts trace platform-console STORY-001`, run on 2026-12-22: exit 0, 16/16 criteria have a test.

## Coverage
Not measured. The spec sets no threshold.

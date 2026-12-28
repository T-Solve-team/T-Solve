# Test Report: identity — KAN-687 leftovers (BUG-784, BUG-785, BUG-786)

**Date:** 2026-12-28
**Commands:** `npx vitest run src/test/guidelines.test.ts` in frontend/; headless Chrome on a static page with the real `tsolve.css`

## Results (reviewer)
| Run | Result |
|---|---|
| src/test/guidelines.test.ts (not in the developer's list) | 57/57 |
| Error page at 582, 743, 782, 1006 and 1348 px inner width | no sideways scroll, the title stays inside its panel, Archivo loads, the message has the red box |

The Chrome page is hand-written with the theme's class names. It is not Keycloak output.

## Developer's checks (from the card, not re-run)
Format, typecheck and build ok; lint 0 errors, 1 old warning; generate:api no diff; vitest 62/62; `KeycloakThemeLookTest` and Spotless pass. The surefire report (1 test, 0 failures) and the build output are newer than the last code edit.

## Not run
- `KeycloakThemeIT` and `KeycloakFailurePlacementIT`: Docker is off; they run in CI once this change is pushed.
- CI on PR #915 is green for the commit before this change. Its backend tests were skipped there, so that result says nothing about the theme.
- No full suite and no coverage run.

## Acceptance Criteria → Tests
| Criteria | Test |
|---|---|
| identity AC-001.67 | KeycloakThemeIT, KeycloakFailurePlacementIT, StagingRealmFilesTest |
| identity AC-001.68 | KeycloakThemeIT |
| tracker AC-017.3, AC-017.4 (page part) | AnswerPage.test.tsx |
| BUG-784, BUG-785 | AnswerPage.test.tsx |
| BUG-786 | KeycloakThemeLookTest |

## Failures
None.

## Notes
- The BUG-785 test checks the class, not the pixels; the bug row says so.
- The three bug tests were not run against the old code. Read against the diff, each would fail there.

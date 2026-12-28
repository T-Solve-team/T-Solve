---
module: identity
feature: none (quick change, KAN-687 leftovers in PR #915)
task: KAN-687
verdict: pass
attempt: 1
date: 2026-12-28
reviewer: Claude (tsolve-code-reviewer)
---

# Review: identity — KAN-687 leftovers (BUG-784, BUG-785, BUG-786)

## Summary
Pass. Uncommitted change on top of ee6e6c098 (head of PR #915). Styling and headings only: no text, form field, link or request changed. No must-fix finding. `KeycloakThemeIT` and `KeycloakFailurePlacementIT` have not run on this change yet; both must be green in CI before the merge.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | identity AC-001.67 and AC-001.68 and tracker AC-017.3 and AC-017.4 (page part) hold by reading the code; the Keycloak ones are not yet confirmed on a running Keycloak |
| Completeness | pass | All three items are built as the mockup shows; each bug row is Fixed and names a test that exists |
| Correctness | pass | Developer's checks pass and ran after the last edit; guideline test 57/57 (reviewer) |
| Integration | pass | `SectionCard` without the new prop is unchanged; the stylesheet path that `KeycloakThemeIT` looks for is unchanged |

## Keycloak pages: what was checked
- Only `template.ftl` and `tsolve.css` changed. `login.ftl`, `error.ftl`, `login-page-expired.ftl`, `logout-confirm.ftl`, the messages and `theme.properties` are untouched, so the logout form (action, POST, `session_code`, `confirmLogout`) and the "Back to sign-in" link are the same.
- Against the previous `template.ftl` in git: the head, both nested sections (`header`, `form`) and the `backLink` macro are kept. It had no script, message block or hidden field to lose.
- No external resource: the only `url()` is `../fonts/archivo-wdth-latin.woff2`; no `@import`, no script.
- The font and `OFL.txt` are byte-identical to the frontend's copies.
- The realm files set no content security policy of their own that could block the font.
- The login, error and page-expired screenshots are the same image. That is correct: the three templates give the same text.

Security: short inline check instead of the security-review skill, because only markup and CSS changed.

## Traceability
`sdd.ts trace`: tracker STORY-017 6/6; identity AC-001.67 and AC-001.68 have tests (`KeycloakThemeIT`, `KeycloakFailurePlacementIT`, `StagingRealmFilesTest`).

## Issues
Low:
1. infra/keycloak/themes/tsolve/login/template.ftl:12 — rollout. CD does not apply theme changes (infra/scripts/deploy.sh:42 only warns), and infra/README.md section 12 gives no command for the theme. From knowledge of Keycloak, not tested here: production mode caches templates until a restart, so staging can serve the old markup with the new CSS. `dc up -d` alone does not recreate the container when only mounted files changed. Fix: after the deploy run `dc up -d --no-deps --force-recreate --wait keycloak` (sign-in is down while it restarts), and put this step in the PR text.
2. infra/keycloak/themes/tsolve/login/template.ftl:9 — browser cache. Also from knowledge, not tested: Keycloak lets browsers keep theme files for 30 days by default and the CSS address did not change, so a person who saw an old page recently can get the new markup with the old CSS. The page still works but looks broken. Fix (optional): `tsolve.css?v=2` in the link; the pattern in `ThemePageScan.themeStylesheet` still matches.
3. docs/authentication.md:30 — the list of theme overrides does not name the new `resources/fonts/`. Fix: add it.
4. backend/src/test/java/vn/tsolve/identity/signin/KeycloakThemeLookTest.java:24 — nothing checks that `OFL.txt` ships with the font. Fix (optional): assert the file exists.

## Assumptions made
- The commit is for KAN-687 inside the KAN-694 pull request, as Hiếu asked. The PR text still describes only KAN-694 and should mention this change.
- The body font on the Keycloak pages is Inter only if the person has it installed, else Segoe UI or Arial. Accepted: the card asks only for Archivo.

## Test Report
See kan-687-leftovers-test-report.md.

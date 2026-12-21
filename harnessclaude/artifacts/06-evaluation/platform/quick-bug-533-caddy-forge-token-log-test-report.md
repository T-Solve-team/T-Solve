# Test Report: platform — KAN-573 PR (BUG-533..536): no token in the Caddy logs

**Date:** 2026-12-21 (attempt 2, whole PR)
**Commands:** `bash infra/tests/caddy-hosts.test.sh` (Docker, stock `caddy:2.11.7-alpine`; it also runs
`caddy adapt --validate` on the real Caddyfile). No typecheck or lint applies to a Caddyfile or a bash test.

## Results
- caddy-hosts: 20 checks · Passed: 20 · Failed: 0 · Skipped: 0 · Duration: 25.8 s (real), exit 0
- Last line: `caddy-hosts: all checks passed` (run at 2026-12-21 19:47, worktree `T-Solve-wt-KAN-573`, HEAD
  `0d4dbd2b9`, clean tree apart from these two untracked files)
- Log: `C:\Users\ADMIN\AppData\Local\Temp\claude\s\860392281641\scratchpad\review-leaks\caddy-hosts.log`

The 12 checks of this PR:
```
ok   BUG-533 NFR 7 edge 153 an app-token call logs no X-Forge-Oauth-System or Authorization token, on every host, whatever the header's case
ok   BUG-533 edge 154 the backend still receives the X-Forge-Oauth-System header
ok   BUG-533 NFR 7 edge 155 a 502 writes an error line that holds no X-Forge-Oauth-System token
ok   BUG-534 NFR 7 edge 156 a site-name check logs no X-Signup-Token, whatever the header's case
ok   BUG-534 NFR 7 edge 157 a Verify-link redirect logs no sign-up token in Location; the client still gets it
ok   BUG-535 NFR 7 edge 158 tokens in the answer and link paths are not logged; the requests still reach their upstream
ok   BUG-535 NFR 7 edge 159 a Referer from the answer page holds no token; Cookie stays redacted
ok   BUG-536 NFR 7 edge 160 OIDC and Keycloak query credentials are not logged; other query values are kept
ok   BUG-536 NFR 7 edge 161 a redirect Location logs no query credential; the client still gets it
ok   BUG-534 NFR 7 edge 162 a 502 error line holds no X-Signup-Token
ok   BUG-535 NFR 7 edge 163 a 502 error line holds no path or Referer token
ok   BUG-536 NFR 7 edge 164 a 502 error line holds no query credential
```
The 8 older checks (AC-009.1, AC-009.7, AC-009.12 x2, AC-016.8 x3 incl. edge 121, BUG-482 AC-016.10) still pass.

## Red evidence (run by me)
HEAD test script against the `be15721f7` Caddyfile (Forge fix only), both copied to
`...\scratchpad\review-leaks\red\`: exit 1, `caddy-hosts: 9 check(s) failed`. Exactly edges 156-164 fail, each on its
"no value in the log" assert (e.g. 156 "lines holding the token: 2", 162 "lines holding the value(s): 1"); edges
153-155 and the 8 older checks pass. Log: `...\scratchpad\review-leaks\red.log`.
Edge 153-155 red evidence: attempt 1 (QA and dev hand-offs).

## Coverage
No coverage tool for Caddy config. NFR 7 sets no number. Each of the 5 filter places is hit by at least one check:
header deletes (156 access, 162 error), `uri` (158/160 access, 163/164 error), `Referer` (159 access, 163 error),
`Location` (157, 161).

## Acceptance Criteria → Tests
Not applicable: the bugs are against platform NFR 7 (spec line 107), which has no AC id, and the quick change adds no
criterion. The checks are named with the bug ids (BUG-533..536).

## Failures
None.

## Notes
- Not covered by a test (stated in the QA plan): a real browser's Referer, Keycloak's own redirect `Location`, and
  `Set-Cookie` redaction (Caddy default; see the review, Issue 2).
- Not run: `monitoring-config.test.sh` (alloy.river unchanged) and the full suites (CI on the PR; no PR yet, so no CI
  result).
- No flaky check; the run is 25.8 s because of the 502 requests to the missing `keycloak` host.

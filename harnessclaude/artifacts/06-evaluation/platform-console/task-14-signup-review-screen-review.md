---
module: platform-console
feature: signup-review-screen
task: 14
verdict: fail
attempt: 1
date: 2026-12-16
reviewer: harnessclaude-reviewer
---

# Review: platform-console — Task 14: Sign-ups review screen

## Summary
Code: squash commit `6b547628` (#581, KAN-536): `pages/SignupsPage.tsx`, `components/RejectSignupDialog.tsx`,
`hooks/signup-review.ts`, MSW handlers and data, OpenAPI `listSignups` / `approveSignup` / `rejectSignup`, the
Console menu entry. The backend (Task 13) does not exist yet, so the page was judged against the contract. The page
meets the visible criteria:
- the Open list oldest first and the History tab newest first, with company · site · domain, email and time;
- the "MX is not Google" and "Being approved by <Operator>" labels, and Approve/Reject disabled while PROVISIONING;
- the MSG128 toast, the 409 "already … by … at …" message with a reload, and the 502 "could not be created (<step>)"
  message with Reject offered and prefilled for a taken site name or domain;
- the AC-004.9 warning with its prefilled reason, and the reject reason checked for 1–500 characters.

Verdict **fail**: after a failed approve (502) the page keeps the old row and its old `version`. Because the
claim has already moved the version on, the "Try again" that AC-004.5 promises, and the Reject that AC-004.6 offers,
both come back as 409. The 409 message then reads "already undefined by …".

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | fail | Retry and offered Reject after a 502 use a stale version (issue 1) |
| Completeness | pass | Every screen criterion of STORY-004/005 has a test; AC-004.2, AC-004.7 are backend-only (Task 13) |
| Correctness | fail | 58/58 tests pass, but the mock hides issue 1 (its 502 leaves the version unchanged) |
| Integration | fail (contract risk) | The claim/settle versioning of AC-004.2 and the design ("claim … `version=version+1`") is not mirrored by the screen after a 502. Also see the informational note on AC-003.4 and the 204 reject answer |

### Stage 1 — spec compliance (screen side)
| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-004.1 | PASS | `SignupsPage.tsx:117-178`; `SignupsPage.test.tsx:45,61,75` |
| 2 | AC-004.2 | out of scope | backend |
| 3 | AC-004.3 | PASS | `SignupsPage.tsx:92-95`; `SignupsPage.test.tsx:95` |
| 4 | AC-004.4 | PASS | `SignupsPage.tsx:98-100`; `SignupsPage.test.tsx:102` |
| 5 | AC-004.5 | PASS for the message, FAIL for "Try again" | `SignupsPage.tsx:101-108` keeps the stale row (issue 1) |
| 6 | AC-004.6 | PASS for the prefill, FAIL for sending it | offer captures the stale `signup` (`SignupsPage.tsx:106`) |
| 7 | AC-004.7 | out of scope | backend job |
| 8 | AC-004.8 | PASS | `SignupsPage.tsx:138-158`; `SignupsPage.test.tsx:45` |
| 9 | AC-004.9 | PASS | `SignupsPage.tsx:160-164`, `signup-review.ts:32-36`; `SignupsPage.test.tsx:45,154` |
| 10 | AC-005.1 | PASS (screen) | `RejectSignupDialog.tsx`; `SignupsPage.test.tsx:154` |
| 11 | AC-005.2 | PASS | client rules + `REASON_TOO_LONG` + server field error; `SignupsPage.test.tsx:168` |
| 12 | AC-005.3 | PASS | `SignupsPage.test.tsx:168` |

## Traceability

```
$ bun harnessclaude/hooks/sdd.ts trace platform-console STORY-004 STORY-005
  ✓ AC-004.1  platform-console/pages/SignupsPage.test.tsx
  ✗ AC-004.2  no test under this module's paths
  ✓ AC-004.3  platform-console/pages/SignupsPage.test.tsx
  ✓ AC-004.4  platform-console/pages/SignupsPage.test.tsx
  ✓ AC-004.5  platform-console/pages/SignupsPage.test.tsx
  ✓ AC-004.6  platform-console/pages/SignupsPage.test.tsx
  ✗ AC-004.7  no test under this module's paths
  ✓ AC-004.8  platform-console/pages/SignupsPage.test.tsx
  ✓ AC-004.9  platform-console/pages/SignupsPage.test.tsx
  ✓ AC-005.1  platform-console/pages/SignupsPage.test.tsx
  ✓ AC-005.2  platform-console/pages/SignupsPage.test.tsx
  ✓ AC-005.3  platform-console/pages/SignupsPage.test.tsx
trace platform-console (STORY-004, STORY-005): 10/12 acceptance criteria have a test   (exit 1)
```


AC-004.2 and AC-004.7 are backend-only (Task 13) and out of scope for this screen.

## Issues
1. **[Major — blocks] After a 502 the row's version is stale, so retrying Approve or using the offered Reject gets a 409.**
   `frontend/src/features/platform-console/pages/SignupsPage.tsx:101-108`: the 502 branch sets the notice but
   does not call `reload()`. The row in the cache keeps the `version` it had before the claim. Per AC-004.2 and
   design "Approve flow", the claim runs `UPDATE … version=version+1 … WHERE status='PENDING_APPROVAL' AND
   version=?`, and the settle moves the row back to PENDING_APPROVAL. After a failed create, the stored version
   is therefore higher than the one on screen. Results:
   (a) AC-004.5 "Try again" with Approve enabled sends the old version (`SignupsPage.tsx:90`) and gets 409;
   (b) the Reject offered for AC-004.6 uses the `signup` captured before the call (`SignupsPage.tsx:106`), and
   `RejectSignupDialog.tsx:35` sends its old version, so it gets 409 too;
   (c) that 409 carries `status: PENDING_APPROVAL`, which `hooks/signup-review.ts:19-23` (`DONE`) does not map, so
   `conflictText` (`:26-29`) shows "This sign-up was already undefined by …".
   The MSW approve handler (`mocks/handlers.ts:158-160`) returns 502 without bumping the version, which hides all three.
   Fix: call `reload()` in the 502 branch too, and build the offered Reject from the refreshed row, or look the row up
   by `signupId` when the dialog opens instead of capturing it. Give `DONE` a safe fallback (or show MSG06) for a
   status it does not know. Make the mock's 502 bump the version as the backend will, and add a test that retries
   Approve after a 502 and expects success.

Informational (does not block):
- AC-003.4 ("the Console SHALL show 'The email could not be queued.' to the Operator for a reject") cannot be met
  by this screen: `rejectSignup` answers `204` with no body (`openapi/tsolve-api.yaml`, `/api/v1/console/signups/{signupId}/reject`).
  STORY-003 is not one of this task's stories, but the contract should carry an `emailQueued` flag (as suspend does)
  before Task 13 is built.
- `pages/SignupsPage.tsx:142-158` — while one Approve is pending, the same row's Reject stays enabled, and an
  Approve on another row also replaces the shared `approve` mutation's state. Harmless with the 409 guard; noted only.
- MSG128 in `shared/messages/catalog.ts` hard-codes `https://{site_name}.tsolve.io.vn`. On a dev or staging base
  domain the toast names the wrong host. The text is the SRS's, so it is noted only.

## Assumptions made
- The backend will bump `version` on the claim and keep that bump after a failed create (design "Approve flow" step 1;
  the contract's `SignupReview.version` "sent back by approve and reject"). **Judgment call for the user:** if the
  backend team instead restores the old version on a failed settle, issue 1 (a, b) goes away and only (c) remains.
  The fix suggested above is safe either way.

## Test Report
`task-14-signup-review-screen-test-report.md`: typecheck pass, lint pass, 58/58 tests pass. `SignupsPage.tsx`,
`RejectSignupDialog.tsx` and `signup-review.ts` are fully covered. Trace STORY-004/005: 10/12, and the two ✗ are backend-only.

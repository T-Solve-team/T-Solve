# platform-console Task 7: invitation resend backend (KAN-551)

Story: STORY-009. Branch: `feat/KAN-551-platform-console-invitation-resend`. PR: #631 (ready to merge).

## Hand-off
- done: Task 7a (identity port `hasAdminSignedIn` / `accountEmail`, real `adminSignedIn`, 60 s cache, fail closed); Task 7b (resend endpoint, MSG140 guard, `INVITATION_RESENT` audit, contract 404 and 502); BUG-532 fixed (Resend button answers only MSG140, other 409s show their own message); 502 on failed reads.
- open: finding 4 of the review, accepted by decision: the invitation may go out with no audit entry if the catalog commit fails after the job is queued; repeated resends are not limited.
- next: nothing for Task 7; wrap-up after merge.
- branch: `feat/KAN-551-platform-console-invitation-resend`.
- PR: #631 (ready to merge).

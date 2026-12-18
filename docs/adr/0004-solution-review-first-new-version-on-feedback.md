---
status: accepted
---

# A Solution is used only after a Project Manager approves it, and is replaced by a new version when feedback says it is wrong

Decided 05/12/2026 (grill session on the "màn hình và luồng" design, Q2, Q12, Q33–Q42). A Solution keeps the
review-first lifecycle and one status: Pending review, Published, Changes requested, Rejected, Expired, and the new
Unpublished and Needs update. Only a Published Solution is sent in the Automatic comment; a Solution in Needs update is
shown with a warning and never sent.

When feedback says a Published Solution may be wrong (helpful rate under 50 % with at least 5 ratings, at least 2
Resolvers marking it wrong within 30 days, or at least 1 "outdated or wrong" report), it moves to Needs update. Its
author and the Project Manager are told; the Project Manager may assign someone else. Updating it creates a **new
Solution record with a new id** that points to the one it replaces, starts as a draft filled with the current content
and the feedback, and goes through review like any new Solution. Creating that draft unpublishes the old one at once.

| From | To | Who | When |
|------|----|-----|------|
| (new) | Pending review | Resolver | A Solution or a new version is sent |
| (new) | Published | Project Manager | Import Confirm (the import is the approval) |
| Pending review | Published | Project Manager | Approve |
| Pending review | Changes requested | Project Manager | Request changes |
| Changes requested | Pending review | Author | Send again |
| Pending review | Rejected | Project Manager | Reject (final) |
| Pending review, Changes requested | Expired | JOB-02 | Review overdue |
| Expired | Pending review | Project Manager | Send back to the queue |
| Published | Needs update | System | A feedback signal above |
| Needs update | Published | Project Manager | "Still right", with a reason; the signals are reset |
| Needs update | Unpublished | Update Solution / Project Manager | A new-version draft is created, or the Project Manager withdraws it |
| Unpublished (being replaced) | Needs update | System | The new-version draft is abandoned or Rejected |
| Published | Unpublished | Project Manager | Withdraw |
| Unpublished | Published | Project Manager | Publish again — not for a Solution a newer version has replaced |

Each version keeps its own use count, helpful rate and wrong marks; the source Issue and the Solution scope are
copied to the new version; Issues answered with an old version keep pointing to it. A Solution has at most one open
new version at a time.

The Automatic comment answers a Reporter with no person in the loop, so a person approves every Solution it can send,
and a Solution people say is wrong stops being sent at once.

## Considered Options

- **Publish on submit with a verification field** (the 02/12 design): Unverified / Verified / Needs re-verification
  beside the status, and a periodic re-verification cycle. Rejected: Published already means a Project Manager
  approved it, so Unverified and Verified repeat Pending review and Published; only "needs re-verification" adds
  meaning, kept as Needs update.
- **Edit the Solution in place, same id:** rejected; an approved text would change under the Issues it already
  answered, and the new text would skip review.
- **Keep the old version Published until the new one is approved:** rejected; a Solution people report as wrong must
  stop being used at once.

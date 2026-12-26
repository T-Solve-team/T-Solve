---
type: change-brief
date: 2026-12-26
status: draft
source: discussion with the user 26/12/2026; decisions BL1–BL8 and accepted defaults BD1–BD10 below; SePay developer
  documentation read 26/12/2026
glossary: artifacts/03-modules/glossary.md
---

# Change brief: Billing with SePay (new module `billing`)

This brief is the shared source for the new module `billing` and for the spec changes it causes in other modules.
Nothing here is an acceptance criterion yet: each module turns its part into EARS criteria in its own `spec.md`.

## Problem Statement

A company that signs up gets a **Workspace** free of charge and forever. T-Solve has no plan, price, trial or payment,
and "Plans, billing and usage limits" is Out of Scope in `platform-console` and in the Issue Assist brief. The team
wants companies to pay for T-Solve by bank transfer through SePay.

## Solution

Sign-up and the Operator's approval stay as they are. The Workspace starts with a free trial. Its Admin then pays in
advance, per seat, by scanning a bank-transfer QR code. SePay tells the backend that the money arrived, and the backend
extends the paid period by itself. A Workspace that is not paid for is suspended after a grace period, with its data kept.

```
sign-up → Operator approves → Workspace created → TRIAL (14 days)
TRIAL or PAID period ends unpaid → GRACE (7 days, normal use, warnings) → SUSPENDED for non-payment
an order fully paid, at any point → PAID until the new end date (and reactivated if suspended for non-payment)
```

## Decisions (user, 26/12/2026)

| Id | Decision |
|----|----------|
| BL1 | The price is per seat. |
| BL2 | A seat is an Active Account that holds at least one of the Roles Admin, Project Manager, Resolver, Knowledge Manager. Several Roles are still one seat. An Account with only the Employee Role is free. |
| BL3 | When a period ends unpaid, the Workspace keeps working for 7 more days with warnings, then it is suspended. |
| BL4 | When more seats are in use than were bought, the Admin tops up the missing seats, priced for the days left in the period. |
| BL5 | Transfers of one order add up. After a short transfer the payment page shows a QR code for the rest, and the order takes effect once it is fully paid. |
| BL6 | A company pays for a suspended Workspace through a link, not inside its site: T-Solve creates the renewal order itself and the suspension email carries the link to the payment page on the base domain (`tsolve.io.vn`). The suspended site stays fully closed. |
| BL7 | A renewal paid before the end date or during the 7 days of grace starts at the old end date. A renewal paid while the Workspace is suspended for non-payment starts on the day the order is fully paid. |
| BL8 | A webhook that T-Solve missed is replayed by an Operator from SePay's delivery history and handled like any other webhook. SePay's failure alert is turned on so that the Operator hears of it. Automatic comparison with SePay comes later. |

## Defaults (proposed by Claude, accepted by the user 26/12/2026)

| Id | Default |
|----|---------|
| BD1 | The trial lasts 14 days from the Workspace's creation, with no seat limit. |
| BD2 | One plan only, paid in advance for 1 or 12 months. |
| BD3 | The price per seat is configuration; the team sets it later. An order keeps the price it was created with. |
| BD4 | An order can be paid for 7 days. Money that arrives later is still recorded. |
| BD5 | The payment page has a link the Admin can send to an accountant. It opens without sign-in and shows that order only. |
| BD6 | A Workspace suspended for non-payment can still be paid for (BL6), and is reactivated by itself once paid in full. A Workspace an Operator suspended for any other reason is never reactivated by a payment. |
| BD7 | Reminder emails go to the Admins 7 days before the end, 1 day before, on the end date and at suspension. |
| BD8 | For a VAT invoice T-Solve only collects the company's legal name, tax code and invoice email; the invoice is issued by hand. |
| BD9 | A Workspace that exists when billing is turned on starts its 14-day trial on that day. |
| BD10 | The link in the suspension email works as long as the Workspace is suspended for non-payment. When its order has expired (BD4), the page shows an order recalculated with the current seats and price. (Proposed after BL6; the user raised no objection.) |

Rules that came with these decisions in the same discussion:

- Being over the bought seats blocks nobody: the Jira synchronisation keeps creating Accounts and new people work at
  once. A top-up that was not paid is added to the next renewal.
- An order cannot be made for fewer seats than are in use. Fewer people during a period gives no refund; a freed seat
  can be used by someone else.
- An overpaid order takes effect; the extra amount is recorded for the Operator to refund by hand.
- A transfer with a missing or unknown payment code goes to an "Unmatched" list in the Console, where an Operator
  assigns it to an order.

## Functional scope

| Area | Who | What |
|------|-----|------|
| Billing screen (web app) | Admin | State and end date, seats in use and bought, create a renewal or top-up order, invoice details, past orders |
| Payment page | Anyone with the link | Order amount, amount received, amount left, QR code, bank details; updates by itself when money arrives |
| SePay webhook | SePay | Verify, record once, match to an order, apply |
| Period check (recurring job) | System | Reminders, grace, suspension for non-payment |
| Billing in the Console | Platform Operator | Billing state per Workspace, unmatched and overpaid transfers |

Amounts, in VND:

- Renewal: seats × price per seat per month × months, plus any unpaid top-up.
- Top-up: missing seats × price per day × days left in the period, counted from the day the order is created.
  Example: 5 seats with 15 of 30 days left cost 5 × monthly price × 15/30.

## What SePay gives us (read 26/12/2026)

| Fact | Consequence |
|------|-------------|
| A webhook can be signed with HMAC-SHA256 over `{timestamp}.{raw body}`, in `X-SePay-Signature` and `X-SePay-Timestamp` | Use HMAC, check the raw bytes, refuse old timestamps (SePay's sample uses 5 minutes) |
| The payload has an integer `id` that is the same on every retry and replay | Unique constraint on `id`; a repeated `id` changes nothing and is answered as success |
| `code` is the payment code SePay found in the transfer text; it may be null or empty | Payment codes use a fixed prefix and a random suffix set up in SePay; no code means "Unmatched" |
| `transferType` is `in` or `out`, `transferAmount` is an integer in VND | Ignore `out`; store amounts as whole VND |
| Success needs status 200 or 201 and the body `{"success": true}`. SePay's pages disagree on the time limit (30 or 8 seconds) | Answer well within 8 seconds |
| An unreachable server is retried 7 times over about 33 minutes. An error status is retried only when "auto retry on server error" is on | Turn that setting on. A longer outage loses webhooks, which an Operator replays (BL8) |
| The order of webhooks is not guaranteed | Never rely on arrival order |
| Test mode simulates transfers and sends the same payload; the URL must be public, or use the SePay CLI | A demo needs no real money |

Not checked yet: SePay's list of source IP addresses, the full QR parameters, and whether test and live keys differ.

Sources: [integration](https://developer.sepay.vn/en/sepay-webhooks/tich-hop-webhook),
[authentication](https://developer.sepay.vn/en/sepay-webhooks/xac-thuc),
[errors and retries](https://developer.sepay.vn/en/sepay-webhooks/xu-ly-loi),
[payment codes](https://developer.sepay.vn/en/sepay-webhooks/cau-hinh-ma-thanh-toan),
[QR and payment form](https://developer.sepay.vn/en/sepay-webhooks/tao-qr-va-form-thanh-toan),
[test mode](https://developer.sepay.vn/en/sepay-webhooks/test-mode/so-sanh-voi-live),
[reconciliation](https://developer.sepay.vn/en/sepay-webhooks/doi-soat-giao-dich).

## What the current system means for this module

1. **A suspended site refuses everything.** The Tenant Resolver answers 403 `MSG150` before sign-in and roles
   (`platform` AC-002.7, AC-002.8). An Admin therefore cannot open a Billing screen on a suspended site; BL6
   avoids this without changing the Tenant Resolver.
2. **Emails of a suspended Workspace are not sent.** The outbox leaves its rows PENDING, then marks them FAILED
   (`worker` AC-004.9). The suspension email must be queued with no Workspace bound, as the Sign-up emails are.
3. **The status has no reason.** The catalog knows only `ACTIVE` and `SUSPENDED`. BD6 needs to know who suspended a
   Workspace and why, including when an Operator suspends one that is already suspended for non-payment.
4. **Billing data belongs in the catalog database**, not in a Workspace's own database: the webhook and the public
   payment page arrive without a Workspace, and the period check covers all of them.
5. **Seats are counted in each Workspace's own database**, so `identity` has to offer a seat count beside its existing
   `countActiveAccounts`.

## Changes in other modules

| Module | Change |
|--------|--------|
| `platform` | Suspension reason; suspend and reactivate called by `billing`; the public routes of the webhook and the payment page |
| `identity` | A count of seats as defined in BL2 |
| `platform-console` | Remove "Plans, billing and usage limits" from Out of Scope; billing state, unmatched and overpaid transfers |
| `worker` | The recurring period check; emails with no Workspace bound |
| `fe-foundation` | The Billing screen's route and the warning banner |

The landing page stays without prices (`platform-console` AC-012.5) unless the team decides otherwise. The SRS
(Report 3) and the affected diagrams need the new use cases as well.

## Risks

| Risk | Answer |
|------|--------|
| A forged webhook gives free use | HMAC check, unique transaction id, amount taken from the stored order |
| A company paid but is still suspended | Late and partial money is always recorded; unmatched transfers are visible to the Operator |
| A leaked payment link | It shows one order only, no people and no Workspace data; the token is random |
| Two updates at once (two webhooks, or a payment during the suspension check) | One transaction per order with a lock; the check reads the state again before it suspends |
| Schedule: Report 7 is due 30/12/2026 and `platform-console` has 18 of 26 features passing | The brief and spec change no code; when to build is the team's decision |

This module handles payments and several tenants, so its design needs the `risk-review` skill and its code the
`security-review` skill.

## Open questions

- Q4 [NEEDS CLARIFICATION: the price per seat per month, and whether 12 months has a discount.]
- Q5 [NEEDS CLARIFICATION: whose bank account and SePay account receive the money.]
- Q6 [NEEDS CLARIFICATION: who writes the spec (KAN-669) and who builds the module; the build tasks get their own Jira
  issues after the spec.]

## Out of Scope

- Several plans, discount codes, usage-based prices.
- Automatic card charges, other payment providers, other currencies.
- Automatic refunds and electronic VAT invoices.
- A daily job that compares T-Solve's records with SePay's transaction list (BL8). SePay's list uses another id than
  the webhook, so it needs its own matching rule.
- A monthly limit on chatbot questions; it is an idea for later if free Employees make the AI costly.
- Deleting the data of a Workspace that never pays.

## Next steps

1. The team answers Q4–Q6. Only the spec writer of Q6 is needed before the spec; Q4 and Q5 are configuration.
2. `decompose`: add `billing` to the module map and create its `module.md`.
3. `plan`: write the `billing` spec at Deep depth, then the changes to the modules above.

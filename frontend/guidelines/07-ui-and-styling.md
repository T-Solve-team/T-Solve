# 07 · UI & styling (Figma kit v4)

> **Applies to:** every screen and every file in `src/shared/ui/`, `src/app/layout/`, `src/app/theme/`
> and any `*.module.css`.
> **Why it matters:** the Figma file is the design system. If code mirrors it one-to-one, a teammate (or an
> AI agent) looking at a Figma frame knows exactly which components to use, and every screen looks the same.

## 1. Sources of truth

- **Figma file:** "T-Solve UI Design" — page `00 Cover · Design System`:
  - section **STYLES · Colour, text, effect** → theme tokens (§2)
  - section **WEB COMPONENTS · Web/… (Ant Design-aligned)** → kit components (§3) — *the only source of truth*
  - section **CANDIDATES** → ignored until the FE Lead promotes a component into the kit
  - section **JIRA APP COMPONENTS** → not used here (Jira App is a separate app)
- **Screens:** page `01 Web App`, frames named `<number> <screen name> - Hiếu` (e.g. `7.1 Review Queue - Hiếu`).
  The number matches the SRS III section and the page file's header comment.
- **Labels and texts:** the SRS field tables. Button labels, column names and screen titles are copied
  exactly ("Send back to queue", not "Send Back" or "Requeue").

## 2. Theme tokens (`src/app/theme/theme.ts`)

All colours, fonts and shadows are set **once** as antd tokens. antd 6 exposes every token as a CSS
variable (`--ant-color-primary`, `--ant-color-border`, …), so CSS Modules use the same values.

| Figma style | antd token | Value |
|---|---|---|
| brand/primary · brand/primary-hover · brand/primary-bg | `colorPrimary` (and `colorPrimaryBorder`, the keyboard focus outline) · `colorPrimaryHover` · `colorPrimaryBg` (selected row or item) | #2F4FE0 · #1F37B0 · #E6EBFF |
| info · info-bg · info-border | `colorInfo` · `colorInfoBg` · `colorInfoBorder` | #2F4FE0 · #EEF1FF · #2F4FE0 |
| success · success-bg · success-border | `colorSuccess` (also `colorSuccessText`) · `colorSuccessBg` · `colorSuccessBorder` | #1F7A4A · #EEF7F1 · #1F7A4A |
| warning · warning-bg · warning-border | `colorWarning` · `colorWarningBg` · `colorWarningBorder` | #F2C230 · #FFF6D6 · #0E1630; as text `colorWarningText` #5C4300 |
| error · error-hover · error-bg · error-border | `colorError` (also `colorErrorText`) · `colorErrorHover` · `colorErrorBg` · `colorErrorBorder` | #C4282D · #A31F24 · #FDF1F1 · #C4282D |
| text/primary · text/secondary · text/label · text/inverse | `colorText` · `colorTextSecondary` · `colorTextDescription` (also `colorTextTertiary`) · `colorTextLightSolid` | #0E1630 · #3C4566 · #5D6585 (placeholder #646B87) · #FFFFFF |
| border · border/secondary | `colorBorder` (controls) · `colorBorderSecondary` (lines between rows, also `colorBorderDisabled`) | #0E1630 · #C9CFE3 |
| bg/container and bg/layout · bg/subtle | `colorBgContainer`, `colorBgLayout` · `colorFillAlter` | #FFFFFF · #F4F6FD |
| Body (Inter 14/22) · Small (12/20) | `fontFamily`, `fontSize` · `fontSizeSM` | Inter 14 · 12 |
| H1 30/36 (Archivo) · H2 20/28 · H3 16/24 (Inter Semi Bold) | `fontSizeHeading1` · `fontSizeHeading2` · `fontSizeHeading3` | 30 · 20 · 16 |
| Section title (Archivo 24) · Number (Archivo 40) | `SectionCard` and popup title · `StatCard` value | 24 · 40 |
| corners | `borderRadius`, `borderRadiusLG` · `borderRadiusSM`, `borderRadiusXS` | 4 · 2 |
| lines | `lineWidth` | 1.5 |
| controls | `controlHeight` · `controlHeightSM` · `controlHeightLG` · `controlInteractiveSize` (checkbox, radio) | 44 · 32 · 48 · 18 |
| shadow/card · shadow/popup | `boxShadowTertiary` · `boxShadowSecondary` | the 1.5 px navy outline of a card, not a shadow · per theme |
| focus-ring (spread 2) | `controlOutline` · `controlOutlineWidth` | primary at 22 % · 2 |

These are the values of the "Service manual" style at working density (platform-console C17, FE-48). Red marks only
errors and destructive actions; yellow marks what needs attention.

**Contrast (24/12):** every text colour above keeps at least 4.5 : 1 on the backgrounds it is used on (WCAG AA;
`theme.test.ts`). `--ant-color-warning` is a fill, never a text colour: use `…-warning-text`. Text on a success, primary or
error fill is `--ant-color-text-light-solid`; text on the yellow fill is `--ant-color-text`.

Not taken from Figma: `text/disabled`, `bg/disabled`, `bg/hover`, `bg/tooltip` → **antd defaults** (decision log). Fonts
are self-hosted: Inter with `@fontsource/inter`, Archivo (headings, with its Vietnamese letters) in
`src/app/theme/archivo.css`. In a CSS Module the heading font is `var(--font-heading)`; Archivo is only for page, ticket,
section and dialog titles and for short figures and labels.

Heading tokens are mapped so that `<Typography.Title level={1}>` **is** Figma H1. Sizes come from the tokens, or from
`calc()` on a token where a screen needs a step the scale lacks (U3). Looks that belong to one antd component (layout,
menu, table, tabs, alert, toast, button, select, segmented) are component tokens in `theme.ts` under `components`.

**Signed-out pages** (Login, Console sign-in, the public answer page) belong with the landing page and the sign-up
(platform-console C17), not with the signed-in app: the two sign-in pages may use a large display heading, outside the
heading scale, and a text-free line drawing that is hidden on a phone. The signed-in Workspace app and Console have no
drawings.

## 3. Kit components (`src/shared/ui/`)

Each "Web/…" component maps to exactly one thing in code. Props mirror the Figma variant properties
(`Status=Published` → `status="PUBLISHED"`, `Kind=Stat` → `<StatCard>`).

| Figma component | Code | Notes |
|---|---|---|
| Web/Button (Primary/Default/Text/Link/Danger × states) | antd `Button` (`type`, `danger`, `loading`, `disabled`) | no wrapper; states come from antd |
| Web/Checkbox · Web/Tooltip · Web/Tabs · Web/Pagination · Web/Alert · Web/Descriptions | antd `Checkbox` · `Tooltip` · `Tabs` (`items`; `type="card"` for the tabs of a page, none inside a card or a popup) · (inside `DataTable`) · `Alert` · `Descriptions` | tokens only |
| Web/Toast (Success/Error/Info) | `showMessage(code)` from `@/shared/messages` | never antd `message` directly |
| Web/Form Field (Input/TextArea/Select/Date range/Search × states) | `FormField` + antd inputs | see [09](09-forms-and-validation.md) |
| Web/Status Tag | `StatusTag` (`status`: API value, e.g. `"PENDING_REVIEW"`) | colours and labels defined only in `STATUS_TAGS` |
| Web/Table (Header Cell, Cell Kind=Text/Link/Tag/Checkbox) + Web/Pagination | `DataTable` (`label`, `columns` with `key` + `sortable`, `rows`, `rowKey`, `loading`, `error`/`onRetry`, `emptyCode` or `emptyText`, `emptyParams` with `emptyCode`, `emptyAction`, `pagination`, `sort`/`onSortChange`, `rowSelection`, `scrollX`, `stacked`) + `cells.text/link/tag/dateTime` | 20 rows/page, "Total N items" ("Total 1 item" for one), server sort, one-line cells with "…"; `stacked` (opt-in, not with `rowSelection`): at 760 px and below each row stacks with its column names |
| Web/Empty & Loading | `EmptyState` (`code`, default MSG04; `text` when no code fits; `action` for the next step) · `LoadingState` · `ErrorState` (`error`, `onRetry`; `retryText` only where a spec names the button otherwise; `isRetryDisabled`) | |
| Web/Card (Kind=Section / Stat) | `SectionCard` (`title`, `extra`, `bodyClassName`, `children`) · `StatCard` (`label`, `value`) | |
| Web/Modal Kind=Confirm / Danger confirm | `ConfirmDialog` (`isOpen`, `code`, `params`, `isDanger`, `okText` (required: the action itself, never "OK"), `isConfirming`, `onConfirm`, `onCancel`) | centred, 520 wide |
| Web/Modal Header (Form / Danger) + content + Web/Modal Footer | `FormModal` (`isOpen`, `title`, `kind`, `width`, `form`, `okText`, `isOkDanger`, `isOkDisabled`, `isSubmitting`, `onSubmit`, `onCancel`) | centred; form cleared when closed |
| Web/Upload (Idle/Dragging/File listed/File error) | `EvidenceUpload` · `CsvUpload` (one CSV file in a form) · `FileDropzone` (`label`, `accept`, `hint`, `disabled`, `onAdd`; several files, the screen checks and lists them) | `EvidenceUpload`: MSG34/MSG72 built in; `CsvUpload`: MSG27/MSG28 built in; `FileDropzone`: no checks |
| Web/App Shell (role variants) + Web/Menu Item | `app/layout/AppShell` + `SideMenu` | §5 |
| Icons (Ant Design Icons) | `@ant-design/icons`, same names (`Icon/Inbox` → `InboxOutlined`) | |
| *(part of every form, no own component)* | `AppForm` | antd `Form` with our defaults ([09](09-forms-and-validation.md)) |
| Web/Modal Header (Form) + content + one Close button | `DetailModal` (`isOpen`, `title`, `width`, `onClose`, `footer`, `children`) | read-only popup; `footer` replaces Close |
| *(leaving a form with unsaved text)* | `UnsavedChangesGuard` (`hasChanges`, `replacesForm`) | asks with MSG_NEW_LEAVE_1 |
| *(no access, 403)* | `ForbiddenPage` · `errorPageStyles` | MSG08 in the outlined panel; the styles are shared with the other error pages |
| *(signed-out pages)* | `SignedOutPage` (`product`) · `SignInPage` (`product`, `title`, `error`) | running header; `SignInPage` adds the title plate and drawing |
| *(product mark in a shell)* | `LogoMark` | |
| *(screen not built yet)* | `ScreenPlaceholder` (`number`, `name`) | temporary, not a Figma component |

**StatusTag colours** (KAN-671): a colour is a meaning, so a new status takes the colour of its group. White with a 1.5 px
outline; only yellow is filled.

| Colour | Meaning | Statuses |
|---|---|---|
| Blue | waiting or in progress | Pending review · Open · Drafting… · AI drafted · Indexing · Confluence · Waiting for reporter · Handed to a Resolver |
| Green | done or working | Published · Active · Connected · Completed · Valid · Closed · Indexed · Simple · Solved · Closed, no response |
| Yellow | needs attention | Changes requested · Needs update · Needs Solution · Overdue · Reopened · Not opened · Complex · Waiting to complete · Due today |
| Red | failed or refused | Rejected · Failed · Error · Not connected · Index failed · AI could not draft |
| Grey | not in use | Draft · Expired · Unpublished · Deactivated · Removed · Deleted · In trash · Not in T-Solve · Not in Jira · No suggestion |

Popup look (Figma "Web/Modal"): 1.5 px navy outline, the name in the "Section title" style above a navy line. The question of
a `ConfirmDialog` is a sentence, so it stays in Inter and has no line. Toasts are white on navy; an `Alert` keeps the tint and
icon of its kind and a navy outline. `EmptyState`, `LoadingState` and `ErrorState` are 240 high with a 16 px message.
What antd takes as a prop and not as a token (loading ring, tab weight) is in `app/theme/component-config.tsx`.

Table look (Figma "Web/Table"): one 1.5 px navy outline round the rows, cell padding 12, header on bg/subtle with Small
Semi Bold titles, no tint on the sorted column. `DataTable` draws the outline itself, so a page puts no card around it;
inside a `SectionCard` the outline of the card is enough and the table has none.

**`/dev/kit` page** (dev builds only, any signed-in role): the common kit components (status tags, buttons, table,
states, cards, form fields, popups) on one page. Uploads, `DetailModal`, the signed-out layout and the `stacked` table
are not on it: see them in `src/shared/ui/`.

## 4. Rules

### U1 — Build screens from kit components and antd primitives only.
Banned outside `shared/ui/` 🔒 (`no-restricted-imports`): antd `Tag`, `Table`, `Modal` (incl.
`Modal.confirm`), `Upload`, `message`, `notification`. The lint message names the kit replacement.
*Why:* those are exactly the components whose T-Solve version adds rules (status colours, 20-row
pagination, MSG texts, upload limits). Using the raw one silently skips the rules.

### U2 — Lay out with antd first (`Flex`, `Space`, `Row`/`Col`, `Card`), CSS second.

```tsx
// ✅ Do
<Flex justify="space-between" align="center" gap="middle">…</Flex>

// ❌ Don't
<div style={{ display: 'flex', justifyContent: 'space-between', gap: 16 }}>…</div>
```

### U3 — Custom CSS only in a CSS Module next to its component, using token variables.

```css
/* features/wiki/pages/WikiHomePage.module.css */
.explorer {
  padding: var(--ant-padding-lg);
  border-radius: var(--ant-border-radius-lg);
  background: var(--ant-color-bg-container);
  box-shadow: var(--ant-box-shadow-tertiary);
}
```

```tsx
import styles from './WikiHomePage.module.css';
<div className={styles.explorer}>…</div>
```

- ❌ No hex/rgb colours, no pixel font sizes — use `var(--ant-…)` (`calc()` on a token is fine).
  The Figma text styles "Section title" 24 and "Number" 40 have no antd token: use `var(--font-size-section-title)` and
  `var(--font-size-number)` (`app/theme/archivo.css`). Two exceptions: icon glyph sizes in `shared/ui` and
  `shared/ui/ForbiddenPage/ErrorPages.module.css` may be in px; the landing page and sign-up (`features/signup`) set their own colours
  (once, in `baseDomain.module.css`) and display sizes (platform-console C17).
- ❌ No `style={{…}}` except for values computed at runtime (e.g. a chart width).
- ❌ No global CSS (the exceptions: antd's `reset.css`, the `@fontsource/inter` font files and
  `app/theme/archivo.css`, imported once in `main.tsx`), no
  `:global(.ant-…)` overrides, no `!important`. antd 6 changed many internal DOM
  structures; selectors on `.ant-*` internals break on upgrades. If a kit component needs a tweak, the
  FE Lead adds it in `shared/ui` (antd's `classNames`/`styles` props).
- *Why:* CSS Modules scope class names automatically, so two features can both write `.toolbar` without
  clashing — no naming scheme to remember, no cross-feature conflicts.

### U4 — The title is in the AppShell header; a page starts with its content.
The header (Figma "Web/App Shell": *Page title*, H1) shows the screen name from the route's `title`
([08](08-routing-and-access.md) §2) and sets the browser tab to "<title> · T-Solve". Pages inside the `AppShell` don't render their own H1. The Console
shell and the signed-out pages (sign-in, answer page, landing, sign-up) have no `AppShell` and render their own.
A page starts with a toolbar row (filters on the left, the primary action on the right — use `Flex`),
then the table or cards.

### U5 — Text and formatting.
UI text is English, copied from the SRS. Dates use `formatDate` / `formatDateTime` (dd/MM/yyyy HH:mm,
UTC+7). A date-only value from the API (`format: date`) has no time zone: format it with
`dayjs(value).format('DD/MM/YYYY')`. Required fields show `*` (antd does this via `required` rules). Status text only via `StatusTag`.

### U6 — Built for 1366 × 768; small screens must still work.
Design and test every screen at 1366 × 768 first; it must need no sideways scroll there. Below 992 px `AppShell` moves
the side menu into a drawer, so a page gets the whole width (user decision 24/12, before: desktop only). On a phone a
page may be long and a table may scroll sideways (or stack its rows, `DataTable` `stacked`), but nothing may be cut off, and panes that stand side by side must
stack (`@media (max-width: 760px)`). There is no separate mobile design.

## 5. App shell and menus

`AppShell` (Figma "Web/App Shell") = left side menu (224 px: logo + product name, then full-width
"Web/Menu Item" entries) + top bar (page title as H1, notification bell, user menu with **My Profile**, **Help** and **Log out**) +
content area. One shell for all roles; the menu items come
from `app/layout/menu-config.ts`, pre-filled with the menu of each role (UI design v3 decisions, D4):

| Role | Menu |
|---|---|
| Employee | Knowledge Chatbot · Wiki · Issue Assist |
| Ticket Resolver | Solutions · My Tickets · Knowledge gaps · Issue Assist |
| Project Manager | Review · Solutions · My Tickets · Knowledge gaps · Import · Issue Assist · Knowledge Dashboard · Jira Integration |
| Knowledge Manager | Wiki · Knowledge gaps · Knowledge Chatbot |
| Admin | User List · Workspace Settings · Jira Integration · Knowledge Dashboard · Audit Log |

A user with several roles gets one menu, `menuFor(roles)`: the menus in the order Admin, Project Manager,
Knowledge Manager, Ticket Resolver, Employee, each item only once (its first place).

The selected item follows the current route: the longest menu path the URL starts with, so detail screens
highlight their list (for example `/knowledge-gaps/…` → Knowledge gaps); My Profile highlights nothing. In dev builds running on
mocks (`VITE_API_MOCKING=true`) a small **user switcher** (bottom right) signs you in as any mock user — one
role or several — or signs you out; it is not in production builds. Menu changes need a UI-decision change first — they are not a feature's choice.

## 6. Checklist

- [ ] Every element on the Figma frame maps to a kit component or antd primitive.
- [ ] No banned antd imports, no hex colours, no inline layout styles, no `.ant-*` overrides.
- [ ] Title, labels and buttons match the SRS text exactly.
- [ ] Looks right at 1366 × 768; at 375 px nothing is cut off and panes stack.

---
*Last verified against code: 2026-12-28, KAN-696 — theme tokens, kit components, rules and menus.*

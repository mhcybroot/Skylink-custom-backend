# Skylink Custom Backend — Project Rules

## Communication & Workflow
- Reply concisely in **Banglish** (or Bengali when written in Bengali script) with clickable `file://` links.
- For major UI redesigns, present **3 best options + an interactive HTML example** before editing code.
- When asked to plan (`plan koro`), share the plan first and edit only after explicit approval (`go ahead`).
- Work on branch **`upgrade-design`**. Commit, merge into `main`, and push **only when explicitly requested**.
- Never commit `uploads/` (kept in `.gitignore`; Spring Boot creates it at runtime).

## Design System (`Latex Business Book` Standard)
- Reference `/home/mhcybroot/Projects/Latex/docs/DESIGN.md` for all UI work.
- Flat `#FFFFFF` surfaces with `1px #E5E7EB` hairline borders on `#F6F7F9` canvas — avoid heavy drop shadows, dark gradient heroes, glass blur, or bright purple/blue Bootstrap buttons.
- Colors: primary `#0F6B52` (emerald), success `#15803D`, danger `#C81E1E`, warning `#B45309`, navy table header `#1B3A57`.
- Typography: `Noto Sans` + `Noto Sans Bengali`; always use `tabular-nums` for numbers, amounts, counts, and timestamps.
- Use plain, human-readable status labels (`On Process`, `Waiting for Update`, `Follow Up`, `Solved`) instead of raw enums (`ON_PROCESS`, `WAITING_FOR_UPDATE`, `FOLLOW_UP`).
- Bottom dock clearance: `padding-bottom: 96px` on page containers; lift fixed bulk bars and toasts to `bottom: 86px–92px`.

## Zero-Popup & Inline UX Patterns
- Avoid popup modals and native browser `confirm()` / `alert()` dialogs whenever an inline pattern works.
- Prefer **Split-Pane Workspace**: left scrollable 2-row compact cards + right pinned Preview Drawer (so users never scroll back up).
- Include inline **`Details | History (N)`** tabs inside the Preview Drawer with auto-refresh and per-record cache invalidated on edit/delete/restore.
- Use **Inline Edit Mode** inside the Preview Drawer for edits (keep clean flat emerald modal only for `Add` or narrow mobile fallback).
- Use **3-Second Press-and-Hold Full-Button Fill Sweep** for destructive/restore actions (60fps `requestAnimationFrame`, text flips white at 45%, early release cancels cleanly, zero popup).
- Show **Inline Micro-Attribution** (`by {actor} · {date, time}`) directly under key fields and inside `Details` / `Notes` boxes (muted `#6B7280`, `tabular-nums`).
- Render history as a **Date-Grouped Diff Timeline** with filter chips (`All | Updates | Lifecycle` or `Changes | All`) — show `old → new` diff chips without repeating the raw description sentence.
- For complex forms/tools, use **Multi-Step Wizards** with a **Preview & Double Confirm** checkbox before submission/export; prefer searchable map/date pickers over manual typing.

## Role Scoping & Audit Rules
- Strictly scope role-specific UI changes (e.g., `!isAdminOrHr` for Employee-only views) without breaking `ADMIN` / `HR` views.
- Keep export actions server-guarded (`@PreAuthorize("hasAnyRole('ADMIN', 'HR')")`) when restricted.
- Update approval authority fields **only** when `status != oldStatus`; match bulk update log regexes carefully (`(^|[,:]\\s*)Status:`).
- Cross-pool leave fallback (`sickCoveredByCasual` / `casualCoveredBySick`) must remain consistent across quota & report calculations.
- Password policy: new passwords require min 6 chars + uppercase + lowercase + digit + symbol (with live meter); existing short passwords must still be accepted for login/verification.

## Technical Gotchas (Spring Boot + Thymeleaf + Bootstrap 5)
- `layout.html` discards child `<head>` — always place page-specific `<link rel="stylesheet">` tags **inside `<section>`**.
- `#wrapper` in `layout.html` has `overflow-x: hidden` — use fixed-height internal scroll on split-pane feeds (`max-height: calc(100vh - 205px..215px); overflow-y: auto;`) so the right drawer stays pinned.
- Bootstrap 5 does **not** include `.bg-teal` — define custom soft teal pill classes instead.
- Inline `<span>` elements ignore `width` / `height` — always set `display: block;` on progress bars/tracks inside buttons.
- `application.properties` activates `prod` profile (Thymeleaf caches templates) — after HTML/CSS/Java edits, kill & restart `./gradlew bootRun` and verify port `8083` is listening.
- Hibernate uses `ddl-auto=update` — new nullable entity fields auto-migrate safely.

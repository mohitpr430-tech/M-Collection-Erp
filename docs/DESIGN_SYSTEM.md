# DESIGN SYSTEM — M COLLECTION ERP

Visual language follows §19 tokens and the approved owner mockups (navy sidebar + white workspace, compact tables, restrained shadows — no gradients, no emoji UI, no decorative noise).

## Tokens (`frontend/src/styles/tokens.css`)

| Token | Value | Usage |
| --- | --- | --- |
| `--navy` | `#17365D` | sidebar, headings |
| `--blue` | `#2563EB` | primary actions, active nav, links |
| `--workspace` | `#F8FAFC` | app background |
| `--surface` | `#FFFFFF` | cards/tables |
| `--ink / ink-secondary / ink-muted` | `#0F172A / #475569 / #94A3B8` | text hierarchy |
| `--success/warning/danger` | `#16A34A / #D97706 / #DC2626` (+ soft variants) | status semantics |
| `--radius-sm/md/lg` | 4 / 6 / 10 px | restrained rounding |
| `--shadow-sm/md/drawer` | subtle | elevation |
| Typography | system Inter-like stack; sizes `--text-xs…hero` with `clamp()` | hierarchy without fixed px |
| Spacing | 4/8/12/16/20/24/32 | consistent rhythm |

## Components (`src/components/ui`)

Buttons (primary/secondary/ghost/danger/success, small), Field/Input/Textarea/Select (invalid + error states), Badge + StatusBadge (status→tone mapping), Modal & Drawer (esc-to-close, focusable, portals), TableWrap (horizontal scroll on mobile), Pagination (windowed, tabular numerals), EmptyState (M-monogram, actionable), ErrorState (retry), Spinner (aria-live), PageHeader (breadcrumb/title/actions), Toast host + `toast()` API, DebouncedInput (search).

## Layout

`AppLayout`: navy sidebar (logo M mark, nav filtered by permissions, user card, sign-out) + topbar (global search, notifications, profile) + content `max-width 1440`. Sidebar collapses into a Drawer under 768 px; KPI grids use `auto-fit minmax` so mobile is a designed single column, not a squeezed desktop. Tables scroll horizontally inside their container.

## States (every screen)

Loading (Spinner) · Empty (EmptyState with next-step action) · Error (ErrorState + retry; 409 concurrent-modification message) · Success (toast + server-refetch). Forms: inline field errors from server `fieldIssues`; optimistic-lock conflicts explained ("reload and try again").

## Accessibility

Semantic landmarks (`nav`, `main`, `role=tablist/tab`), labelled inputs, aria-live toasts, keyboard-closable overlays, focus rings via `:focus-visible`-equivalent box-shadow, colour contrast ≥ WCAG AA for body text.

## Responsive behaviour

Breakpoints 640/768/1024/1280. Mobile: single-column KPIs, drawer navigation, horizontally scrollable tables with min-widths, 92vw modals. No page-level horizontal scroll at 375 px (verified by construction — fluid `clamp()` sizing, no fixed widths).

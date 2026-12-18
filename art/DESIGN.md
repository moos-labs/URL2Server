# URL2Server — Material 3 design system

Seed: the Rack launcher icon — teal `#36E2C8` on navy `#172A42 → #09121F`.
Dense-but-breathable network-tool feel: tonal surfaces, no drop shadows,
no harsh borders, pill controls, dual-lane progress.

Visual reference: [`mockup.html`](mockup.html) (all screens, dark + light).

## Stitch design (2026-12-17)

Implemented from Google Stitch project `1816689103524376389`. Screenshots
+ exported HTML for all eight screens are in [`stitch/`](stitch/)
(active, history, add, share, servers, health, serveredit, browse).
Choices taken: deep navy `#09121F` background, teal `#36E2C8` primary,
cards `surfaceContainerLow` (`#131C29` dark) at 20dp radius with a
subtle outline and 16–20dp padding; gear + rack-icon title + teal `+`
top bar; underline tabs with a teal indicator; thick (~28dp) pill
progress bars with the text inside the bar (`% @ speed` left,
`done / total` right, readable on filled and unfilled parts);
status chips (Downloading/Completed teal-container, Paused amber +
filled Resume, Queued/Cancelled grey, Failed red + error line);
swipe slabs (Prioritize teal-dark, Pause amber-dark, Copy Path teal,
Delete red); add dialog with labels above 14dp outlined fields, paste
icon, "+ Add server" text action; share as a bottom sheet with drag
handle; settings server cards (protocol chip right, path, host:port)
with swipe hint and rounded-square teal FAB; health permission cards
with teal check-circle or filled Fix pill; server-edit form inside an
outlined card with Scan/Browse tonal chips inside the host/path fields;
browse dialog with folder header, chevron rows and an Up chip.

Deviations rejected (spec wins over Stitch):
- **Bottom navigation bar** Stitch added under Active/History —
  rejected, it duplicates the top tabs. No bottom nav anywhere.
- **History thin single bar + protocol chip** — rejected; history
  cards keep BOTH thick download/upload bars per spec.
- **Wrong repo link** in the health footer (`github.com/url2server/app`)
  — the footer links the real repo, `github.com/moos-labs/URL2Server`.
- Stitch's history swipe label "Path" is implemented as "Copy Path",
  and its paused-bar amber is kept for both lanes while paused.
Implementation: `res/values/colors.xml`, `res/values-night/colors.xml`,
`res/values/styles.xml`, and the helpers in `Ui.kt`. Every component reads
theme roles, so the scheme is dynamic-color friendly — swapping the seed
roles re-skins the whole app.

## Color tokens

| Role | Light | Dark |
|---|---|---|
| primary | `#00705F` | `#36E2C8` |
| onPrimary | `#FFFFFF` | `#00332C` |
| primaryContainer | `#9BF0DF` | `#00594D` |
| onPrimaryContainer | `#00201B` | `#9BF0DF` |
| secondary | `#3E6373` | `#A8C7D8` |
| secondaryContainer | `#D3E6EF` | `#24465A` |
| tertiary (upload lane) | `#1D6FB8` | `#7FC4F5` |
| tertiaryContainer | `#D6E9FA` | `#174A6B` |
| error | `#BA1A1A` | `#FFB4AB` |
| errorContainer | `#FFDAD6` | `#93000A` |
| surface | `#F8FAFC` | `#09121F` |
| onSurface | `#1E293B` | `#E2E8F0` |
| onSurfaceVariant | `#475569` | `#A9BCD1` |
| surfaceContainerLow (cards) | `#F1F5F9` | `#131C29` |
| surfaceContainer | `#EDF2F7` | `#182636` |
| surfaceContainerHigh (dialogs/discs) | `#E2E8F0` | `#1E344D` |
| outline | `#7C8DA6` | `#2D4A6E` |
| outlineVariant (hairlines) | `#CBD5E1` | `#1E344D` |

Semantic extras (fixed hues, both themes unless noted):

- Download lane = `primary` (teal); upload lane = `tertiary` (lighter blue).
- Swipe positive (Prioritize / Path / Edit): `#0B7A68` light, `#008572` dark.
- Swipe destructive (Delete / Cancel): soft red `#D64545` (panel token
  `#FF5252` darkened for white-label contrast).
- Swipe neutral (Pause): `#D97706` light, `#B45309` dark.
- Paused chip: `#FEF3C7`/`#92400E` light, `#4A3205`/`#FDE68A` dark.
- Notification accent: `#36E2C8` (failure `#D64545`).

History rows keep BOTH progress lanes (spec; the Stitch thin-bar
history variant was rejected, see above), plus status, size,
date/time, destination and the failure reason.

Status chips are tonal pills: Downloading/Completed =
primaryContainer, Queued/Cancelled = surfaceContainerHigh (grey),
Failed = errorContainer, Paused = amber above.

## Shape, spacing, type

- Radii: fields 14dp · cards 20dp · dialogs/sheets 24dp · chips and
  buttons fully round (pill); rack/folder icon containers 12dp
  rounded squares; FAB 16dp rounded square.
- Spacing: 16dp screen gutters · 12dp card gaps · 16dp card padding ·
  4dp segmented-track inset.
- Type: M3 scale — headlineSmall (dialog/empty titles), titleLarge
  (app bar, bold), titleMedium (card names), titleSmall (row names),
  bodyMedium/bodySmall (paths, reasons), labelLarge (tabs, sizes),
  labelMedium (chips, progress labels), labelSmall. Section headers are
  labelMedium uppercase, +0.08 letter-spacing, onSurfaceVariant.
- Elevation: tonal only. Cards = surfaceContainerLow + 1dp
  outlineVariant stroke, 0dp shadow. Dialogs = surfaceContainerHigh.

## Components

- **Top bar** (64dp): settings gear left, rack icon + `URL2Server`
  title, teal `+` right. Sub-screens: back + title + rack chip
  (rounded square) top-right. No bottom nav.
- **Underline tabs**: plain labels (Active|History, Servers|Health
  checks); selected is teal bold with a 3dp rounded teal indicator.
- **Transfer card**: pin icon (prioritized only) + filename
  (middle-ellipsis, titleMedium) + total size right; two THICK 28dp
  pill bars (download teal, upload a deeper teal tone, paused amber,
  failed red, cancelled grey) with text inside — `% @ speed` left,
  `done / total` right — drawn clipped so it reads on both parts;
  footer date/time left, status chip right, filled Resume when
  paused; error line in error color. History keeps both bars.
- **Swipe actions**: rounded slab matching the card, icon above label
  centered in the reveal — Prioritize teal-dark/teal, Pause
  amber-dark/amber, Copy Path bright teal/dark, Delete red/white,
  Edit teal-dark, Cancel red.
- **Add dialog**: 24dp shape, title, labels above outlined 14dp
  fields, paste icon in the URL field, "Destination server" label +
  "+ Add server" teal text right, dropdown field; Cancel text ·
  After Active tonal pill · Start filled teal pill. Share intent =
  bottom sheet variant with drag handle, no Add server.
- **Settings**: server cards (name + protocol chip right, path,
  host:port muted, resume note), swipe hint line, rounded-square
  teal FAB `+`; health permission cards (name left, teal
  check-circle or filled Fix pill right, reason below), footer
  version + `github.com/moos-labs/URL2Server` link.
- **Server edit**: form inside an outlined card, label above each
  outlined field with leading icon, Scan/Browse tonal chips inside
  the host/path fields right, password visibility toggle, Cancel
  outlined pill + Save filled pill row. Browse dialog: folder icon
  in a teal-container rounded square + Current Path + path header,
  folder rows (teal folder icon, name, chevron), `..` row with Up
  chip, Cancel/Select buttons. Scan picker rows stay icon + label.
- **Empty states**: rack/history/server line icon at 30% opacity,
  titleMedium headline, bodyMedium explanation, tonal action where one
  exists (Active, Servers).
- **Notifications**: rack small icon, teal accent, `Download x% ·
  Upload y%` progress text, "Transfer complete/failed" titles.

## Accessibility

- 48dp minimum targets (icon buttons, buttons, 52dp tab row,
  picker rows 56dp+).
- Content descriptions on every icon control, card, chip-bearing row
  and progress lane; decorative icons marked not-important.
- Text/background pairs use M3 on-color roles (≥4.5:1); swipe labels are
  white on darkened semantic hues.


## 2026-12-18 device-test fixes
- Share sheet opens fully expanded (skipCollapsed) + scrollable; selector and Start/After Active/Cancel visible.
- Add dialog buttons stacked full-width per Stitch narrow-safe screen (Start filled, After Active tonal, Cancel centered text) — one-row layout clipped Start.
- Swipe survives progress ticks: no rebind while swiping, bars update in place.
- Bars: right side transferred + arrow only (total beside filename); download fill yellow, upload fill green, dark in-fill text.
- Notification: ↓% ↑%.

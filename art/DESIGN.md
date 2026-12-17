# URL2Server — Material 3 design system

Seed: the Rack launcher icon — teal `#36E2C8` on navy `#172A42 → #09121F`.
Dense-but-breathable network-tool feel: tonal surfaces, no drop shadows,
no harsh borders, pill controls, dual-lane progress.

Visual reference: [`mockup.html`](mockup.html) (all screens, dark + light).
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
| surfaceContainerLow (cards) | `#F1F5F9` | `#0E1B2C` |
| surfaceContainer (tab track) | `#EDF2F7` | `#172A42` |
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

History rows drop the progress lanes (Ins critique,
INS-URL2SERVER-DESIGN-001): status, size, date/time, destination and
the failure reason instead. Active cards keep both lanes.

Status chips are tonal: Completed/Transferring = primaryContainer,
Queued = tertiaryContainer, Failed = errorContainer,
Cancelled = surfaceContainerHigh, Paused = amber above.

## Shape, spacing, type

- Radii: chips 8dp · fields 16dp · cards 20dp · dialogs 24dp · buttons,
  segmented control and icon discs fully round (pill/circle).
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

- **Top bar** (64dp): settings disc top-left, title + subtitle,
  filled primary `+` disc top-right (spec layout). Sub-screens swap
  settings for a back disc. All discs are 48dp targets.
- **Segmented tabs**: surfaceContainer pill track; selected segment is a
  filled primary pill with bold onPrimary label; labels carry live
  counts (`Active · 2`).
- **Transfer card**: pin icon (prioritized only) + filename
  (middle-ellipsis, titleMedium) + total size (labelLarge, primary);
  two progress lanes — icon + `Download 45% @ 3.2 MB/s` left,
  `done / total` right, 8dp rounded-cap bar on surfaceContainerHighest
  track; footer date left, status chip right, tonal Resume button when
  paused; error line in error color under the footer.
- **Swipe actions**: rounded tonal slab in the action color with white
  icon + label at the revealed edge (Prioritize/Unprioritize, Pause,
  Cancel, Path, Edit, Delete).
- **Dialogs**: 24dp shape, icon-disc header + title/subtitle where the
  dialog is a form (Add file); outlined 16dp fields with leading icons;
  exposed dropdowns; button hierarchy text Cancel · tonal secondary ·
  filled primary. Loading dialogs: M3 circular indicator + label.
- **Settings**: server cards (icon disc, name, middle-ellipsis path,
  protocol + resume chips, edit affordance), extended FAB
  `+ Add server`; health rows in one card with hairline dividers,
  Ready chip or tonal Fix button; version/repo footer card.
- **Server edit**: sectioned form (Connection / Credentials /
  Destination), Scan/Browse as tonal side buttons aligned to their
  field, password visibility toggle, full-width filled Save.
  Browse/scan pickers are icon rows (folder/server disc + label),
  56–60dp tall, ripple.
- **Empty states**: rack/history/server line icon at 30% opacity,
  titleMedium headline, bodyMedium explanation, tonal action where one
  exists (Active, Servers).
- **Notifications**: rack small icon, teal accent, `Download x% ·
  Upload y%` progress text, "Transfer complete/failed" titles.

## Accessibility

- 48dp minimum targets (icon discs, buttons, segments 44dp inside a
  52dp track, picker rows 56dp+).
- Content descriptions on every icon control, card, chip-bearing row
  and progress lane; decorative icons marked not-important.
- Text/background pairs use M3 on-color roles (≥4.5:1); swipe labels are
  white on darkened semantic hues.

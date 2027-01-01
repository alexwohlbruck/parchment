# Surfaces, lists and rows (Apple apps)

One rule set for what every sheet, card, list and row in the iPhone, iPad, Duo and Mac apps is drawn on. It follows the HIG (Materials, Sheets, Lists and tables) and what Apple Maps does on iOS 27. Every rule lives once in `ios/Parchment/components/ui/`: `Surface.swift`, `InsetCard.swift` and `RowLabel.swift`. Screens use those and never pick a fill themselves. `SurfaceRulesTests` fails the build on an opaque system background, a `presentationBackground`, an unstyled grouped list or a plain list with section headers outside `components/ui/`. Buttons are in [buttons.md](buttons.md).

## What Maps does

Captured on iOS 27.0 (iPhone 18 Pro and iPad Pro 13-inch):

- **iPhone sheets are glass below full height and opaque at full height.** At the peek and half detents the search card, results and place card are Liquid Glass. Dragged to full height, the system turns the sheet opaque, and Maps draws the grouped background on it: `#F2F2F7` in light, `#1C1C1E` in dark. Its sections are white (`#2C2C2E` in dark) platters on that background, the stock inset-grouped look. Maps never sets a custom sheet background.
- **The iPad card and the Mac sidebar stay glass at every height**, with translucent neutral platters.
- **Map Modes** is a fitted glass card. The selected mode is marked with the accent, not with a tinted fill.

## Rules

1. **Sheets keep the system background.** Below full height a sheet is glass; at full height the system makes it opaque and the page shows the grouped background, as Maps does. Never call `presentationBackground`, and never put `Color.white`, `.systemBackground`, `.secondarySystemBackground` or `.background(.background)` behind sheet, card or list content.
2. **Pages read their surface.** `Surface` is `.glass` (a sheet below full height, the iPad card, the Mac pane) or `.opaque` (a sheet at full height, or Reduce Transparency). `sheetDetents` sets it from the current detent, `FloatingSheet` and `MacPagePane` set `.glass`. `surfaceBackground()` draws the page: clear on glass, grouped at full height. `sheetDetents` already applies it.
   Every sheet takes its heights from `sheetDetents`, never `presentationDetents`, or its platters come out opaque on the glass. Pages in a sheet's navigation stack also call `clearsPushedBackground()`, because the stack paints an opaque background behind a pushed page.
3. **One grouped style.** Every `Form` and inset-grouped `List` gets `.groupedList()`: hidden scroll background, the surface's page behind it, platter cells and 44 pt minimum rows. Content that groups itself outside a list (callouts, stat strips, cards, the dashboard's tiles) uses `.insetCard()`, the same platter. The platter is `secondarySystemGroupedBackground` on an opaque page and `tertiarySystemFill` on glass, so it reads as a lifted section on both.
4. **One row.** Rows are `RowLabel` (icon, title, optional secondary line) inside the stock control that supplies the trailing accessory: `Toggle` for a switch, `NavigationLink` for a chevron, `Picker` or `LabeledContent` for a value, `RowCount` for a count. Rows are at least 44 pt tall, use the system list insets, and their separator starts at the title, not at the icon.
5. **Icons are plain accent symbols** in `RowIcon`, a 32 pt column (scaled with Dynamic Type) at the body size, large symbol scale. Lucide icons the user or web chose use `RowIcon(lucide:)` in the same column and colour. A coloured tile (`RowIcon { ItemIcon(...) }`) appears only where the colour is the user's data, such as a collection's or a canvas's.
6. **Selection uses the button system.** A choice among a few options (base map, filters) is `ActionTile(prominent:)` or `.chipButton(selected:)`: accent-filled while selected. Appearance previews mark the selected one with an accent border, as Maps' Map Modes does. Toggles use the stock tint.
7. **Section headers are stock** `Section("…")` headers in lists. Pages built from stacks rather than lists use `SectionHeader`. A plain list with headers uses `.sectionedList()` instead of `.listStyle(.plain)`: the Mac pins a plain list's header on a white bordered platter, so there its headers scroll with their rows, as Maps' sidebar sections do. iPhone and iPad keep the plain list's pinned headers.
8. **Pinned bars have no fill.** Use `safeAreaBar` or `bottomActions`, which blur what scrolls beneath. Never `.background(.bar)`, and never a glass card inside a glass sheet.
9. **Solid icon tiles let the glass through.** `ItemIcon` does this itself from the surface.
10. **Knockouts are not surfaces.** The ring around a badge or the hollow of a route node uses `Color.knockout`, and only at glyph size.
11. **The Mac Settings window follows System Settings.** Its sidebar is a stock `.sidebar` list of single-line `Label`s at 32 pt, with the system selection and a compact account row. Its pages sit on the `.glass` surface, so the window's background shows behind grey platters; titles go in the toolbar, and a row's description becomes its tooltip.

## Components

| Need | Use |
|---|---|
| A `Form` or grouped `List` | `.groupedList()` |
| A plain `List` with section headers | `.sectionedList()`, with `.bareRows()` on its content |
| A card, callout or well in page content | `.insetCard(cornerRadius:)` |
| A one-line callout | `InlineNotice` |
| A page's background | `surfaceBackground()`; `sheetDetents` applies it |
| A row label | `RowLabel(_:subtitle:systemImage:)`, `RowLabel(_:subtitle:icon:)`, or `RowLabel(icon:subtitle:) { title }` |
| A row icon | `RowIcon(systemImage:)`, `RowIcon(lucide:)`, `RowIcon { ItemIcon(...) }` for user colour |
| A trailing count | `RowCount(count:)` |
| A pinned column or header's mask | `@Environment(\.surface)`, then `surface.page` |
| A badge ring or node hollow | `Color.knockout` |

## Deviations from the brief

- **Full-height sheets are opaque, not glass.** Maps keeps the system's opaque full-height sheet on iPhone, so we do too; the difference from before is that the page is now the grouped grey with platters, never white rows on a white sheet.
- **The dashboard's launcher tiles keep their colours.** They are a launcher grid, like Maps' Places row, not list rows.

## Exceptions

- `ItemIcon` backs remote images with an opaque tile so logos with transparency stay legible.
- Guidance, CarPlay, widgets, Live Activities and the watch follow their own platform's surfaces.
- Map annotations (markers, pins, vehicle plates) draw on the map, not on a surface.

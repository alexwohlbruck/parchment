# Android design rules

One rule set for the Android phone, tablet and foldable app. It follows Material 3 (m3.material.io: buttons, bottom sheets, lists, chips, top app bars) and takes Google Maps for Android as the visual reference. It does not copy the Apple apps' look; their button rules are `buttons.md` in this folder.

The rules live in `android/app/src/main/java/app/parchment/components/ui/`. Screens use those pieces and stock M3 components, and never pick a colour or button style themselves. `DesignRulesTest` (`app/src/test/.../components/ui/`) scans every screen outside `components/ui` and `widgets/` and fails the build on a white or black background, an outlined button or card, or a hand-picked `ButtonDefaults` colour.

Widgets (Glance), Wear OS and the car screen follow their own platform's styles and are outside this rule set.

## Surfaces

One container role per level, all from the Material You scheme (`Surfaces.kt`):

| Level | Role | Token | Used by |
|---|---|---|---|
| Base | `baseContainer` | `surfaceContainerLow` | Bottom sheets, the tablet side panel, full-screen pages and dialogs (`PageScaffold`), Settings, pinned sheet headers and footers, guidance's sheet and route preview |
| Grouped | `groupedContainer` | `surfaceContainerHigh` | Cards and grouped blocks of rows on the base: Settings sections, the Layers overlays group, basemap options, place cards, timeline totals, stats cards, dashboard tiles |
| Inset | `insetContainer` | `surfaceContainerHighest` | Fields, tracks, placeholders and badges inside a grouped block or on the base |
| Floating | `floatingContainer`, ink `onFloatingContainer` | `primaryContainer` | Controls over the map, tinted by the accent or the wallpaper: map buttons, zoom, compass, attribution, the weather pill, street view's controls |

1. **No raw white or black.** Never `Color.White` or `Color.Black` as a background, and no `Color(0xFFFFFFFF)`. Scrims are black at an alpha (`Color.Black.copy(alpha = …)`); that is allowed.
2. **No outlined cards.** `OutlinedCard`'s container is `surface`, which reads as a white card on a sheet in light mode. Grouped content is a filled `Card` on `groupedContainer`.
3. **Full-screen pages use `PageScaffold` and `PageTopAppBar`** (or `pageTopAppBarColors()` on a flexible app bar), so a page, its bar and its bottom bar are all `baseContainer`, like a sheet.
4. **Selected option cards** (basemap, privacy) are `secondaryContainer` with a 2 dp `primary` border. Unselected cards are `groupedContainer` with no border.

### Exceptions

- **Brand logos** sit on white, the colour they were drawn for, in light and dark. Only `LogoTile` draws that white.
- **A QR code** keeps a white quiet zone so it scans (`TransferIdentityDialog`).
- **Map and imagery content** (markers, route-builder handles, street view's backdrop) is drawn on the map, not on a surface.
- **Data colours**: a collection's colour, a transit line's colour, category colours and travel-mode colours are user or map data (00c).

## Buttons

| Button | Use | Component |
|---|---|---|
| The screen's one primary action: Directions, Start, Save, Send | At most one per screen | `Button` (filled) |
| Secondary actions beside or below it: Call, Website, Share, See history | Every secondary action | `FilledTonalButton` |
| Low-emphasis actions in dialogs and inline: Cancel, Show more | Dialog actions, inline links | `TextButton` |
| Deleting or anything that can't be undone | Dialog confirm, inline | `DestructiveTextButton`. Never a filled red button |
| Toolbar and app-bar actions: Share, More, Filter, Refresh | Bars, sheet headers, row trailing actions | `IconButton` |
| Floating map controls | Over the map | `MapControlButton`, a 48 dp circle with a 24 dp icon that squares off while pressed; `MapControlGroup` for related ones (zoom, floors) in one 48 dp capsule. Locate is the same button filled with `primary`, as is a control that is on; its icon fills in while following. All share `MapControlMetrics`: one centre line, 8 dp apart, 3 dp elevation |
| A toggle or a value that opens a menu | Filters, "Leave now ▾", sort | `FilterChip` / `DropdownChip` (see Chips) |

1. **One filled button per screen.** Everything else beside it is tonal, so secondary actions look the same on every screen. There are no outlined buttons.
2. **Close and Back on a sheet** are standard icon buttons (`SheetBackButton`, `SheetCloseButton`) at the end of the title row: title, then the view's actions, then Back, then Close. A view whose route sets `SheetMeta.headerControls` draws them in its header (`SheetHeader` does it for you); any other view gets the same buttons floating at the sheet's top end (`SheetActionButtons`). Never a tonal or filled disc.
3. **Close and Back on a full-screen page** sit at the start of the top app bar, as Material's full-screen dialogs do: ✕ for a task dialog, ← for a page in a stack.
4. **Removing an item from a row** (a recent search, a queued edit) is a plain `IconButton` with a 20 dp ✕, never a filled circle.
5. **Over a coloured surface** (transit guidance's line-coloured card), buttons take the surface's ink. `TransitStageCard` is the one file allowed its own button colours.

## Rows and density

`CompactListRow` is the one list row: an optional leading icon, a headline, optional supporting text and an optional trailing toggle, count, menu or chevron.

- **48 dp minimum** for one line, growing to fit two, as compact as the web. `ListItem`'s 56 and 72 dp heights aren't used for content lists.
- **16 dp start padding**, 12 dp between the icon and the text, `bodyLarge` headline in `onSurface`, `bodyMedium` supporting text in `onSurfaceVariant`.
- **Dividers inset to the text**: start the divider where the headline starts (16 + icon + 12 dp). Full-width dividers only separate sections.
- **Grouped rows** (Settings, the Layers overlays) use Material's segmented list shapes on `groupedContainer`, with the gap between segments instead of dividers.

## Icons

- **Plain icons**, tinted `onSurfaceVariant` in rows and tiles (`CompactListRow` and `SettingsSection` set it for their leading slot). `primary` marks a selected or active state, not a category.
- **Coloured tiles only for data colours**: a collection's colour and icon, a place's category, a friend's avatar. App navigation (Settings pages, the dashboard's Library tiles) uses plain icons.
- Icons are 24 dp in rows and app bars, 20 dp in compact controls, `FilterChipDefaults.IconSize` in chips.

## Chips

- **`FilterChip`** for anything that toggles or filters, with M3's one selected style (`secondaryContainer`). Never override chip colours. A frequent-place toggle, Open now, a search filter.
- **`DropdownChip`** for a chip that opens a menu: a `FilterChip` with a trailing ▾, selected while its value isn't the default ("Leave now ▾" turns selected once a time is set; sort never does).
- **`AssistChip`** for one-shot actions in a scrolling row (route builder's Reverse, Out & back).
- **`InputChip`** for removable applied filters.
- **Quick edit's yes/no/unset tags** are the one tri-state chip: selected for yes, a struck-through label on `insetContainer` for no.
- No outlined buttons or hand-tinted buttons standing in for chips.

## Horizontal strips

- **No fades or masks** at either edge. The last visible item is cut off by the screen edge, which shows there's more.
- **`contentPadding`** of 16 dp on the row lines the first item up with the content above; never pad the row itself, or items clip at the padding instead of the screen edge.
- 8 dp between items (6 dp for countdown chips).

## Motion

No crossfades between screens (00c). Sheets and panels use the shared-axis transitions in `Motion.kt`.

## Checking

- `./gradlew :app:testDebugUnitTest --tests '*DesignRulesTest*'` runs the scan.
- Screenshots: `scripts/native-test-server`, signed in as the full-privileged test user, light and dark, phone and tablet.

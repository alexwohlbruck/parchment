# Android design pass

A whole-app pass over the Android app (December 2026) against Google Maps and the Pixel system apps, following [parity.md](parity.md) step 4, [00c](features/00c-motion-and-color.md) and [02](features/02-layout.md). Shots are on the `Medium_Phone_API_35` emulator (1080 × 2400, 420 dpi), plus 360 dp (density 480), font scale 2.0, a 1280 × 800 dp tablet, and a 2208 × 1840 foldable in book posture.

## Findings

| Area | Screen | Issue | Fix |
|---|---|---|---|
| Sheets | Library, Lookout, Timeline, Ask, Offline maps, notes, quick edit, archive | Close floated in its own row above the title, about 34 dp higher than the title. Trailing actions (Add friend, the Timeline menu) stopped 104 dp short of the edge, mid-row | `SheetHeader` draws back and close at the end of the title row, after the view's actions, when the route sets `SheetMeta.headerControls`. These routes now do, as Place, Search and Directions already did. The drag handle overlaps the row, as on Place |
| Sheets | Timeline | `TimelineTitleRow` duplicated `SheetHeader` | Deleted; Timeline uses `SheetHeader` |
| Colour | Notes, onboarding, quick edit, place header and card, departures | Five hand-written greens and ambers (`0xFF16A34A`, `0xFF2E7D32`, `0xFFF59E0B`…), plus a `forest600` defined in the place header and imported elsewhere | One set in `components/ui/StatusColors.kt` (`PositiveColor`, `NegativeColor`, `WarningColor`, `WarningContainer`), all from the palette |
| Colour | Quick edit header | A literal emerald disc with a white pencil | `primaryContainer` / `onPrimaryContainer`, so it follows Wallpaper colours |
| Colour | Feedback screenshot thumbnail | Remove button in literal black and white | `inverseSurface` / `inverseOnSurface` |
| Colour | Offline storage meter | `Color.Gray` for parts with no hue | The palette's ink 400 |
| Motion | Place bike share | Counts crossfaded on change | They tick over like departure times. `TickingText` moved to `components/ui` for both |
| Directions | Stop fields | 56 dp outlined boxes, heavier than Google Maps' fields | 48 dp filled fields (`surfaceContainerHigh`, 12 dp corners, no indicator). A leg row below joins the field's bottom corners |
| Directions | Toolbar | View, Preferences and Refresh were 32 dp outlined circles, which looked like web buttons | Standard icon buttons with 20 dp glyphs, ending level with Close |
| Account, onboarding | Empty profile photo | A thin black-outlined circle with a 24 dp camera icon | A tonal circle with a camera icon at 40 % of its size, like Contacts |
| Lookout | Friend's location sharing row | "1 hr left" as a trailing text button pushed the title onto two lines at 360 dp | The time sits under the title in the accent colour and still opens the duration menu |

## Checked and left alone

- **Settings** already follow Pixel Settings: grouped rounded sections, 48 dp rows, plain 20 dp glyphs, and values capped at 112 dp so titles keep their width.
- **Map controls:** the compass (40 dp `surfaceContainer` disc, vector needle), attribution disc, Layers and Locate match 02's spec in light and dark.
- **Offline indicator:** a 40 dp tonal icon button beside the account button, with a count badge. It's quiet enough next to the avatar.
- **Crossfades:** the only `Crossfade` left is sign-in to app, which 00c allows. Every other `AnimatedContent` uses shared axis X or a numeric roll.
- **Large text (2.0):** rows grow and truncate rather than clip. Icons keep their dp size, as on Pixel.
- **Tablet and foldable:** floating sheets, Settings as two panes, and the book posture split all lay out without overlap.
- **Notification:** the live guidance notification (`notification-fixture riding`) uses the system template with the progress bar. Nothing to change.
- **Literal colours that remain** are 00c's documented exceptions: map content (off-screen pin, region frame), the speed-limit sign, vehicle illustrations, brand plates, QR code background, approach-race zones, the onboarding welcome tile, and accent swatches.

## Not changed, and why

- **Onboarding passkey and recovery-words steps** put their buttons inline, while the other steps pin Continue in a bottom bar. Those steps are shared with the identity dialogs in Settings, so moving the buttons means splitting their layout from their logic. That belongs with a change to 13, not here.
- **Tablet search position:** Google Maps puts search at the top start on tablets. Ours keeps the dashboard at the bottom start, as the web does. Changing it is a layout decision for 24, not a polish fix.
- **Place, search results, guidance, route preview and transit lines weren't shot with data.** The local API wasn't running. Production answers only signed-in requests, and the brief rules out a production session. These screens were reviewed in code against 10, 14 and 15. Their spacing was set in those features' own design passes.
- **Widgets** can't be added to the launcher without a manual drag, so they weren't shot. Their colours come from Glance's dynamic scheme.
- **Out of scope** (another agent): the route builder, layer editor, route pages and charts, and the Library Routes tab.

## Shots

Before and after shots are in `/tmp/parchment-native/design-android/{before,after}/`, under the same names. Pairs:

- `light-library`, `light-lookout`, `light-timeline`, `light-ask`: close in the title row
- `light-directions`, `dark-directions`: filled stop fields and plain toolbar icons
- `light-onb-profile`: tonal photo button
- `small-lookout`: sharing time under the title at 360 dp

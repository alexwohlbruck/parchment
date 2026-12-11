# iOS design pass (2026-12-11)

A whole-app pass over the iOS app after the feature set was complete, following [parity](parity.md) step 4, [00c](features/00c-motion-and-color.md) and [02](features/02-layout.md). Shots were taken on iPhone 17 Pro (light, dark, AX5 text), iPhone SE (3rd generation) and iPad Pro 11-inch. They are kept in `/tmp/parchment-native/design-ios/` (`before/`, `after/`, `pairs/`, and contact sheets `before/sheet*.png`, `after/*.png`).

The route builder, layer editor, route pages and charts, the Library Routes tab and custom layers in the Layers sheet had their own pass, in [Routes and layers](#routes-and-layers) below.

## How the shots were taken

The local API wasn't running. Signed-in screens used a session token against an unreachable server, with the debug fixtures: `-friends-fixture`, `-timeline-fixture`, `-tile-status-fixture`, `-frequents-fixture`, `-admin-fixture`, `-onboarding <step>`, `-about <page>`, `-palette open` and `-dynamic-type ax5`. Location was pre-granted with `simctl privacy grant location-always`, so the system prompt doesn't cover every shot.

## Findings and fixes

| Screen | Issue | Fix |
|---|---|---|
| Every sheet with an inset card (place details, departures, service alerts, route detail menus, trip timeline, Timeline totals, collection form, onboarding steps, identity and recovery words, search suggestions' recent places) | About 30 hand-written wells mixed four fills (`tertiarySystemFill`, `.fill.tertiary`, `.fill.quaternary`, `secondarySystemFill`) and radii of 10 and 12, some without continuous corners | One `insetCard()` modifier (`components/ui/InsetCard.swift`): `tertiarySystemFill`, 12 pt continuous corners |
| Directions, trip detail, departures, offline notices | Four one-line callouts (time zone, switched trip, no more departures today, offline data) each had their own padding (8/6/12), font (`.caption`, `.footnote`, `.subheadline`) and radius | `InlineNotice`: a symbol and a footnote on the inset card, secondary or tinted. `OfflineDataNotice` now uses it |
| Place, Search, Directions, Transit line | The offline empty state was hand-written five times, with and without the description, and with small and regular Retry buttons | All use `OfflineListState` (moved from `CollectionsView` to `components/offline/`). Directions gains the description it was missing |
| Lookout, Ask, Offline maps | Root content-sheet pages used inline titles while Library, Directions and Timeline use `inlineLarge` (02). Lookout's title also moved between centred and leading as its toolbar changed | Dropped the `.inline` override; all root pages share the large leading title |
| Library, Canvases, Trips, Layers empty states | Actions were `.controlSize(.small)`, while Place, Search and Directions used the regular size | Standard bordered buttons everywhere |
| Lookout, friends (iPhone SE, iPad card, AX sizes) | "1 hr left" sat between the title and the switch, so "Location sharing" wrapped onto two lines at default text size on narrow widths, and broke mid-word ("Lo-catio") at AX5 | The time left is the row's second line, as Find My's Share My Location |
| Timeline totals at AX sizes | The three columns hyphenated their labels ("Dis-tance", "Mov-ing") and cut off the values | At accessibility sizes the card stacks the three totals as rows |
| Count badges, Save's collection count, canvas annotation glyphs | Fixed 9–10 pt type that ignored Dynamic Type | `scaledFont` relative to `.caption2`, capped at AX1/AX2. The canvas glyph, written twice, is now `AnnotationToolGlyph` |

## Before and after

- `pairs/lookout.png`: large title; time left under "Location sharing"
- `pairs/lookout-xl.png`, `pairs/timeline-xl.png`: AX5 layouts
- `pairs/ask.png`, `pairs/offline-maps.png`: large titles on root pages
- `after/se.png`, `after/ipad.png`: narrow and wide layouts after the pass

## Checked and left as they are

- **About's serif title.** [29-about](features/29-about.md) asks for the system serif (New York) for *Parchment Maps*. This is the only serif in the app, and it is deliberate.
- **Pickers that wrap under their label in Settings** ("North up only", "Balanced"). This is the system `Form` layout for a menu picker that doesn't fit beside its label, as in iOS Settings.
- **Empty-state buttons look small.** `ContentUnavailableView` sizes its own actions; they now all use the same style.
- **Dashboard gap between Library and Navigation** when signed in to an unreachable server. The frequents row keeps its height while bookmarks load, so the half height stays put (13c). With bookmarks (`-frequents-fixture 3`) the row fills the gap.
- **iPad compact card truncates "Invitations 1"** in Lookout's segmented control at 320 pt. A segmented control can't badge a segment, and moving the tabs to another control is a behaviour change, so this is left for a follow-up.
- **Fixed-point glyphs inside fixed frames** (brand letters, street view peek badge, speed sign). They are drawn to the frame's size, so scaling the type alone would overflow it.
- **Place card, directions results, guidance, transit boards, street view imagery, widgets and Live Activities.** These need a server or a lock screen to render, so this pass only covered their empty, offline and loading states. They need a pass against a running API.

## Tests

`ParchmentTests`: 2,287 passed, 1 skipped. No UI test relied on the presentation that changed. `TransitLineScreenshots` still finds the "Try again" button through the shared offline state. `bun scripts/export-native-strings.ts --check` passes, and no strings were added.

## Routes and layers

A second pass over the route builder, route pages and their charts, the Library Routes tab, the layer editor and custom layers in the Layers sheet, compared with Apple Maps' custom routes and Komoot. Shots were taken on iPhone 17 Pro (light, dark, AX5), iPhone SE (3rd generation) and iPad Pro 11-inch (M5), against a throwaway stand-in server that faked the session and held routes and layers in memory. It forwarded read-only GETs and route calculations to production without credentials, and was deleted afterwards. `RouteDesignScreenshots` drives them. Before and after shots are in `/tmp/parchment-native/design-routes/` (`before/`, `after/`, `pairs/`).

| Screen | Issue | Fix |
|---|---|---|
| Elevation chart (builder, route page) | The highest elevation, `0` and the length sat in capsules on top of the plot and hid the line at both ends. The chart had its own fill inside the stats card's fill | The highest and lowest elevations are dashed gridlines labelled on the trailing edge, and `0` and the length sit under the plot. The chart's own background is gone |
| Chart scrub | The callout was pinned to the chart's top centre and covered the profile wherever the finger was. On the iPad it drew as a black box, because a material doesn't render inside a Charts annotation | The callout follows the finger above the plot, over the summary, which hides while scrubbing, as in Health and Stocks. It leads with the elevation. A dot in the mode colour marks the point on the line. Solid grouped background |
| Builder at AX sizes | The shaping row's six 44 pt glyphs and the stats row forced the content wider than the sheet. Everything was centred and cut off on both sides ("low roads", "Incli") | The icon rows (modes, undo, shaping) are capped at xxxLarge, as toolbars are. The stats, figures and profile header stack at accessibility sizes, and the surface legend wraps |
| Builder shaping row | Six unlabelled glyphs: Undo, Redo, Reverse, Out & back (a repeat arrow) and Close loop (a rotate arrow) couldn't be told apart | Undo and Redo sit beside the mode picker. Reverse, Out & back and Close loop are labelled glass tiles like Maps' action row (`ActionLabel`), with More last. Out & back uses the U-turn glyph its turnaround marker shows. They fall back to bare glyphs when the labels don't fit |
| Builder options | *Paved only* used `square`, which read as an unticked checkbox | `road.lanes` |
| Builder hint, stats card, route page card | `.fill.quaternary` at 16 pt corners | `insetCard()`. A routing error is a red `InlineNotice` |
| Route page | Titled "Route", with the name repeated small under it beside a ghost icon. Directions, Share and GPX were three pill buttons of different widths under the stats | The name is the title, with the mode (and *Private*) as its subtitle. The actions are Maps' equal glass tiles, Directions prominent, above the stats |
| Layer editor on the iPad card | The bar held Back, preview, Save and Close, so the 320 pt card dropped the title. The fields sit below half height, and the keyboard left the card too short to reach them. 27b couldn't reach the tile URL field | Save is the iOS 26 confirm checkmark (`Button(role: .confirm)`), and the preview eye moved beside the Source, Style and Options tabs. The title fits again. Any keyboard in the editor raises the card (or sheet) to full, so every field can be reached and typed in |
| Layer editor Source | The Data source row's separator started under its value, not its label | Separator aligned to the row's leading edge |

### Not changed, and why

- **The iPad card doesn't grow before its content scrolls.** On the phone, scrolling a sheet first raises it to full (02). The iPad card only moves from its top edge, so the route page's chart is scrolled to inside the half card. That's the card's behaviour (`FloatingSheet`), shared with every page, so it belongs in a shell change.
- **Long route names** are cut off in the inline title. The full name shows in the list and the share sheet. Wrapping the title would mean a custom header.
- **The callout can cover the stats line** when a route has four profiles. That only lasts while the finger is down, and a taller chart would push the figures below half height.
- **Map arrows and colour legends.** The direction chevrons and the profile line (27b) read clearly in light and dark at the shot zooms. The surface bar's legend already names every colour.
- **The Routes tab, import sheet and Layers sheet's custom rows** were shot with data, empty and at AX5, and match Library's other tabs. The offline state couldn't be forced: pointing at a closed port shows the empty state, because the store reads it as a signed-in empty library.
- **The save sheet and the style import sheet** already use system forms.

### Tests

`ParchmentTests` pass. `RouteDesignScreenshots` passes on iPhone 17 Pro and iPhone SE. On the iPad, `test1Builder`'s second save can't find the name field after a relaunch, which is test timing, not the app. `bun scripts/export-native-strings.ts --check` passes, and no strings were added.

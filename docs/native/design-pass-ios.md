# iOS design pass (2026-12-11)

A whole-app pass over the iOS app after the feature set was complete, following [parity](parity.md) step 4, [00c](features/00c-motion-and-color.md) and [02](features/02-layout.md). Shots were taken on iPhone 17 Pro (light, dark, AX5 text), iPhone SE (3rd generation) and iPad Pro 11-inch. They are kept in `/tmp/parchment-native/design-ios/` (`before/`, `after/`, `pairs/`, and contact sheets `before/sheet*.png`, `after/*.png`).

The route builder, layer editor, route pages and charts and the Library Routes tab were out of scope, because another branch was changing them.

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

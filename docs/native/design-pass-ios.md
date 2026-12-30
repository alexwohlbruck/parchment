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
- **Place card, directions results, guidance, transit boards, street view imagery, widgets and Live Activities.** These need a server or a lock screen to render, so this pass only covered their empty, offline and loading states. The [second pass](#second-pass-live-data-2026-12-11) shot them with real data.

## Tests

`ParchmentTests`: 2,287 passed, 1 skipped. No UI test relied on the presentation that changed. `TransitLineScreenshots` still finds the "Try again" button through the shared offline state. `bun scripts/export-native-strings.ts --check` passes, and no strings were added.

## Second pass: live data (2026-12-11)

The screens the first pass could only see empty, shot with production data. Shots are in `/tmp/parchment-native/design-ios-2/` (`before/`, `after/`, and `pairs/` with before on the left).

The route builder, layer editor, route pages and charts and the Library Routes tab were again out of scope.

### How the shots were taken

- **Data:** a throwaway Bun proxy on `localhost:5099`, launched with `-parchment-selected-server http://localhost:5099 -session-token design-pass`, since the local API wasn't running.
  - It answered `auth/sessions/current` with a fake user and empty permissions, and returned 404 for account paths (`users/me`, `library`, `friends`, `devices` and so on).
  - It refused every write with 405. The read-only POSTs (`/directions`, `/directions/estimates`, `/directions/reroute`, `/directions/alternatives`, `/search/category`, `/search/brand`, `/search/along-route`) went to production, as did every other GET, with no session.
  - It recorded responses and replayed them. It has been deleted.
- **Driving the app:** a temporary UI test, deleted afterwards, read its launch arguments and a list of tap, wait and screenshot steps from `TEST_RUNNER_*`. It was used for trip detail, guidance (`-expand start -simulate 2–6`) and street view.
- **Lock Screen and Home Screen:** `-platform-fixture YES`, `-activity-preview drive|transit-waiting|transit-riding|departure`, and the existing `PlatformScreenshots` tests (`testShowLockScreen`, `testAddHomeScreenWidgets` with pages `0,1,2,3`).
- **Devices:** iPhone 17 Pro in light, dark and AX5 (`-dynamic-type ax5`), iPhone SE (3rd generation), and iPad Pro 11-inch (M5) in light and dark.
- **Places:** Amélie's (`node/3313321873`), Mint Museum Uptown (`way/131139755`), CTC/Arena (`way/1186330002`), the West Trade St at Church St stop (`node/9215059836`) and the LYNX Blue Line (`886/501`), all in Charlotte.

### Findings and fixes

| Screen | Issue | Fix |
|---|---|---|
| Place card, one-line names (`pairs/place-poi-full.png`) | The title row was as tall as the 44 pt Close room, so a one-line name had about 20 pt of air under it instead of 10's 4 pt. The name's first line also sat about 11 pt above Close's centre | `PlaceTitleRow` reserves only a line's height for Back and Close and lets them overhang it by 8 pt each way. The row moves down 8 pt, so the name's first line lines up with Close. The transit line header uses the same row |
| Place card actions | Mint Museum showed six buttons (Directions, Call, Website, Save, Share, More); 10 allows five | When Save, Call and Website would all show, Website moves into More |
| Place card at AX5 (`pairs/ax-place-stop.png`) | The 52 pt tiles grew their text: symbols spilled out of the tiles, "Share" was clipped off the edge, and the name was cut off at two lines | `ActionTile` caps its text at xLarge and shows the large content viewer on long press. At accessibility sizes the name wraps up to four lines |
| Station address (`pairs/place-station.png`) | CTC/Arena has a city but no street, so the Address row showed a blank line with "Charlotte, NC" under it in secondary | `AddressLines.rows` makes the city the value when there's no street (tested) |
| Stop departures (`pairs/place-stop.png`) | The next run wrapped ("1h / 13m") and later runs were cut off mid-number ("1h 32m, 6:…") | The next run never wraps. Later runs drop out whole, last first, when the row is too narrow; on the iPad card only the next run shows |
| Search results and every `PlaceRow` (`pairs/search-results-full.png`) | Detail lines carried the web's Lucide pin, clock and phone glyphs, and only some rows had them | Maps' layout: `Type · Open until 9 PM` on one line, with the hours in the status colour, then the address as a plain line |
| Directions toolbar, iPhone SE (`pairs/se-directions-transit.png`) | "Now" was cut to "N…" because the sort label had a fixed width | The time button takes priority, and Sort shows only its icon when its label doesn't fit. Its accessibility label still names the order |
| Transit line error | A line that failed to load said "Place unavailable / We couldn't load this place" | New `place.transit.lineUnavailable` and `lineUnavailableDescription` strings (en, es) |
| Departure Live Activity (`pairs/live-departure.png`) | A large "5:58" countdown sat right above "5:31 AM", so it read as two clock times | It now matches the transit guidance card: "Departs in 5:58" as the headline, the line and stop under it, and the clock time on its own at the trailing edge |
| Leave by widget, medium (`pairs/widgets-home-1.png`) | The header lived in the left column, so the next arrow floated mid-card | The header spans the card, and the arrow sits at the trailing edge as in the small size |

### Checked and left as they are

- **Directions results' time axis** runs off the trailing edge. It's a horizontal scroller, so that's where it continues.
- **Trip detail, guidance banner, guidance sheet and transit guidance** match Maps' structure: a green maneuver banner with Then, a time · distance · End card, and the trip timeline behind the grabber. No changes.
- **"Unnamed road" in the current-road pill.** This is the web's copy and behaviour (`guidance.road.road`). Hiding the pill as Maps does would be a behaviour change on both platforms.
- **"arrive 5:46 AM" in lowercase** on the Leave by widget. The same string runs mid-line ("8:51 · arrive 9:14"), so capitalising it needs its own key. Left for the widget strings.
- **"toward Outbound"** in transit results is the feed's headsign.
- **Street view, transit line pages, the stop board, Lock Screen Live Activities (drive and transit) and the Nearby departures widgets** looked native in light and dark. No changes.

### Not shot

- **Arrival.** `-expand start` didn't start guidance for the short walking trip, and the drive ran past its timeout before arriving. The arrival card is still unreviewed with live data.
- **Transit guidance on a long trip** (to UNC Charlotte), because of the crash below. The South End park-and-ride trip stands in.
- **Lock Screen accessory widgets and Dynamic Island** (expanded and compact). The simulator's Lock Screen editor can't be scripted from the existing tests.
- **iPad landscape and the iPad in AX sizes.**

### Crash found

The app sometimes traps on launch in SwiftUI's glass renderer (`SDFLayer.finishUpdatingStyle`, `EXC_BREAKPOINT`, with no app frame in the backtrace). Once it starts it repeats on every launch, including the bare dashboard, until the app is reinstalled.

It first appeared after a simulated guidance run, and later after a transit line page. Removing the app's preferences, databases, caches, saved state and App Group files didn't clear it; reinstalling did. That points at state the system holds for the app, such as a Live Activity that outlived the process.

The simulator log also shows SwiftUI's "Invalid frame dimension (negative or non-finite)" fault just before it. `TripResults.timeline` builds frames from `viewport - inset` before `viewport` is measured, which is one candidate. Not fixed here: this pass was presentation only, and the trigger isn't confirmed. It needs its own investigation.

#### Cause (fixed on `fix/ios-glass-launch-crash`)

- **The trap.** `SDFLayer.finishUpdatingStyle` + 1244 is SwiftUI's check that the glass layer holds at least as many elements as it was told to draw (iOS 26.2, simulator runtime 23C54).
  - The layer's update loop stops early at the first element whose contents didn't change, but still passes the full element count on.
  - Glass that joins a `GlassEffectContainer` takes the last slot. If it joins after an unchanged element, the layer holds fewer elements than the count, and the check traps.
- **What set it off.**
  - `MapControls` put every map control in one container. At launch, the weather chip fades in once its reading arrives.
  - Caught in lldb: the container became one 370 × 759 pt layer with 4 elements. The loop stopped at element 2 with 3 stored, and the check trapped.
  - The compass must already be showing for this, so the right-hand column has three elements at launch.
- **Why it survived everything but a reinstall.** The saved camera (`map-camera` in the app's preferences) brings back a tilted or rotated map, so every launch starts with the compass up. Removing files from the container doesn't clear preferences that `cfprefsd` still holds in memory; a reinstall does.
  - In that state, 14 of 14 plain launches crashed. Deleting only `map-camera` stopped it; the guidance snapshot and the selected mode made no difference.
  - Guidance (pitched camera) and a transit line page leave the camera tilted, which is why the crash appeared after them.
  - It's a race between the weather reply and the controls settling, so other states crash only sometimes.
- **Fixes.**
  - `MapControls` has no shared container. Its controls come and go, so each has its own glass.
  - `GuidanceMapButtons` changes one button between camera mode and Resume, instead of swapping two.
  - `TripResults` lays out the timeline only once it has a width, which ends the "Invalid frame dimension" faults.
- **Checked.**
  - With the stuck preferences, the unfixed build crashed on every plain launch; the fixed build stayed up on 10 of 10.
  - `GlassRelaunchTests` (a tilted map, and guidance cut short, each followed by 10 relaunches) passes on the fixed build from the stuck state and caught the crash on the unfixed one.
  - The transit UNC Charlotte trip, followed by relaunches, crashed before; after the fix, 12 of 12 launches stayed up.
- **Android isn't affected.** It restores the same camera, but its controls are Material surfaces with no glass renderer.

### Tests

`ParchmentTests`: 2,289 passed, including the new `AddressLinesTests.rowsPromoteTheCityWithoutAStreet`, with the same suite skipped as before. No UI test depends on the labels or layouts that changed. `bun scripts/export-native-strings.ts --check` passes with the 2 new keys.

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
| iPad card (follow-up, 2026-12-11) | The card only moved from its top edge, so the route page's chart was scrolled to inside the half card | Scrolling any page's list grows the card to full first and pulling down at the top shrinks it, as the phone's sheets (02, 24b *as built*) |
| Route page title (follow-up, 2026-12-11) | Long names were cut off at the end, so routes sharing a start read the same. The large title collapsed to inline whenever the page had a subtitle | An inline title that truncates in the middle, with the mode under it; VoiceOver and the pointer get the whole name. The two lines don't leave room to wrap |
| Layer editor Source | The Data source row's separator started under its value, not its label | Separator aligned to the row's leading edge |

### Not changed, and why

- **The callout can cover the stats line** when a route has four profiles. That only lasts while the finger is down, and a taller chart would push the figures below half height.
- **Map arrows and colour legends.** The direction chevrons and the profile line (27b) read clearly in light and dark at the shot zooms. The surface bar's legend already names every colour.
- **The Routes tab, import sheet and Layers sheet's custom rows** were shot with data, empty and at AX5, and match Library's other tabs. The offline state couldn't be forced: pointing at a closed port shows the empty state, because the store reads it as a signed-in empty library.
- **The save sheet and the style import sheet** already use system forms.

### Tests

`ParchmentTests` pass. `RouteDesignScreenshots` passes on iPhone 17 Pro and iPhone SE. The follow-up's before and after shots and recordings are in `/tmp/parchment-native/ipad-card/` (`before/`, `after/`, `pairs/`, `route/`). On the iPad, `test1Builder`'s second save can't find the name field after a relaunch, which is test timing, not the app. `bun scripts/export-native-strings.ts --check` passes, and no strings were added.

## Mac (2026-12-11)

The first hands-on pass of the Mac Catalyst build ("Optimize Interface for Mac"), against Apple Maps on macOS 26 at the same window size (1539 × 1025 pt). Branch `feature/mac-design-pass`. Shots in `/tmp/mac-pass/`: `maps/` (Apple Maps references), `before/`, `after/`, `white-sweep/` (every reachable screen, light and dark) and `sheets/` (contact sheets).

### How the shots were taken

The signed Debug build, launched with a placeholder session against a closed port (`-parchment-selected-server http://localhost:5099 -session-token …`) plus the friends, timeline and frequents fixtures, so no real account was used. Windows were captured with `screencapture -l` and driven with posted `CGEvent`s. Input only goes out while the build's window is frontmost under the pointer.

### Layout: Maps on the Mac

| Was | Now |
|---|---|
| The iPad's floating card at the bottom-leading corner, with a custom resize grip | `MacSidebarLayout`: a `NavigationSplitView` with the system sidebar floating over a full-window map. The sidebar is a `List(selection:)` in `.sidebar` style (`MacSidebar`): search at the top, Directions, Ask, Lookout, Timeline and Offline maps, then Frequents, Library and Recents. Rows are `Label`s with system selection, badges and 28 pt height |
| Pages in the card's own navigation stack | Pages push in the sidebar column, with Back and Close in the window's toolbar beside the traffic lights, as Mail does. Choosing a row replaces the open page |
| A custom `NSToolbar` with search, Directions, layers and location, plus the same buttons on the map | Only the system's sidebar toggle in the toolbar. The map's top-trailing edge holds the account and sync status, map modes, location, zoom and the compass, as Maps does. Street view sits at the bottom, beside the sidebar |
| ⌥⌘S to raise the card | The system's View › Show/Hide Sidebar (⌃⌘S). ⌥⌘S stays on iPad |

### Root cause of the broken card

SwiftUI hands a `NavigationStack` to the nearest UIKit navigation container instead of keeping it inside the view that declares it. In the card on Mac (and in any panel floating over a split view's detail) the stack's navigation controller was laid out against the window or column rather than the card, so the card's content was shifted and its background drew past the card. A frame dump showed the panel's hosting view with no subviews at all. A navigation stack therefore only lives in a column on the Mac.

### Findings and fixes

| Where | Was | Fix |
|---|---|---|
| Horizontal strips (Library tabs, frequents, filters, galleries, trip timeline) | `.scrollIndicators(.hidden)` still draws the legacy scroller when a mouse is connected | `.never` everywhere, and `.never` for the horizontal axis at the root so no strip shows a bar |
| Page backgrounds (Library list, Directions' stops, trip rows' pinned column, the time axis corner) | Opaque `systemBackground` fills over the card's glass read as white blocks | Pages sit on one opaque `systemBackground` surface in the sidebar column, so those fills are flush. Grouped pages (Lookout, Timeline) keep their grouped background throughout |
| Map controls | `.buttonStyle(.glass)` took the app's tint and drew brown discs | Neutral glass on the Mac (`ControlGlass`), as the zoom capsule |
| Menus with a custom label (account, rows' More) | Drawn as Mac pop-up buttons ("F ⌄") | `.menuStyle(.button)` and a hidden indicator for the Mac window |
| Guidance return bar, restore notice | Spanned the sidebar | Over the map only |
| About, Settings and new windows in dark mode | A window made after launch missed the app's light or dark choice | `ThemeStore` styles each window as it becomes visible |
| Layer picker opened at launch | Crashed: the popover missed the window's stores | The popover gets the window scope |
| Wheel zoom | Each detent arrives as a burst of 8 to 12 pans of about 100 pt in total; the old code zoomed ⅓ level per pan, so about 3 levels per detent | `ScrollZoom`: levels from the distance scrolled, 0.125 per detent, at most 0.5 per event. Wheel up zooms out, as Maps does with the same event |
| Trackpad | Always panned | Settings › Behavior › Trackpad scrolling: *Moves the map* (default) or *Zooms the map* (the web's behaviour, about the pointer). Synced as `app.map.pointerGestures`; the wheel and pinch always zoom |

### Intentional differences from Maps

Superseded by *Mac: Maps parity* below, which moved pages into floating glass panes, fixed the sidebar width and added the 3D button.

### Not reachable without the API

Search results, a place, trip results and a trip, transit stops and lines, collections and routes with items, Ask, notes and quick edit. The development API wasn't running and these have no fixtures.

## Mac: Maps parity (2026-12-12)

A second pass on the Mac window against Maps.app on macOS 26 at 1539 pt wide. Branch `design/mac-apple-maps`. Shots in `/tmp/pm-mam/` (`maps/`, `ours5/`, `sheets/`), against a throwaway stand-in server answering as a fully privileged admin (every permission in `server/src/constants/permissions.ts`) with the friends, timeline, frequents and devices fixtures, forwarding read-only calls, searches and route plans to production without credentials. The upgrade state was captured once on its own with no permissions. Each state was launched with `-url`, captured in the background with `screencapture -l` and quit; Maps was steered with `maps://` links opened with `open -g`.

### Root causes

- **Sidebar width.** SwiftUI does pass `navigationSplitViewColumnWidth` to the `UISplitViewController` on Catalyst, but only when it is the outermost modifier on the column's root. Our `onGeometryChange` (which saves the width) sat after it and hid it, so SwiftUI wrote UIKit's "automatic" back on every update and the sidebar stayed at UIKit's 320 pt. A minimal split view held 230 pt; bisecting found the modifier order. The width key moved to `sidebarColumnWidth` so windows that saved 320 pt start at Maps' width.
- **Sidebar "opacity".** Nothing painted the sidebar: it is the system's floating glass, and its tone matches Maps' (both about RGB 44, 50, 60 over the map). It read as a solid panel because our dark basemap is flat there. Pages were the opaque part: `containerBackground(systemBackground)` filled the column.

### Layout

| Was | Now |
|---|---|
| Sidebar 320 pt | 230 pt, Maps' width (`MacSidebarMetrics`) |
| Pages pushed into the sidebar column on an opaque background | `MacPagePane`: a Liquid Glass pane floating over the map beside the sidebar, 282 pt wide with an 18 pt corner and 8 pt from the sidebar and the window's edges, measured from Maps' place card. Back, the page's title and close in its own bar. The map's camera padding clears it |
| Loose 44 pt control discs, street view and the "i" at the bottom leading corner | Maps' column at 36 pt: account, map modes over location in one capsule, zoom, a new 3D/2D button (`PitchControl`), the compass; map info above the weather at the bottom trailing corner; Look Around (street view) at the bottom leading corner beside the sidebar |
| Sidebar rows 28 pt, "Search nearby…" | 32 pt rows, "Search"; Clear recents under Recents and an About footer, as Maps' Terms & Conditions |

The pane hosts its navigation stack in a `UIHostingController` of its own: declared in the window's tree, SwiftUI joins it to the split view's navigation controller. Catalyst still hoists a page's toolbar items into the window's toolbar, so the pane draws back, the title and close itself, and page actions (Lookout's Add friend, Library's add and edit) show in the window's toolbar. Pages sit on the glass: `pageSurface` and `groupedPageSurface` are clear in the pane and `scrollContentBackground` is hidden.

### Remaining differences

- **Page actions in the window toolbar**, not inside the card: Catalyst moves any page `.toolbar` item there. The account button moved there too, so they sit together at the top trailing corner, as Maps' account does.
- **Titles** in the pane's bar come from the sidebar's names; pages without one (a place, a trip) show only back and close, with the page's own title below, as Maps' place card.
- **Cards run the window's height**, as Maps' place and directions cards do.
- **No scale bar** while zooming.
- **The compass** follows the synced Compass setting (default: while rotated), where Maps always shows it.
- **Maps' Places section** (Pinned, Saved, Guides) has no counterpart; ours lists Directions, Lookout, Timeline, Offline maps, then Library.
- **Spanish** "Invitaciones" still truncates in Lookout's tabs at the card's width; English now reads "Invites".
- **Place cards** show no photos, ratings or hours block where Maps does: our data lacks them for most places.
- **"Located in"** lists a time zone (America/New_York) as an area: a data bug, handed off.

### Follow-up (2026-12-12)

- **The square at the top-trailing corner.** The account `Menu` under `.menuStyle(.button)` became a native Mac button (`UIKitIconPreferringButton` with `UIButtonMacVisualElement`), and AppKit drew its label as an image at the photo's own size: the test account's 256 px photo made a 280 × 264 pt translucent bezel over the map. In the window's toolbar the same menu made a 272 × 266 pt glass `NSToolbarPlatterView` hanging below the titlebar. `AccountMenu` now uses a plain button style everywhere, so SwiftUI draws the avatar at its size; the account is back at the map's top-trailing corner. Found with `-dump-views YES` (every window's views and layers with window frames, DEBUG) and lldb's `_subtreeDescription` of the `NSWindow`.
- **Selected place.** On the Mac the open place is Maps' balloon: a 40 pt disc in the category's colour with its glyph in white, a white rim and a tail (`SelectedPlaceBalloon`). iPhone and iPad keep the style's `selected-poi` teardrop, as Android and the web do. Framing already centres it in the map beside the pane.
- **Directions tile.** It wasn't disabled: Catalyst washes the accent-tinted glass out to grey in light mode in a window that isn't key. On the Mac the prominent tile is a solid accent fill.
- **Captures** use the shared test server (`scripts/native-test-server`, Charlotte data, a full-privilege premium admin). Its category search is a stub, so the search shot is a name search ("Amelie").


### Card headers (2026-12-13)

SwiftUI on Catalyst moves a card page's `.navigationTitle`, `.toolbar` items and `.searchable` field into the window's toolbar, whatever navigation controller hosts the page: the search field ran the width of the window, the actions sat over the account photo and a collection never showed its name. Neither an iPad-style navigation bar nor a navigation controller of the pane's own kept them in the card.

Pages declare them with `pageBar(title:search:prompt:actions:)` (`components/shell/PageBar.swift`) instead. On iPhone and iPad it applies the same `.navigationTitle`, `.searchable` drawer and trailing `ToolbarItemGroup` (with `SheetCloseRoom`) as before. In `MacPagePane` it hands them up as a preference to `PaneBar`, Maps' card header: back, title, the page's actions as plain glyphs (Catalyst draws a bordered `Menu` as a wide pop-up bezel), close, and a `UISearchTextField` beneath. Lookout, the canvas editor and the public canvas still use `.toolbar` (separate items or a principal header) and keep their actions in the window toolbar on the Mac.

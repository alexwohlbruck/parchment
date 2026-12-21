# 31 · Apple Watch and Wear OS *(native only)*

Parchment on the wrist: the next turn with a tap on the wrist, when to leave and what's leaving nearby, one tap to get home, a spoken search, and where friends are. Wear OS adds a map you can pan and zoom; the Apple Watch has no map (*Apple Watch: no map*). Designed the way Apple Maps works on Apple Watch and Google Maps works on Wear OS.

**The watch stands alone.** With no phone nearby, on Wi-Fi or LTE, the map (Wear OS), search, place details, directions in every mode, turn-by-turn on the watch with taps and voice, transit, saved places, recents and the glances all work from the watch's own session. The phone is an accelerator (it signs the watch in, hands guidance over, sends what only it can decrypt, warms caches), never a dependency. 31a–31h were first built phone-first; 31i–31o move every path to standalone (*Standalone and companion*).

**Why the web can't:** a web page can't run on a watch. watchOS takes only native SwiftUI apps and WidgetKit extensions; Wear OS takes only native apps, tiles, widgets and notifications.

Needs [01](01-auth.md) (sessions), [11](11-settings.md) (Sessions page, device id, units), [12](12-search.md), [13c](13c-saving-places.md) (frequents and saved places), [13d](13d-recents.md), [14e](14e-guidance.md), [14g](14g-transit-guidance.md), [14h](14h-carplay-android-auto.md) (the shared-session pattern this spec copies), [15](15-transit.md), [20](20-lookout.md) and [22](22-friends.md) (friends' locations), [23](23-platform-integrations.md) (23w groundwork, 23b Live Activities, 23c live notifications, 23i widget logic) and [24](24-adaptive-input-accessibility.md) (accessibility rules).

It clones no web screens. It reuses the apps' ports of:

- `lib/guidance/`: `guidance-display` (headline, distance steps), `phrases`, `maneuver-icon`, `TransitStageText` (14g)
- `lib/widgets/`: `LeaveBy`, `NearbyDepartures`, `FriendsNearby` (23i), already pure and tested on both platforms
- the departure model, `BoardRows` / `groupDepartures`, and the Portolan line bullets (15, 23i)
- the formatters: duration, distance (with the unit setting), clock time, relative time
- `services/search/search.service.ts` (autocomplete), `services/directions/directions.service.ts`

## Phases

| Phase | What | Ships alone? |
|---|---|---|
| **31a** · Foundation | Watch targets, the phone link, sign-in (from the phone, or a code), the watch's own session, the context the phone sends, standalone and companion behaviour, the home screen, sign-out | No: ships with at least 31b |
| **31b** · Places and directions | Home, Work and favourites with travel times; one tap for a route overview; Start (on the phone) | With 31a: the smallest useful v1 |
| **31c** · Guidance on the wrist | The phone's guidance mirrored: the next maneuver, distance, arrival, haptic turn cues, transit stages, Mute and End. Guidance started from the watch runs on the phone | Yes |
| **31d** · Transit | Nearby departures with bullets and countdowns, saved stops, Leave by | Yes |
| **31e** · Search | Dictation, scribble and keyboard, recents, results with distance; a result opens 31b's route overview | Yes |
| **31f** · Friends | Friends sharing with the user, decrypted on the phone and sent to the watch; a friend's page with Directions | Yes |
| **31g** · Glances | Complications, Smart Stack widgets and controls (watchOS); complications, tiles and Wear widgets (Wear OS) | After 31b and 31d |
| **31h** · Live surfaces | The phone's Live Activity on the watch (watchOS), the watch's own ongoing activity or Live Update (Wear OS), deduplication with phone bridging | With 31c |
| **31i** · Live map | A slippy map: Crown and rotary zoom, drag to pan with momentum, double-tap to zoom, recentre; the user dot and heading, route and pins. Wear OS only, drawn by our vector engine in the Extreme battery saver's look. Removed from the Apple Watch (2026-12-20) | Yes. **First and highest priority** |
| **31j** · Standalone baseline | Every 31a–31h path works without the phone: sign-in on the watch alone, data straight from the server, watch recents, glances that fetch for themselves, push for sign-out; phone snapshots retired | Yes, right after 31i |
| **31k** · Guidance on the watch | The guidance engine from `ParchmentKit` / `:core` running on the watch: GPS, off-route and rerouting, taps and voice, transit stages, hand-off to and from the phone | After 31j |
| **31l** · Offline on the watch | Saved areas and the planned route kept for no connection as the engine's offline regions, synced on the charger (Wear OS only); what works with no connection | After 31i |
| **31m** · Private data without the phone | Friends and encrypted places, recents and collections on a watch away from the phone (*Decisions for the user* 8) | After 31j, once decided |
| **31n** · Outdoors | Elevation along routes, marked locations, Backtrack and Trails search. The topographic map style moved to PAR-457 | After 31i and 31k |
| **31o** · Place and trip depth | Place details, route choices, collections as guides, more categories, Share arrival, Siri, map accessibility polish | After 31j |

**v1 was 31a–31h.** 31a and 31b shipped together; the rest followed, both platforms in step. **v2 is 31i–31o**, built in the order above, both platforms in step; 31i and 31j are the bar for calling the watch apps standalone.

**Status:** Android 31a–31h built (2026-12-11; see *Android as built*); Wear OS 7 widgets and the watch's Wear OS 7 Live Update built 2026-12-12, not run on a Wear OS 7 image (see *Wear OS 7 widgets and Live Update*). iOS 31a–31h built (2026-12-11; see *iOS as built*). 31i built on both (2026-12-11); the server renderer and endpoints are built and `parchment-render` runs in production (2026-12-12, *Server: raster tiles*), and both watches draw its tiles. iOS 31j built with its server changes (2026-12-12; see *31j* under *iOS as built*). Android 31j built (2026-12-12; see *31j on Wear OS*) with the server's 31j pieces. Android 31k built, transit stages included (2026-12-12; see *31k on Wear OS*); iOS 31k built, transit stages included (2026-12-12; see *31k* under *iOS as built*). Android 31l built with the server's 31l endpoints (2026-12-12; see *31l on Wear OS* and *Server (31l)*); iOS 31l built (2026-12-12; see *31l* under *iOS as built*). Android 31o built with the server's `fields=watch` (2026-12-12; see *31o on Wear OS*); iOS 31o built, with Siri and Double Tap (2026-12-12; see *31o* under *iOS as built*). 31n built on both against the server's 31n (2026-12-12; see *31n* under *iOS as built*, *31n on Wear OS* and *Server as built (31n)*). 31m and Share arrival built on both with the server's key scope (2026-12-13; see *31m as built*), decisions 8 and 12 decided. **The Apple Watch's map, its offline packs and its tile code were removed on 2026-12-20** (*Apple Watch: no map*); Wear OS is moving to the vector engine separately.

### Apple Watch: no map

**Decided (2026-12-20): the Apple Watch app has no map.** watchOS gives third-party apps no GPU surface (no `CAMetalLayer`, no OpenGL ES), so our MapLibre engine can't run there (*Map rendering*). 31i's stand-in, the server's raster tiles drawn in a `Canvas`, was built and then rejected: it isn't our map as the other apps draw it, and it needs `parchment-render` running for one client. Apple Maps on the watch is Apple's cartography, not ours, so MapKit isn't used either.

What that changes on the Apple Watch:

- **No map screen and no previews.** Home has no *Map* row; the route overview, place page, friend page and collection are lists, as Apple Maps' own map-free screens are; guidance has two pages, the turn and the trip.
- **No offline packs.** No *Offline maps* row, no *Save this area*, no route corridor, and the phone's *Save on my watch too* is gone. With no connection the watch still guides a route it already has (31k), with *Head back to the route* and its arrow.
- **Outdoors without a map.** An **Outdoors** row on home (`watch.home.outdoors`, `figure.hiking`) holds *Mark location*, *Record my path* / *Stop recording*, *Retrace my path* and the marked locations, each with its distance and a bearing arrow (E9). Elevation along routes and Trails search are unchanged.
- **Server.** Nothing changes on the server. The Apple Watch no longer calls `GET /tiles/raster/manifest`, `GET /tiles/raster/:version/:variant/:scale/:z/:x/:y`, `POST /tiles/raster/packs`, `GET /tiles/raster/packs/:packId` or `GET /tiles/raster/packs/:packId/file`; Wear OS still does until it moves to vector tiles, so `parchment-render` stays.

### Not on the watch, and why

v1 left out a live map, guidance on the watch and offline areas; 31i, 31k and 31l now cover them. What stays out:

| What | Why not |
|---|---|
| **A map on the Apple Watch** | MapLibre Native can't run on watchOS at all, and the server's raster tiles were rejected as a stand-in (*Apple Watch: no map*). Wear OS draws the engine, always under the Extreme battery saver's budget (31i) |
| **Routing with no connection** | Planning a new route needs the server. Offline, the watch keeps guiding on a route it already has, and shows the way back to it (31l) |
| **Sharing location from the watch** (the watch as a 20h primary device) | Needs the identity seed and 20e's broadcaster on the watch. Even 31m's option (b) sends no signing key (*Decisions for the user* 8) |
| **Ask, the Library editor, canvases, timeline, layers, street view, settings beyond sign-out and the watch's own few** | Long-form or editing tasks; the phone is the right place, as Apple Maps and Google Maps leave them there |
| **Signing up or setting up an identity on the watch** | Passkeys can't be created on Wear OS and watchOS has no passkey UI for third parties; identity setup needs words and a camera. Sign-in only |

## Against Apple Maps and Google Maps

What the two system map apps do on the watch today (watchOS 26, Google Maps for Wear OS as of December 2026), from Apple's and Google's own pages (*References*). "Observed" marks behaviour the official pages don't describe.

| Capability | Apple Maps (watchOS 26) | Google Maps (Wear OS) | Parchment watch today (31a–31h) | Gap, and the phase that closes it |
|---|---|---|---|---|
| **Runs without the phone** | Yes, on a cellular watch or with offline maps synced to the watch | Yes: navigation on LTE (drive, walk, cycle) or with offline maps (driving only) | Sign-in by code, search, departures and directions to a result work; saved places partly, guidance and maps need the phone | Everything core standalone: **31j**, **31k** |
| **Interactive map** | Pan by dragging; the Crown zooms (observed); walking-radius ring around you | Drag to pan; rotate the crown or bezel to zoom; double-tap then drag to zoom; recentre button | Phone-drawn snapshots only, no panning | **31i** on Wear OS; none on the Apple Watch |
| **Your location and heading** | Blue dot with heading (observed) | Blue dot, compass needle, north-up or heading-up toggle | Baked into snapshots; not live | **31i** (north-up with a heading cone; heading-up is decision 13) |
| **Search** | Typing, dictation, Scribble; Find Nearby categories; Favourites, Recents, Guides | Keyboard or voice; Assistant or Gemini by voice | Voice and keyboard, four categories, recents | More categories, Siri: **31o** |
| **Place details** | Place cards with hours and ratings, also offline | Phone number and address | None: a result opens the route overview | **31o** |
| **Directions, every mode** | Driving, walking, cycling, transit, plus hikes and custom routes | Driving, walking, cycling, transit | All four modes, one plan each | Route choices: **31o** |
| **Route preview** | Crown scrolls the suggested routes; route details | ETA per mode, step list, route overview while navigating | Duration, arrival, steps, a snapshot | Live map of the route **31i**, choices **31o** |
| **Share arrival time** | Not described for the watch | Not described | Built: sent by the phone (31m as built) | **31o** (decision 12, decided) |
| **Turn-by-turn on the watch** | Yes, standalone on cellular or offline; tick-tock turn sounds and taps, a tap on the last leg and on arrival | Yes, standalone; a vibration for every turn; voice from the watch when *Show on phone* is off; works with the phone locked | Mirrored from the phone; taps, no voice | **31k** |
| **Hand-off between phone and watch** | Routes started on iPhone continue on the watch | *Auto-launch* per mode: the watch takes over when the phone is left behind | The watch mirrors only | **31k** |
| **Transit** | Transit directions and real-time transit; no turn taps for transit | Transit directions without turn-by-turn voice or taps | Nearby departures, saved stops, mirrored transit stages with get-off taps | Standalone transit stages: **31k** (ahead of both) |
| **Offline maps** | Areas and hikes saved on iPhone, synced to the watch; turn-by-turn in every mode, ETA and place cards offline | Offline maps synced from the phone on the charger; driving directions only | A cache of 20 images | Tile packs: **31l** (Wear OS). No routing with no connection (decision 11) |
| **Hiking** | Topographic maps (US, Japan), national-park hikes, trail search with length and elevation, trailheads, custom routes; Compass waypoints and Backtrack; Waypoint face (Ultra) | None | None | **31n** |
| **Mark a location** | Touch and hold, *Mark Location* | None | None | **31n** |
| **Complications, Smart Stack, tiles** | Complications and Smart Stack | Maps tile and widget | Built (31g), some fed by the phone | Self-fetching: **31j** |
| **Favourites, Home and Work** | Favourites | Home, work and recent places | Built; encrypted collections need the phone | Standalone: **31j**, encrypted: **31m** |
| **Recents** | Yes | Yes | From the phone | Watch recents **31j**, synced **31m** |
| **Guides and lists** | Saved Guides | Not on the watch | None | Collections as guides: **31o** |
| **Friends** | A separate app (Find My) | Not on the watch | From the phone | Away from the phone: **31m** |
| **Accessibility** | VoiceOver, Dynamic Type, taps | TalkBack, font scale, taps | Lists, guidance and glances covered | The map: **31i**, polish **31o** |

## Shared rules

- **The watch stands alone; the phone accelerates.** Every core feature calls the server with the watch's own session. The phone signs the watch in, hands guidance over, sends what only it can decrypt and pre-warms caches. A screen never waits for the phone when the server can answer (*Standalone and companion*).
- **One guidance session, one owner.** Guidance runs on exactly one device at a time. The other mirrors it and sends the same `start` / `stop` / mute commands as the owner's buttons. Before 31k the phone always owns; from 31k whichever device started guidance owns it, and ownership moves by hand-off (31k).
- **Text from the same formatters.** A mirroring device shows the owner's display-ready strings (headline, distance, road, arrival), so the watch, the Live Activity, the notification and the car read the same. When the watch owns guidance it builds them with the same ported `guidance-display` and `phrases`.
- **The seed stays on the phone.** The identity seed and the signing key never reach the watch. Until 31m is decided, the Library keys and friend pins don't either: the phone decrypts and sends only what the watch shows (*Keys*).
- **No dialogs.** No explainers, no "open on your phone to continue" sheets for things the watch can do. Permissions are asked by the system prompt alone, at the moment of need (location, the first time the watch needs it for nearby departures or travel times).
- **Glance first.** Every screen answers one question in the first screenful. A user who raises their wrist for two seconds gets the answer without scrolling or tapping.
- **Strings** only in `web/src/lib/i18n/{en-US,es-ES}.json`, new ones under `watch.*` unless an existing key already says it, then `bun scripts/export-native-strings.ts` (which learns two new outputs, *Strings*).
- **Look:** native components only. See *Native components (hard rule)* below. Android colours come from the Wear dynamic colour scheme. Transit line colours are data and stay.
- **Privacy.** What the watch stores is what it shows: a small JSON context, images and a session token. Protected with `completeUntilFirstUserAuthentication` (watchOS) and app-private storage encrypted with a non-exportable Android Keystore key, the same `SecureStore` / `KeystoreCipher` pattern the phone uses (Wear OS). Sign-out on either device wipes the watch.

## Native components (hard rule)

The user's standing rule is "use native components always whenever possible". On the watch this is a **requirement**, not a preference. Review fails a screen that breaks it.

**Every watch screen is built from stock components, with their default metrics, materials, typography and motion.** That means:

- no custom row heights, paddings, corner radii, fonts, backgrounds, blurs or glass;
- no hand-built buttons, lists, pagers or page indicators;
- no re-skinning a stock component to look like the phone app or the web.

If a stock component looks wrong for a screen, change which component the screen uses, not how the component looks.

| | Allowed components |
|---|---|
| **watchOS (SwiftUI, WidgetKit)** | `NavigationStack`, `List` (default style), `TabView` with `.tabViewStyle(.verticalPage)`, `ToolbarItem` / `ToolbarItemGroup` in the system placements (`.topBarLeading`, `.topBarTrailing`, `.bottomBar`), `Button` with the system styles (`.bordered`, `.borderedProminent`, `.glass`, `.glassProminent`), `Label`, `Text` with system text styles, `Image(systemName:)`, `ProgressView`, `Gauge`, `.containerBackground(for: .navigation)` and `(for: .tabView)` for a screen's tint, `.confirmationDialog`, `.alert`, `TextField` (the system input sheet with dictation and Scribble), `TimelineView`. Complications and Smart Stack widgets use only WidgetKit families (`accessoryCircular`, `accessoryRectangular`, `accessoryInline`, `accessoryCorner`) with `AccessoryWidgetBackground`, `Gauge`, `ProgressView(timerInterval:)` and `Text(timerInterval:)`. Controls use `ControlWidgetButton` |
| **Wear OS (Compose for Wear OS Material 3, ProtoLayout Material 3)** | `AppScaffold`, `ScreenScaffold`, `TransformingLazyColumn` (or `ScalingLazyColumn` where a screen needs it), `ListHeader`, `Button` / `FilledTonalButton` / `OutlinedButton` / `ChildButton`, `CompactButton`, `IconButton`, `IconToggleButton`, `ButtonGroup`, `Card` / `TitleCard` / `AppCard`, `EdgeButton`, `TimeText`, `ScrollIndicator`, `VerticalPager` with `VerticalPagerScaffold` and its page indicator, `AlertDialog`, `ConfirmationDialog`, `CircularProgressIndicator`, `Text` with `MaterialTheme.typography`, `Icon`. Tiles use only ProtoLayout Material 3 (`materialScope`, `primaryLayout` with its title, main and bottom slots, `buttonGroup`, `iconButton`, `textButton`, `card`, `titleCard`, `textEdgeButton`, `segmentedCircularProgressIndicator`). Wear OS 7 widgets use the Glance Wear Material 3 components. Complications use the stock `ComplicationData` types. Search input uses `RemoteInput` |

**Exceptions.** Custom drawing is allowed only where no system component exists. Each exception below is the complete list: a build agent that needs another one adds it to this table in the same change and says why.

| # | What | Where | Why there's no system component | Constraints |
|---|---|---|---|---|
| E1 | **Map snapshot image** *(retired by 31i)* | 31b route overview, 31c map page, 31f friend page | No platform map can draw our basemap (*Map rendering*) | Shown as a plain `Image` inside a stock `List` row or `Card` / page. No overlays drawn on the watch: the phone bakes the pins and route into the image. Removed with `WatchSnapshotRenderer` once 31i ships; deleted on iOS by 31j |
| E2 | **Transit line bullet** | 31b, 31c transit, 31d, 31g | Line colours, shapes and lettering are data (Portolan bullets, 15) | The existing shared `RouteBullet` / bullet composable, sized to the row's text style. In tinted and Always On modes, it becomes an outline with its label (23i) |
| E3 | **Maneuver glyph** | 31c, home guidance row, 31h ongoing icon | Turn arrows, roundabout exits and lane-style glyphs aren't SF Symbols or Material icons | The app's existing maneuver icon set (`ManeuverIconView` and the Android equivalent) rendered as an `Image` / `Icon` at a text-style-relative size. SF Symbols are used where one already exists for that maneuver |
| E4 | **Friend avatar** | 31f, home friends row | User pictures | A circular-clipped `Image`, with the system's default avatar fallback (`person.crop.circle` / the Material person icon) |
| E5 | **Haptic patterns on Wear OS** | 31c | Wear OS has no system navigation haptics | `VibrationEffect.createWaveform` with the patterns in 31c. Not visual, but listed so that it's deliberate |
| E7 | **Slippy map canvas** *(Wear OS only)* | 31i map screen and previews, 31k, 31l, 31n | No system view draws our map or takes our tiles (*Map rendering*) | The engine's `MapView`, with the overlays as its own layers. Its chrome (toolbar, buttons, time, credit) is stock |
| E8 | **Elevation profile on Wear OS** | 31n | Wear OS has no chart component (watchOS uses Swift Charts, a system framework, so no exception there) | A filled area in `colorScheme.primary` at 30 %, the route's position as a 2 dp line, no axes beyond two `Text` labels (highest and lowest) |
| E9 | **Bearing arrow** | 31l back-to-route, 31n marked locations and Backtrack | No system component points at a coordinate | An SF Symbol (`location.north.fill`) / Material icon (`navigation`) rotated to the bearing; nothing drawn by hand |
| E10 | **Lane arrows** *(Wear OS)* | 31c page 1, driving | No system component draws a road's lanes | The phone's `LaneStrip` strokes from `:core`'s `laneStrokes`, 20 dp a lane in the content colour, the lanes not to use at 25 %. Shown only within max(500 m, 30 s) of a driving turn that has a lane plan |
| E6 | **Guidance card tint** | 31c page 1 | — (not custom drawing) | Uses `.containerBackground(…, for: .tabView)` on watchOS. On Wear OS, `ScreenScaffold` (Compose for Wear M3 1.7) has no container colour and the swipe-to-dismiss nav host paints the theme background over `AppScaffold`'s, so page 1 sets `Modifier.background(colorScheme.primaryContainer)` on its `ScreenScaffold`, with `onPrimaryContainer` as the content colour. Listed because it's the only screen with a non-default background; no other screen sets one |

Not exceptions, and so not allowed: custom progress bars (use `ProgressView`, `Gauge`, Wear's `LinearProgressIndicator` / `CircularProgressIndicator`, and `segmentedCircularProgressIndicator` in tiles), custom countdown text (use `Text(timerInterval:)` / `TimeDifferenceComplicationText` / chronometers), custom page dots, custom glass, and custom list rows built from stacks when a `Button` / `Card` with labels does the job.

## Platform versions

| | Minimum | Why |
|---|---|---|
| **watchOS** | **26** | The phone app's floor is iOS 26; an iPhone on iOS 26 pairs only with watches on watchOS 26 or later (Series 6 and later, SE 2nd gen, Ultra). Liquid Glass and the Smart Stack relevance APIs are 26. Build and check on watchOS 27 too: it adds WatchConnectivity-driven widget reloads and Double Tap to scroll widgets, used where available |
| **Wear OS** | **5 (API 34)**, target API 36 | Play requires targeting Wear OS 4 or later; Wear OS 5 is what Galaxy Watch 4 and later, and Pixel Watch 1 and later, run today. Wear OS 7 (API 37) adds Wear Widgets and local Live Updates, used where present (31g, 31h) |

*Decisions for the user* 1 asks whether to lower Wear OS to 4.

## Standalone and companion

The watch works in four situations. **The middle column is the baseline**: each feature is designed and tested there first, and the phone column only lists what the phone adds. The table is the contract every phase follows; *Today* notes where 31a–31h still differ until 31j lands.

| | Phone away, watch on Wi-Fi or LTE (**baseline**) | Phone in reach adds | No network at all |
|---|---|---|---|
| Sign-in | On the watch: email code, or a code approved on any signed-in device (31j) | Signs itself in with no tap (31a) | Stays signed in |
| Map (31i) | Server tiles over the watch's own network | Nothing (the phone sends no tiles: Bluetooth is too slow) | Cached and packed tiles (31l) |
| Home, Work, favourites | `GET /library/bookmarks/frequents` and `/library/bookmarks` (plaintext rows) | Encrypted collections, decrypted on the phone | Last fetched |
| Travel times, route overview | `POST /directions/estimates`, `POST /directions/` | Nothing | Names only, *Times need a connection* |
| Guidance | Runs on the watch (31k) | Hand-off both ways; the phone can own and the watch mirror | Keeps guiding on the route it has; no rerouting (31l) |
| Nearby departures, Leave by | Fetched by the watch | Upcoming saved trips for Leave by | Last fetched, with its age |
| Search, place details | Fetched by the watch | Nothing | Saved places and recents only |
| Recents | The watch's own list, kept on the watch (31j) | Merged into 13d's synced recents | The watch's list |
| Friends, encrypted places and recents | *Decisions for the user* 8: phone-only (a), or with read keys on the watch (b) | Live from the phone | Last received |
| Complications, tiles, widgets | Fetch for themselves (31j) | Nothing | Last data, aged |

*Today:* on iOS everything in the baseline column works with no phone (31j), guidance included (31k); Leave by's saved trips still come only from the phone's context, because `/library/trips` rows are sealed (31m). Wear OS: guidance needs the phone, and recents and Leave by's trips come only from the phone's context.

- **Watch-only install** (Wear OS paired to a phone without Parchment, an iPhone that deleted the app, or no phone at all): the baseline column, exactly. Only friends and encrypted Library items depend on decision 8.
- **Wear OS paired with an iPhone** isn't a Play-supported pairing for most watches; treat it as a watch-only install.
- **Store requirements.** watchOS: `WKRunsIndependentlyOfCompanionApp = true` (set in 31a), and an independent app must let people sign in without the iPhone, which the email code and device code do (31j). Wear OS: `com.google.android.wearable.standalone = true` (set in 31a); Google serves a standalone app to watches with no phone and checks the claim, and requires a way to finish every core task without a tethered phone. "Open on phone" may appear only as an extra.
- **Networking on the watch.** watchOS allows `URLSession` only: no WebSockets or Network framework outside audio streaming apps (TN3135), so the watch never joins the realtime socket; it polls while a screen is open and gets server pushes through APNs. Wear OS routes requests over Bluetooth through the phone, Wi-Fi or LTE as the system decides; bulk downloads ask for a high-bandwidth network (`ConnectivityManager.requestNetwork`, Wi-Fi or cellular) and release it when done, as Google's network guidance asks.
- **LTE.** Nothing is LTE-only and nothing is blocked on LTE. Each feature has a cellular budget (*Budgets*); tile packs wait for Wi-Fi unless the user says otherwise (*Decisions for the user* 9).

## 31a · Foundation

### Targets and code layout

**iOS.**

- A watchOS app target **`ParchmentWatch`** (SwiftUI app life cycle, single target) embedded in the iOS app, bundle id `app.parchment.watchkitapp`, and `WKRunsIndependentlyOfCompanionApp = true` so it installs and runs without the phone app.
- A watchOS widget extension **`ParchmentWatchWidgets`** for complications and Smart Stack widgets (31g), bundle id `app.parchment.watchkitapp.widgets`.
- **`ParchmentKit` gains a watchOS slice.** Today it's an iOS-only framework (`project.yml`, `app.parchment.kit`, `APPLICATION_EXTENSION_API_ONLY`): add `watchOS` to its supported destinations. It already holds the API client, server presets, `t()`, formatters, the departure model and bullets, the Live Activity types and the 23i widget logic. Anything in it that imports UIKit, MapLibre or `ActivityKit` moves behind `#if canImport(…)` or into an `iOS`-only file. The watch links `ParchmentKit` and nothing from the app target.
- App Group **`group.app.parchment`** on the watch app and its widget extension. Note that this is the watch's own container: App Groups don't span the phone and the watch. Data crosses only over WatchConnectivity or the network.
- Keychain access group `$(AppIdentifierPrefix)app.parchment.shared` on the watch app and its widgets, for the watch's own session token. `SharedSessionStore` (service `app.parchment.session`, account the server URL) is reused as is. The phone's Keychain isn't visible from the watch. Keychain items are per device even within one access group.
- Code: `ios/ParchmentWatch/` (`views/`, `components/`, `services/`, `stores/`, by module as the app is), `ios/ParchmentWatchWidgets/`, and the phone half in `ios/Parchment/services/watch/` (`WatchLinkService`, `WatchContextBuilder`, `WatchSnapshotRenderer`). `project.yml` gains both targets (hot file: tell main).

**Android.**

- A Gradle module **`:wear`** (`com.android.application`), the same `applicationId` **`app.parchment`** (and `app.parchment.debug` for debug) and the same signing key as the phone app, which the Wearable Data Layer requires. `<uses-feature android:name="android.hardware.type.watch"/>`, `com.google.android.wearable.standalone = true` in the manifest metadata.
- **Shared code** moves out of `:app` into a new Android library module the phone and watch both depend on. Today `:app` is the only module (`settings.gradle.kts`; minSdk 31). The module holds: the API client and auth header, the formatters, the departure model and bullets, `lib/widgets/` (23i), the i18n string resources, `RouteParser`/`LinkFormat`. Name it **`:core`**, with minSdk 31 so the phone's floor doesn't move. Also move `SecureStore`/`KeystoreCipher` there so the watch reuses them. This is the biggest refactor here, as `ParchmentKit` was for 23w; coordinate with the Android main agent.
- Dependencies (version catalog): `androidx.wear.compose:compose-material3` and `compose-foundation`, `androidx.wear.compose:compose-navigation3` where available (else `compose-navigation`), `androidx.wear:wear-ongoing`, `androidx.wear.tiles:tiles` with `androidx.wear.protolayout:protolayout-material3`, `androidx.wear.watchface:watchface-complications-data-source-ktx`, `androidx.glance:glance-wear` (Wear OS 7 widgets), `com.google.android.gms:play-services-wearable`, `androidx.wear:wear-phone-interactions` and `wear-remote-interactions`, `androidx.wear:wear-input` (remote input for search).
- Code: `android/wear/src/main/java/app/parchment/wear/` (`views/`, `components/`, `services/`, `stores/`, `tiles/`, `complications/`), and the phone half in `android/app/.../services/watch/` (`WatchLinkService`, `WatchContextBuilder`, `WatchSnapshotRenderer`). `settings.gradle.kts` and the manifests are hot files: tell main.

### The phone link

One small service on each phone, **`WatchLinkService`**, owns everything that crosses to the watch. Nothing else in the phone app talks to WatchConnectivity or the Data Layer.

| What | iOS (WatchConnectivity) | Android (Wearable Data Layer) | When |
|---|---|---|---|
| **Is there a watch?** | `WCSession.isPaired && isWatchAppInstalled` | `CapabilityClient` capability **`parchment_watch`** declared in `:wear`'s `res/values/wear.xml`; the phone declares **`parchment_phone`** | On launch and on change; nothing below runs without a watch |
| **Session handoff** | `transferUserInfo(["kind": "session", …])` (queued, guaranteed) | `MessageClient` `/parchment/session` to the watch node, falling back to a `DataItem` at the same path (deleted by the watch once read) | Sign-in, and when the watch asks |
| **Context** (places, recents, friends, settings) | `updateApplicationContext` (latest wins) | `DataItem` `/parchment/context` (latest wins, `setUrgent()` only on sign-out) | Debounced 2 s after any input changes, as 23w's snapshot |
| **Guidance state** | `sendMessage` while `isReachable`; `updateApplicationContext` key `guidance` as the fallback | `DataItem` `/parchment/guidance`, `setUrgent()` | On change, ≤ 1 a second, ≥ every 60 s while guiding (14e's Live Activity cadence) |
| **Turn cues** | carried in the guidance state (`cue` field), see 31c | same | At 14e's announcement points |
| **Snapshots and pictures** | `transferFile` (PNG, metadata: kind, key, appearance) | `Asset` in `DataItem` `/parchment/images/<key>` | After the phone draws one (*Map rendering*) |
| **Commands from the watch** | `sendMessage` with a reply (wakes the phone app in the background) | `MessageClient` `/parchment/cmd/<name>` with `ChannelClient`-free JSON payloads; the phone replies on `/parchment/reply/<id>` | On tap |
| **Sign-out** | `transferUserInfo(["kind": "signOut"])` plus an empty context | `MessageClient` `/parchment/signOut` and `DataItem`s deleted | On either device's sign-out |

- **Context size:** under 48 KB of JSON (WatchConnectivity's application context is limited to ~64 KB; Data Layer items to 100 KB). The builder trims in order: friends beyond 12, favourites beyond 24, recents beyond 10.
- **Encoding:** one Codable/`kotlinx.serialization` model in `ParchmentKit` / `:core`, **`WatchContext`**, version `1`. The watch ignores fields it doesn't know and shows *Update Parchment on your phone* (`watch.companion.update`) when `version` is newer than it reads.
- **The phone wakes for commands.** iOS delivers a watch `sendMessage` to the phone app in the background; Android starts the phone app's `WearableListenerService` (`WatchCommandService`). A command that needs the app in front (none in v1) isn't offered.

`WatchContext` (v1):

```
version 1
account { handle, displayName, avatarKey? }
settings { units: metric|imperial, language, appearance: system|light|dark, accent }
frequents [ { id, kind: home|work|school|custom, name, icon, colour, lat, lng, path } ]
favourites [ { id, name, icon, colour, lat, lng, path, collection } ]   // ordered as 13c's "Saved" list
savedStops [ { id, name, feedId, stopId, lat, lng } ]
recents [ { kind: place|search, title, subtitle?, lat?, lng?, path?, query? } ]
friends [ { handle, name, avatarKey?, lat, lng, accuracy, updatedAt, place?, battery? } ]
lastModes { <placeId>: mode }                                         // 23i trip memory
sentAt
```

### Sign-in

Three ways in, in this order of preference. The watch never shows a password field.

1. **From the phone, automatically.** When the phone app is signed in and sees a watch with Parchment installed, it creates a session for the watch (*Watch sessions*) and hands it over. The watch shows *Signing in as {handle}* (`watch.signIn.fromPhone`) for a moment, then its home screen. This is Wear OS's "Data Layer token sharing"; Google asks apps to tell the user it's happening, which this line does.
2. **From the phone, on request.** A signed-out watch shows **Sign in on your phone** (`watch.signIn.onPhone`) as its primary button. Tapping it asks the phone (command `requestSession`); the phone, if signed in, replies with a session; if signed out, the phone opens its sign-in screen (iOS: a local notification *Sign in to use Parchment on your watch* that opens the app; Android: `RemoteActivityHelper` opens the phone app). The watch waits with a spinner and *Finish on your phone* (`watch.signIn.finishOnPhone`).
3. **With a code.** The secondary button **Use a code** (`watch.signIn.useCode`) shows a 6-character code in two groups of three, large, and *Go to map.parchment.app/link and enter this code* (`watch.signIn.codeHint`). The watch polls the server; a signed-in browser or phone enters the code and approves (*Device codes*). Needed for watch-only installs (Wear OS requires a method other than token sharing).

Credential Manager on Wear OS (passkeys from Google Password Manager) is a later addition, once the server's passkey flow accepts a watch's `rpId` origin: *Decisions for the user* 3.

**Signed-out screen** (both): the app icon, *Parchment* in the title style, one line *Sign in to see your places and directions* (`watch.signIn.title`), then the two buttons. On Wear OS, **Sign in on your phone** is the `EdgeButton`; *Use a code* a `FilledTonalButton` above it. On watchOS, both are full-width `.glass` buttons, the phone one `.glassProminent`.

### Watch sessions

The watch has **its own session**, never a copy of the phone's token. It shows up in Sessions (11) as its own row (*Apple Watch* / *Wear OS watch*, with the model), can be revoked there, and goes when the phone's session goes.

**`POST /auth/sessions/companion`** (new; authenticated with the phone's session):

```
{ deviceId: uuid, platform: 'watchos' | 'wearos', model: string, appVersion: string }
→ 201 { token, expiresAt, sessionId }
```

- Creates a Lucia session for the same user (`server/src/services/auth/session.service.ts`, Bearer only, no cookie) with:
  - `parent_session_id` = the calling session (new nullable column on `sessions`, `ON DELETE CASCADE`);
  - `user_agent` built from `platform` and `model`;
  - the same lifetime rules as other sessions (30 days, sliding).
- Refuses (`403`) when the calling session is itself a companion session, a scoped API token (`/auth/tokens`) or an OAuth token.
- **Why not reuse existing access:** scoped API tokens aren't sessions. They don't appear in Sessions, they can't read the whole Library, and the realtime socket doesn't accept them. OAuth needs a browser. Copying the phone's token would make the watch impossible to revoke on its own.
- One live companion session per `deviceId`: a new one revokes the old.
- Rate limit: 10 an hour per user.
- **Swagger:** tag `Auth`, summary "Create a session for a paired watch", description "Called by the phone app to sign its paired watch in. The new session is a child of the caller's: revoking or signing out the phone's session signs the watch out too. Companion sessions can't create further companion sessions."

**Device codes** (new; RFC 8628 shaped, used by the watch's *Use a code*):

| Call | Auth | Does |
|---|---|---|
| `POST /auth/device-codes` `{ platform, model, deviceId }` | none, IP-rate-limited (10 a minute) | `→ { deviceCode, userCode, verificationUri: "https://map.parchment.app/link", interval: 5, expiresIn: 600 }`. `userCode` is 6 characters from an unambiguous alphabet (no `0/O`, `1/I/L`) |
| `POST /auth/device-codes/token` `{ deviceCode }` | none | `428 authorization_pending`, `429 slow_down`, `410 expired`, `403 denied`, or `200 { token, expiresAt, sessionId }` once approved |
| `GET /auth/device-codes/:userCode` | session | `{ platform, model, createdAt }` for the approval page to show what's asking |
| `POST /auth/device-codes/:userCode/approve` / `…/deny` | session | Approves: creates the watch's session as a child of the approver's session (as above) |

- **Web page `/link`** (web, not native): a code field, then *Sign in to Parchment on your {device}?* (`watch.link.confirm`) with *Sign in* and *Cancel*. Signed out, it asks to sign in first. The phone apps open `/link` as a universal link / App Link to the same screen, built natively in 31a (`watch.link.*` strings shared).
- Stored in a new table `device_codes` (`device_code_hash`, `user_code`, `platform`, `model`, `device_id`, `status`, `approved_session_id`, `expires_at`), swept hourly.
- **Swagger:** tag `Auth`, each endpoint documented with its error codes; the token endpoint's description states the polling interval and that clients must back off on `slow_down`.

**Token storage on the watch:** watchOS Keychain through `SharedSessionStore` (`kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`, not synchronizable); Wear OS app-private storage encrypted with an Android Keystore key. Requests carry it the same way the phone's do (`Authorization: Bearer`).

**Not a 20h device.** In v1 the watch doesn't call `POST /devices`. From 31j it registers one only to hold push tokens (`platform: 'watchos' | 'wearos'`, `formFactor: 'watch'`); it still sends no location reports and can never be primary. Sessions lists it.

### Keys

The watch holds no identity key, Library key or pin. Everything encrypted is decrypted on the phone and sent as plaintext over the phone link, which is itself encrypted end to end between the paired devices by the OS (WatchConnectivity over the paired link; the Data Layer's encrypted channel). This is the same rule 23w set for widgets and extensions. (On the phone, `LocationPushCache` keeps a seed copy in the shared Keychain group for the push extensions. Keychain items never cross devices, so the watch can't read it. This spec adds no new copy.)

- **What this costs:** friends and places in encrypted collections update only while the phone is in reach, or from the last context. A watch-only install can't see them. Frequents and places in unencrypted collections aren't affected: they're plaintext on the server, and the watch fetches them itself.
- **What it buys:** the seed never leaves the phone; there's no new key-transfer flow, no watch in 13i's rotation, and a lost watch exposes only its last context, which sign-out or session revocation wipes on the next connection.
- **Rotation and reset (13i):** nothing to do on the watch. The phone sends a fresh context after the Library reloads.
- **Superseded by 31m (b), decided 2026-12-13:** the phone now also sends the watch read keys, on by default. The rest of this section describes the watch without them (the switch off, or no passcode).

### Home screen

The watch app opens on one scrolling list, the way Apple Maps on Apple Watch does: actions first, then what's useful now.

| Row | Shows | Tap |
|---|---|---|
| **Search** (watchOS: a `.glass` button in the top toolbar, `magnifyingglass`; Wear OS: the first `Button`, full width) | *Search* (`general.search`) | 31e |
| **Guidance card** (only while the phone is guiding) | maneuver glyph, distance, road | 31c's guidance screen |
| **Frequents** (Home, Work, School, custom) | icon in its colour, name, travel time *12 min* in the last mode used (23i trip memory), or *Leave in 6 min* when Leave by has a plan for it | 31b's route overview |
| **Nearby** | *Nearby departures* with the nearest station's name | 31d |
| **Favourites** | *Saved places* (`watch.home.saved`, unless an existing key already says it) | 31b's list |
| **Friends** (only when someone shares with the user) | up to 3 avatars, *Friends* | 31f |
| **Recents** | the 3 newest | the place's route overview, or the search |

- **watchOS:** `NavigationStack` with a default-style `List`. The search button is a `ToolbarItem` at `.topBarTrailing`, and the system places the time. Rows are `Button`s containing a `Label` (icon and title) and a secondary `Text`, at the list's default row metrics. Parity's 44 pt / 48 dp density rule is the phone's. On the watch, the stock row heights apply. Liquid Glass comes from the system list and toolbar, with no custom backgrounds.
- **Wear OS:** `AppScaffold` → `ScreenScaffold` with `TransformingLazyColumn`, a `ListHeader` per group, `Button`s (`ButtonDefaults.filledTonalButtonColors()` for places, a `TitleCard` for the guidance card), with rotary scrolling and `TimeText` from the scaffolds, at default metrics.
- **Empty:** no frequents and no favourites: one row *Save places on your phone to see them here* (`watch.home.noPlaces`).
- **Loading:** the list shows from the last context at once; times fill in as they arrive. Until then the time uses the stock placeholder: `.redacted(reason: .placeholder)` on watchOS and Wear Material 3's `Modifier.placeholder` with `rememberPlaceholderState`.

### Sign-out

- Signing out on the phone sends `signOut`; the watch wipes its token, context, images and caches and shows the signed-out screen.
- Signing out on the watch: at the bottom of the home list, *Signed in as {handle}* (`watch.account.signedInAs`) opens a page with **Sign out** (`settings.account.signOut` or the existing key). It revokes the watch's session only; the phone stays signed in. Confirmation is the platform's (watchOS `confirmationDialog`; Wear OS `AlertDialog` from wear material3).
- A `401` from any watch request: wipe and show signed-out, then try *From the phone, automatically* once.

### Acceptance (31a)

1. Fresh install of both apps, phone signed in: the watch signs itself in within 10 s with no tap and shows *Signing in as …*.
2. Phone signed out: *Sign in on your phone* opens the phone's sign-in; finishing it signs the watch in.
3. Watch-only (phone app deleted): *Use a code* → `/link` in a browser → the watch signs in; saved places show `watch.companion.needed`; search works.
4. Sessions (11) on the phone lists the watch; revoking it signs the watch out within one request.
5. Phone sign-out signs the watch out (paired) and on its next request (unpaired, through the cascade).
6. Airplane mode on the phone, watch on Wi-Fi: home shows the last context; travel times load from the watch.
7. `WatchContext` with 30 favourites and 20 friends stays under 48 KB (unit test on the builder).

## 31b · Places and directions

### Saved places list

All favourites in 13c's order, each row icon, name, and the travel time when known. A row opens the route overview. On watchOS a plain `List`; on Wear OS `TransformingLazyColumn` of `Button`s with `secondaryLabel` for the time.

### Route overview

What Apple Maps' watch shows after choosing a destination: one glance tells you how long and how.

- **Top:** destination name (two lines max) and its address or collection on one line.
- **Mode picker:** the modes the user uses (walking, cycling, transit, driving), the last used for this destination selected (trip memory, else the phone's last selected mode). watchOS: a horizontal row of 4 `.glass` icon buttons in the `.bottomBar` toolbar region above the list; Wear OS: a `ButtonGroup` of 4 `IconToggleButton`s. Labels for VoiceOver/TalkBack from `directions.modes.*`.
- **Plan:** the fastest plan in that mode from the watch's own request. Big text: duration (*14 min*); under it *Arrive 9:14* (`guidance.background.eta`). Transit adds a row of line bullets and the first departure (*Blue 8:51 from 7th St*) and *Leave in 6 min* when relevant (`platform.widget.leaveBy.leaveIn`).
- **Map:** Wear OS only, a live map preview of the route (31i). The Apple Watch shows none.
- **Steps:** a *Steps* row (`watch.route.steps`) opening the maneuver list (glyph, distance, instruction from the plan's instructions, as 14b's step list).
- **Start:** the primary action. watchOS: a `.glassProminent` full-width button pinned in `.bottomBar`; Wear OS: the `EdgeButton`. Label *Start* (`directions.start` or `watch.route.start`). It sends `startGuidance { destination, mode, planId? }` to the phone; the phone starts 14e's guidance with that plan (or re-plans if the plan id is unknown), and the watch moves to 31c's screen. Phone not in reach: the button reads *Start on your phone* (`watch.route.startOnPhone`), disabled, with no extra line. **From 31k:** Start always works; with no phone it guides on the watch.
- **Errors:** no route: *No route found* (existing directions key); no connection: *Times need a connection* (`watch.offline.times`).

Requests: `POST /directions/estimates` for list times (one call for all frequents and the first 6 favourites, one mode each); `POST /directions/` for the overview, one mode, no alternatives.

### Acceptance (31b)

1. Morning, debug clock: Home row shows the time; Work shows *Leave in …* when 23i's Leave by plans for it.
2. Route overview shows the last mode used for that place; switching mode re-plans in under 2 s on Wi-Fi.
3. Start begins guidance on the phone (locked or not) and the watch shows 31c within 2 s.
4. Phone off: Start reads *Start on your phone* and is disabled; Steps still opens.

## 31c · Guidance on the wrist

### Model

The phone sends **`WatchGuidanceState`**, built from the same values that feed the Live Activity (23b) and the notification (23c):

```
active, mode, destinationName
headline, road, distanceText, distanceMeters, maneuverIcon   // the banner's own strings and glyph id
nextHeadline?, nextDistanceText?                              // the "then" maneuver, when close
arrivalTime, remainingText, progress                          // quantized to 1 %
transit? { stage, line { name, colour, textColour, mode }, departure?, stopsLeft?, alightStop?, boardStop? }
muted, offRoute, rerouting, arrived
cue? { kind: prepare|now|arrive|getOff|reroute, turn: left|right|straight|uturn|other, id }
sentAt
```

Maneuver glyphs: the phone sends the glyph id (the same names as the app's maneuver icon set); both watch apps bundle the same glyph set as vectors from the app's assets (an SF Symbol where the app already uses one on iOS).

### Guidance screen

As Apple Maps on Apple Watch: a full-screen maneuver card, then pages.

- **Page 1, the turn** (the screen that shows when the wrist is raised): the maneuver glyph (exception E3) above the distance, then the road or instruction under it (two lines), then the route's progress as a stock `ProgressView(value:)` (watchOS) or `LinearProgressIndicator` (Wear OS). Text uses system styles only: the distance in `.title` (watchOS) and `displayMedium` (Wear OS), the road in `.body` / `bodyLarge`. The background tint is exception E6: the accent through `.containerBackground(…, for: .tabView)` on watchOS, and `primaryContainer` through the scaffold on Wear OS. It is not the phone banner's custom dark green. When `nextHeadline` is set and within 150 m, a small *Then ↰ Main St* line.
- **Transit stages** replace the card's content with 14g's stage text: bullet, *Board the Blue toward …*, *Departs in 4 min* counting down (`Text(timerInterval:)` on watchOS, a `Text` recomposed on the minute while visible on Wear OS), *3 stops* while riding, *Get off at the next stop*, *Get off now* (keys `guidance.transit.*`).
- **Page 2, the trip:** *Arrive 9:14*, remaining time and distance, destination name, and three buttons: **Mute/Unmute** (`guidance.background.mute`/`.unmute`), **Steps**, **End** (`guidance.menu.end` or existing). End asks nothing: it ends at once, as on the phone's lock-screen card.
- **Page 3, the map:** *(Wear OS, 2026-12-20)* the vector map following heading up (default) or north up, framed by the phone's `frameCamera` with the look-ahead bearing, the dot low on the screen; a tonal button switches the view and another shows the rest of the route (*Show the whole route* / *Follow your position*). See *Guidance completed on Wear OS*. Before that: the phone's latest snapshot of the route around the current position (*Map rendering*), redrawn by the phone at most every 30 s or on a new step. Hidden when there isn't one. **From 31i:** a live, following map (not interactive on the page, so the Crown still turns pages); a tap opens 31i's full map.
- watchOS: `TabView(.verticalPage)` turned with the Digital Crown; Wear OS: `VerticalPager` with rotary input (`Modifier.rotaryScrollable` for pager) and the page indicator.
- **Arrival:** *You've arrived* style card from `guidance.arrival.*` with *Done*.
- **Stale:** no state for 90 s while `active`: the card dims and shows *Phone out of reach* (`watch.guidance.phoneAway`); it recovers on the next state.
- **Off route / rerouting:** the road line reads *Rerouting…* (existing key); no haptic until the new route's first cue.

### Haptic turn cues

The watch taps the wrist at 14e's announcement points so the user can keep the phone in a pocket.

| Cue | When (from 14e) | watchOS (app in front or in its session) | Wear OS |
|---|---|---|---|
| `prepare` | the "In 300 m, turn left" announcement | `WKInterfaceDevice.current().play(.navigationGenericManeuver)` | one 80 ms pulse |
| `now` left | the "Turn left now" announcement | `.navigationLeftTurn` | two 80 ms pulses, 120 ms apart |
| `now` right | same, right | `.navigationRightTurn` | three 80 ms pulses, 120 ms apart |
| `now` other | straight, U-turn, roundabout, keep, merge | `.navigationGenericManeuver` | one 250 ms pulse |
| `getOff` | 14g's get-off alert | `.notification` | the get-off pattern: two 250 ms pulses |
| `arrive` | arrival | `.success` | one 250 ms pulse |

- **Each cue plays once** (deduplicated by `cue.id`), and only if the state arrives within 10 s of `sentAt`.
- **When the watch app isn't in front:**
  - **watchOS:** a third-party app can't play haptics from the background outside a workout session. The phone already posts the guidance Live Activity (23b); for `now`, `getOff` and `arrive` cues it updates the activity with an `AlertConfiguration` (title the headline, no sound), which taps the wrist through the Smart Stack. `prepare` stays silent there. With *Return to app* on (watchOS Settings), raising the wrist brings the watch app back during guidance.
  - **Wear OS:** the watch's `WearableListenerService` receives the state even when the app isn't running, posts or updates the watch's own ongoing activity (31h) and plays the pattern through `Vibrator` (`VibrationEffect.createWaveform`), as long as the user hasn't muted Parchment's watch notifications.
- **Mute** silences voice on the phone and haptics on the watch together, as one setting.
- **Settings → Navigation** on the phone gains one switch, *Tap my wrist before turns* (`watch.settings.haptics`), on by default, synced with 11b.

### Starting from the watch

31b's Start and a 31e search result's Start send `startGuidance`. The phone:

1. Plans if needed (the watch's plan id if the phone can fetch it, else a fresh plan in that mode).
2. Starts 14e's background guidance without opening any screen (the same path as 14h's car start), asking for nothing new. If location permission is missing or only *When in use* with the app not running, the phone can't start: it replies `needsPhone`, and the watch says *Open Parchment on your phone to start* (`watch.guidance.needsPhone`).
3. Replies `started`, then sends states.

### Acceptance (31c)

1. Drive and walk fixtures (`--guidance-fixture`): the watch shows each maneuver within 1 s of the phone's banner; distances match the banner's text exactly.
2. Haptic cues: the debug log on the watch shows one `prepare` and one `now` per maneuver, left and right distinct; no duplicates after a reconnect.
3. watchOS with the watch app in the background: the Smart Stack shows the Live Activity and taps at `now` cues.
4. Wear OS with the screen off: the ongoing activity icon shows on the watch face and the pattern plays.
5. Transit fixture: every 14g stage renders, the countdown ticks without new states, the get-off cue fires.
6. End on the watch ends the phone's guidance; End on the phone returns the watch to home within 2 s.
7. Phone out of range for 90 s: *Phone out of reach*; back in range, it recovers without a tap.

## 31d · Transit

### Nearby departures

The answer to "what's leaving near me", as 23i's Nearby departures widget, with the same logic (`NearbyDepartures`).

- **Source:** the watch's location (one fix, `kCLLocationAccuracyHundredMeters` / `PRIORITY_BALANCED_POWER_ACCURACY`), else the phone's last fix from the context, else saved stops. `GET /transit/departures` within 400 m, as the widget does.
- **Layout:** the nearest station as the header (name, walk time *4 min walk*), then one row per line and direction: bullet, headsign (one line, truncated), and the next two times as countdowns *4, 12 min* (realtime in the accent with the live glyph, scheduled in secondary). A second station below its own header. Pull-free refresh: every 30 s while the screen is on and in front, never in the background.
- **Row tap:** the line's next departures at that stop (5), with *Count down* (`watch.departure.countDown`) on each, which starts the departure countdown: on watchOS a local notification at 2 min before and a complication timeline entry (the watch can't start an iPhone Live Activity); on Wear OS an ongoing activity with a chronometer, ending 2 min after departure (as 23c's).
- **Saved stops:** below the nearby stations, a *Saved stops* header and the user's saved stops, each opening its own departures.
- **Alerts:** a line with an active alert shows the alert glyph on its bullet; the alert's header text on its departures page.
- **Empty:** *No stops nearby* (`platform.widget.nearby.none`); no permission: the saved stops alone, with no prompt beyond the system one.

### Leave by

The 23i logic (`LeaveBy`) runs on the watch against the context's frequents, saved trips (sent in the context as `upcomingTrips`, *Data*), and trip memory. It feeds the home screen's frequent rows, the complications (31g) and, at 5 minutes before, a time-sensitive notification on the watch *Leave now for Work · Blue 8:51* (`watch.leaveBy.notify`) only when the user has turned it on (*Settings*).

### Acceptance (31d)

1. Grand Central fixture: the same rows, bullets and times as the phone's Nearby departures widget.
2. Countdown text changes every minute without a request (watchOS `Text(timerInterval:)` / Wear OS recomposition on the minute only while visible).
3. No location permission: saved stops only, no extra dialog.

## 31e · Search

- **Entry:** home's Search button. watchOS: `TextField` presentation (the system input sheet with dictation, Scribble and the keyboard on larger watches) opened immediately; Wear OS: `RemoteInput` via `wear-input` (`RemoteInputIntentHelper`) with voice as the default input and the keyboard available, opened immediately.
- **Before typing:** the input sheet sits over the *Recents* list (13d, from the context, newest first, at most 10). Tapping a recent search runs it; a recent place opens its route overview.
- **Results:** the watch calls `GET /search?q=&lat=&lng=&autocomplete=true` (12) with its location bias; up to 8 results: icon, name, *1.2 km · Café* on the second line (distance from the watch's fix, category). A row opens 31b's route overview for that place.
- **Categories:** below Recents, four quick categories (Food, Coffee, Gas, Groceries; existing category keys from 12b), each a `POST /search/category` near the user.
- **Recents from the watch:** searches and places opened on the watch are sent to the phone (command `addRecent`), which adds them to 13d's encrypted recents, so they sync everywhere. The watch never writes to the Library directly.
- **No results:** existing search empty copy. **Offline:** recents only, with *Search needs a connection* (`watch.offline.search`).

### Acceptance (31e)

1. Dictating "coffee" shows results within 2 s on Wi-Fi with distances.
2. A place opened on the watch appears in the phone's recents after it next connects.

## 31f · Friends

- **List:** friends sharing with the user, nearest first (`FriendsNearby`, 23i): avatar (phone-sent, 96 px), name, and *Downtown · 2 mi · 5 min ago* (`platform.widget.friends.fresh`). Stale (> 30 min, 20d's rule) in secondary text. 12 at most.
- **Friend page:** avatar and name, the place line, a phone-drawn snapshot centred on them with their avatar pin (when available), battery if shared, and **Directions** (31b's overview to their position; mode as last used, default walking).
- **Freshness:** the list is only as fresh as the last context. The phone sends friends' updates as they arrive over realtime (`location:updated`), coalesced to one context update every 30 s while the watch app is in front (the watch tells the phone with `watchActive`), and every 5 min otherwise.
- **No request for a fresh fix** in v1: 20h's on-demand request stays on the phone.
- **Empty:** *No friends are sharing with you* (`platform.widget.friends.none`). **Watch-only install:** `watch.companion.needed`.

### Acceptance (31f)

1. Fixture with 3 friends: the order, place lines and ages match the phone's Friends widget.
2. No ciphertext and no key material is ever written on the watch (test on `WatchContextBuilder`: the output contains only the plaintext fields).

## 31g · Glances

### watchOS: complications and Smart Stack widgets (WidgetKit)

| Widget | Families | Shows | Tap |
|---|---|---|---|
| **Leave by** | `accessoryRectangular`, `accessoryCircular` (minutes in a gauge), `accessoryInline`, `accessoryCorner` | *Leave in 6 min · Blue 8:51*; circular: the minutes and a gauge to the leave time | Route overview |
| **Nearby departures** | `accessoryRectangular` (the Smart Stack's main use) | nearest station, two lines with bullets and next times | Nearby departures |
| **Directions home** | `accessoryCircular`, `accessoryCorner` | the Home glyph; circular adds travel time when known | Route overview to Home |
| **Next turn** | relevant only during guidance, `accessoryRectangular` | Not needed: the phone's Live Activity already fills the Smart Stack (31h) | — |

- **Relevance:** `RelevantContext` / the watchOS 26 relevance API (`WidgetRelevance`): Nearby departures is relevant within 300 m of a saved stop or station the user has used; Leave by from 60 min before its plan's departure. So the Smart Stack raises them at the right moment without the user scrolling.
- **Data:** the widget extension reads the watch app's own App Group files (context and fetched departures), fetching itself through `ParchmentKit` when stale. Countdowns with `Text(timerInterval:)` / `.offset(to:)` (no per-minute reloads), as 23i.
- **Reloads:** within WidgetKit's budget: on context change (the watch app calls `WidgetCenter.reloadTimelines`), and timeline entries where the status changes. On watchOS 27, the phone can also reload them over WatchConnectivity; on 26, `transferCurrentComplicationUserInfo` when the frequents change (budget ~50 a day: used only for that).
- **Controls (watchOS 26):** a *Directions home* control (`ControlWidgetButton`) for Control Center and the Action Button on Ultra, opening the route overview to Home. The phone's existing *Directions home* and *Search* controls appear on the watch without a watch app on 26; with the watch app installed, the watch's own control wins.
- **Double Tap:** primary action of every screen (`.handGestureShortcut(.primaryAction)`): Start on the route overview, Mute on the guidance screen's trip page, refresh on Nearby departures, the first result in search.
- **Luminance reduced (Always On):** widgets drop tints to white; the app's guidance card updates once a minute with the distance rounded (`TimelineView(.everyMinute)`), no progress bar.

### Wear OS: complications, tiles and widgets

| Surface | Kind | Shows | Tap |
|---|---|---|---|
| **Leave by** complication | `SHORT_TEXT`, `RANGED_VALUE`, `LONG_TEXT` | *6 mins* (`SHORT_WORDS_SINGLE_UNIT`) with the transit glyph and the line as the title; ranged: minutes left out of 60 | Route overview |
| **Directions home** complication | `SMALL_IMAGE`, `SHORT_TEXT` | Home glyph, travel time | Route overview to Home |
| **Nearby** complication | `LONG_TEXT` | *Blue · 4 mins · 7th St* | Nearby departures |
| **Places tile** | Tile, M3 3-slot layout | title *Parchment*; main slot: up to 4 frequents as icon buttons with times under them; bottom slot `EdgeButton` *Search* | Each place opens its route overview |
| **Departures tile** | Tile | title the nearest station; main slot: 3 rows bullet, headsign, next time; bottom *Refresh* | Row opens the stop |

- **Wear OS 7 widgets:** the two tiles also ship as Wear Widgets (Glance Wear), small (2×1: the next departure or the Home time) and large (2×2: the tile's main slot), using the **dual service** pattern with the `group` attribute so a carousel slot migrates. On Wear OS 5–6 and on 7 devices without partial-height support, the tile is used.
- **Data source:** `ComplicationDataSourceService`s and the tile services read a small store on the watch (`GlanceStore`, DataStore) filled by the watch app and by a `CoroutineWorker` (WorkManager, `NetworkType.CONNECTED`, not in battery saver) every 15 min while any tile or complication is active; one request per distinct stop.
- **Timing:** countdowns use `TimeDifferenceComplicationText` (complications) and the tile's dynamic time bindings (`DynamicInstant`) so they tick without updates. `freshnessIntervalMillis` 15 min. Remote Compose has no time-until-an-instant binding, so the Departures widget shows each run's clock time, which stays right between refreshes.
- **Colours:** Material 3 dynamic colour; line bullets keep their colours.

### Acceptance (31g)

1. Each complication on a watch face, each widget in the Smart Stack, each tile and widget in the carousel, in light, dark (iOS), Always On / ambient.
2. A complication's minutes tick down for 10 minutes with no reload (logs).
3. The worker runs once per 15 min with any tile active, never with none (`dumpsys jobscheduler`).

## 31h · Live surfaces

### watchOS

- The phone's guidance and departure Live Activities (23b) already appear in the watch's Smart Stack through `.supplementalActivityFamilies([.small])`. With the watch app installed, tapping the activity on the watch opens the watch app's guidance screen (or the departure's stop page), not the iPhone's view.
- The `.small` layout: maneuver glyph or bullet over distance or countdown (23b). Check it on watchOS 26 and 27 at 41, 45/46 and 49 mm, and luminance reduced.
- Alerts on `now`, `getOff` and `arrive` (31c) are what tap the wrist when the watch app isn't in front.
- **When the watch guides on its own** (31k) there is no Live Activity, because watchOS has no ActivityKit. A *Next turn* Smart Stack widget takes its place (*Guidance complete* under *iOS as built*).

### Wear OS

- **The watch posts its own** ongoing notification for guidance while the phone guides, from the Data Layer state: `CATEGORY_NAVIGATION`, the maneuver glyph as icon, the headline and distance as text, Mute and End actions (sent to the phone).
  - **Wear OS 5–6:** wrapped in an `OngoingActivity` (static icon the maneuver glyph's monochrome vector, `Status` template `#dist# · #road#`, touch intent to the guidance screen). It shows on the watch face and in Recents.
  - **Wear OS 7:** a local **Live Update** with `ProgressStyle` (the same segments as 23c's), `setShortCriticalText(distance)` for the status chip, `setWhen` + chronometer for transit countdowns.
- **No duplicate from the phone.** The phone's guidance and countdown notifications (23c) set `setLocalOnly(true)` while a connected node has `parchment_watch`, so they don't bridge; with no watch app, they bridge as today (and on Wear OS 7, as a bridged Live Update where the OEM supports it).
- The departure countdown from 31d uses the same ongoing pattern with a chronometer.

### Acceptance (31h)

1. iOS: the Live Activity shows in the watch's Smart Stack during guidance and opens the watch app on tap.
2. Wear OS 5 emulator: the ongoing activity icon on the watch face during guidance; Wear OS 7 emulator: the status chip with the distance.
3. With the watch app installed, the watch shows one guidance notification, not two.

## 31i · Live map

> **Apple Watch: removed (2026-12-20).** Everything below now applies to Wear OS only; the watchOS parts are kept as the record of what was built and why it went (*Apple Watch: no map*).

**The first and highest-priority v2 phase.** A true slippy map on both watches that feels like Apple Maps on Apple Watch: turn the Crown and the map zooms smoothly, not in steps; drag and it follows the finger and coasts when you let go; double-tap zooms in; one button brings you back to yourself. Tiles stream in as you move, with a blurred parent tile in place until the sharp one arrives, so the screen never shows a hole.

### How the map is drawn (decision)

**Wear OS draws our vector engine; the Apple Watch has no map** (both decided 2026-12-20; both watches first drew server raster tiles). The user dot and heading, the route line and pins are the engine's own layers.

| | watchOS | Wear OS |
|---|---|---|
| **Our MapLibre engine** | Impossible: no Metal or GL surface for third-party apps (*Map rendering*) | **Chosen (2026-12-20)**, always under the Extreme budget below |
| **Server raster tiles + watch-drawn overlays** | Built first (2026-12-11), removed with the map (*Apple Watch: no map*) | Built first (2026-12-11), replaced |
| **The platform's map** (MapKit / Google Maps SDK) | Apple's cartography, not ours; kept as decision 5 | Google's cartography and a paid key; not proposed |

**The Extreme budget, always.** The web's `mapRenderBudget('extreme')` (`:core` `mapRenderBudget(PowerSaver.Extreme)`) is the watch map's only setting, whatever the battery:

- **30 fps** (`MapView.setMaximumFps`), and nothing drawn while the map is still.
- **One pixel per point:** the engine draws into a `TextureView` at 1/density the screen's size, which its parent scales up, so labels keep their size and the GPU fills a quarter of the pixels on a 2× watch. The fork has no render-scale option, so this is done in the view tree (*Vector map on Wear OS*).
- **No anti-aliasing** (`antialiasingSampleCount(0)`), `RENDER_QUALITY_BATTERY`.
- **`watch-mono`:** the Extreme saver's black-and-white map (the web's `buildRoadsOnlyStyle`): grey roads and paths and their labels on black, from the one vector source, at the watch's sizes (labels 1.15×, roads 15 % wider). No terrain, 3D buildings, decks, objects, landmarks or sky. The route and the user dot are in the accent, the only colour on screen.

**Why raster was first chosen for Wear OS (2026-12-11), and what changed.** The measured case against the engine, kept for the record:

- **Size.** `libmaplibre.so` is 16.6 MB for arm64-v8a and 12.0 MB for armeabi-v7a, uncompressed; Wear OS installs native libraries uncompressed. Measured with the engine in (2026-12-20): +6.0 MB download on arm64 and +5.3 MB on armeabi-v7a (inside the +8 MB gate below), but the installed app goes from 6.3 MB to 22.9 MB (arm64) and 18.4 MB (armeabi-v7a), past *Performance*'s ≤ 12 MB per ABI.
- **Data.** Barrelman's vector tiles carry full detail and dense z14 tiles run to hundreds of KB. `watch-mono` keeps one source and fetches no sprite; source tiles stop at z14 and are overzoomed past it. A saved 10 km² of central Manhattan came to 5.7 MB.
- **Battery.** The engine draws on the GPU while anything moves. The Extreme budget caps that at 30 fps at 1× with no multisampling, and a still map draws no frames (0 in 10 s on the emulator).
- **Parity.** The Apple Watch has no map, so there is no second look to keep in step.
- **Gate to revisit** (unchanged, now a target for the engine): on a Pixel Watch 3, ≤ +8 MB download per ABI (met), p95 frame ≤ 16.7 ms while panning at z16, and ≤ 1.2× the raster map's energy over a scripted 5-minute browse. Frame time and energy still need a real watch.

### Server: raster tiles

**Renderer.** A new internal service, **`parchment-render`** (top-level `render/`, its own `Dockerfile`, port 5002, not exposed publicly), built from **our MapLibre Native fork**, so every fork style property renders exactly as the apps draw it.

- The fork's `platform/node` N-API binding compiled for Linux x86-64 and arm64, headless OpenGL through EGL on Mesa `llvmpipe` (CPU; a GPU is optional). The fork's build scripts gain `scripts/parchment/build-node-linux.sh`, and its `FORK.md` documents the server renderer as a build target (no engine change).
- A worker pool, one `mbgl.Map` per worker in `mode: 'tile'`, `ratio: 2`, rendering 512 × 512 px per 256-point tile with symbol placement across tile edges; `sharp` encodes WebP.
- **Not tileserver-gl or Martin.** tileserver-gl ships upstream MapLibre Native, which rejects or ignores the fork's style properties, so it would need a second, cut-down style to maintain. Martin serves vector tiles only and renders nothing. Both stay out.
- **Spike first (S1):** confirm the fork builds `platform/node` on Linux with EGL and `llvmpipe`, and measure render time for the watch style at z12, z15 and z17 over Charlotte, Manhattan and a rural area. Target: p50 ≤ 150 ms, p95 ≤ 400 ms per tile on one vCPU.
- **S1 result (2026-12-11): go on arm64; x86-64 is still to build and measure.** The fork's branch is `parchment/server-renderer`, with build, images, numbers and gotchas in its `FORK.md` (*Server renderer*). The `watch` profile doesn't exist yet, so the flat Charlotte light and dark styles stood in: no terrain, hillshade, sky, globe, 3D buildings, landmarks, furniture or indoor.
  - **Build:** `platform/node` builds for linux/arm64 in Docker (headless EGL, no X11, about 30 min, `mbgl.node` 13.8 MB). The runtime image `parchment-render-base` (Ubuntu 24.04, Node 22, Mesa) is 501 MB.
  - **Per tile on 1 vCPU, render only:** p50 / p95 of 7 / 20 ms at z12, 14 / 45 ms at z15 and 19 / 81 ms at z17. WebP encoding adds 27–31 ms. With encoding the tile is about 40 / 92 ms, well inside the target.
  - **Throughput with source tiles cached:** 20.5 tiles/s on 1 vCPU, and 75–84 tiles/s on 4 vCPUs (4 workers, `LP_NUM_THREADS=0`), against the 25/s assumed in decision 7. Each worker uses about 1 GB, and its first tile takes 1–1.4 s for shader compiles.
  - **Tile size:** WebP is 10–32 KB p50. That puts about 1.5 million tiles in the 40 GB cache, so the cap is generous.
  - **Excluded from watch tiles:** 3D and terrain. Extrusions lean and break at tile seams (p95 705 ms), and terrain with hillshade costs about 10× (p95 about 1.1 s). 31n's outdoors relief needs pre-rendering or its own budget.
  - **Renderer gotcha:** the `request` callback must answer missing resources with `callback()`, never `callback(null, {})`. The latter crashes the process on the first missing glyph range.
  - **x86-64 (2026-12-12), on the production host** (Hetzner, shared vCPUs; the build capped at 2 CPUs and 4 GB took about 20 min, `mbgl.node` 14.4 MB, runtime image 670 MB). Same protocol: flat Charlotte, z12/z15/z17 over Charlotte, Manhattan and rural, `--passes 2`, sources from a primed disk cache:
    - **4 workers on 4 vCPUs:** 36.0 tiles/s light and 35.5 dark in the steady pass (30.7 / 31.0 in the first). Per tile with WebP, p50 94–99 ms and p95 208–233 ms. About 0.65 GB per worker; the first tile takes 1.4–1.5 s.
    - **1 vCPU, render only (p50 / p95):** z12 17 / 25 ms, z15 28 / 43 ms, z17 20 / 25 ms. WebP encoding is 65–83 ms a tile, about 2.5× arm64's, and is now most of the cost.
    - So x86 is about half arm64's throughput, still inside the per-tile target. At 36 tiles/s, the *about 50 tiles/s* move-out threshold below is close to the container's whole capacity.
  - These arm64 numbers come from an M-series Mac that was also running other work.
  - **Hosting (proposed for decision 7):** the existing production host, next to Barrelman, whose tiles it reads. Use one `parchment-render` container with 4 workers (one per vCPU, `mode: 'tile'`, `LP_NUM_THREADS=0`), capped at 4 CPUs and 5 GB so it can't starve Barrelman, MOTIS or Pelias. Restart workers only on a style change. Move it to its own machine only if sustained cache-miss load nears about 50 tiles/s. No GPU is needed.

**As built (2026-12-12).** `render/` in this repo, deployed on the production host as `parchment-render` (4 workers, capped at 4 CPUs and 5 GB, cache volume `parchment-render-cache`). What differs from the plan above:

- **Seams.** A pass renders one engine tile: 512 points at zoom z − 1, which is a 2 × 2 metatile of our tiles, encoded and cached together. A label crossing an engine tile's edge was cut (its anchor isn't in the neighbour's data, so no buffer helps), so the watch styles set `symbol-avoid-edges` on every symbol layer.
- **Formats.** watchOS's ImageIO has no WebP decoder, so the Apple Watch sends `Accept: image/png` (`RasterTileLoader.accept`) and gets a palette PNG (quality 90), about 29 KB against WebP's 16 KB on the same tiles. Wear OS takes WebP.
- **Version.** The two watch style files' hash plus `RENDER_DATA_EPOCH`, which is bumped by hand after a Barrelman import (Barrelman exposes no data epoch yet). The renderer re-reads the style manifest every 5 minutes and restarts its workers only when the version changes.
- **Styles.** Read from `map.parchment.app/styles/v1/manifest.json` (`watchStyles`), or from a local export with `STYLES_DIR` until the web release carrying them is live.
- **Cache.** 12 GB on production, not 40 GB: that disk is at 92 %.
- **Measured through the service** (production, 256 uncached z15 tiles, 16 at a time, palette PNG at 2×, sources fetched live from Barrelman): 44 tiles/s, p50 311 ms and p95 737 ms including queueing, 34 KB a tile. A worker idles at about 0.2 GB; the container at about 0.9 GB.
- **Not built yet:** the z0–z8 pre-render after a new version, and the warm-up of z12–z16 around a user's frequents on watch sign-in.

**Watch styles.** `web/scripts/export-map-styles.ts` gains a `watch` profile, exported beside the others and listed in the manifest:

- flat: no terrain, decks, objects, landmarks, 3D buildings or globe;
- labels and POI icons one size step up, roads 15 % wider (a watch is read at arm's length);
- POI density at the `glyph` setting, HD roads off;
- `watch-light` and `watch-dark` flavours (31n adds `outdoors-*`).

**Endpoints** (new `controllers/tiles/raster-tile.controller.ts`, service `services/tiles/raster-tile.service.ts` that calls `parchment-render`; tag **`Tiles`**):

| Call | Does |
|---|---|
| `GET /tiles/raster/manifest` | `{ version, variants: ["watch-light", "watch-dark"], tileSize: 256, scales: [1, 2], minZoom: 0, maxZoom: 18, template: "/tiles/raster/{version}/{variant}/{scale}/{z}/{x}/{y}.webp", background: { "watch-light": "#…", "watch-dark": "#…" }, attribution: "© OpenStreetMap contributors" }` |
| `GET /tiles/raster/:version/:variant/:scale/:z/:x/:y.webp` | One tile. WebP (quality 90, `smartSubsample`), or PNG when `Accept` lacks `image/webp`. `ETag`; `Cache-Control: private, max-age=2592000, immutable` (the version is in the path) |

- **Version.** `version` = the watch style's hash plus Barrelman's data epoch (bumped when a new extract is imported). A tile under an old version is still served from cache (`stale-while-revalidate` on the watch); a request for an unknown version answers `301` to the current one.
- **Auth.** Any session: phone, web, or a watch's companion session. Scoped API tokens get `403`. Never a provider key, never on the watch. Not anonymous: this isn't a public tile server.
- **Caching.** Three layers: `parchment-render`'s disk cache (LRU, 40 GB, key `version/variant/scale/z/x/y`); the watch's own cache (*On the watch*); and, after a new version, a background pre-render of z0–z8 for every variant (about 87,000 tiles a variant and scale). When a watch signs in, the server queues a low-priority render of z12–z16 within 2 km of that user's frequents, so their first map is warm. It uses the frequents rows it already holds and stores no location.
- **Rate limits** (the existing `rate-limit.middleware` tiers): 1,200 tiles per 10 minutes and 25,000 a day per session; at most 64 cache-miss renders in flight per user. Over the limit: `429` with `Retry-After`. Renderer overloaded: `503` with `Retry-After: 2`. The watch keeps showing parent tiles either way.
- **Swagger.** Manifest: summary "Watch map tile manifest", description "The current version, variants, zoom range, URL template and credit for the server-rendered raster map used by the watch apps." Tile: summary "Watch map raster tile", description "A 256-point raster tile of Parchment's map style, rendered by the server at 1× or 2×. Immutable per version; send `If-None-Match`. Requires a session. 429 and 503 carry `Retry-After`." Every error code documented.
- **Tests.** Path validation (variant, scale, z/x/y range), auth (session yes, API token 403, none 401), version redirect, caching headers, rate-limit responses, and the service's renderer client mocked by literal path.

### The map screen

Opened from a new **Map** row on home (second, after Search; `watch.home.map`), from a search result or saved place (the map centred on it with its pin selected), from the route overview's map preview, from the guidance map page, and from a friend's page.

**watchOS** (`ios/ParchmentWatch/components/map/MapCanvasView.swift`, inside a stock `NavigationStack` page):

- **Drawing:** a SwiftUI `Canvas` inside `TimelineView(.animation(paused: !isAnimating))`, drawing the tiles as resolved images, then the overlays. The `TimelineView` runs only during momentum or zoom animation; a still map draws no frames.
- **Crown zoom:** `.focusable()` and `.digitalCrownRotation($zoom, from: 2, through: 18, by: nil, sensitivity: .low, isContinuous: false, isHapticFeedbackEnabled: true, onChange:, onIdle:)` with `.digitalCrownAccessory(.hidden)`. Continuous, about 3 zoom levels a full turn, anchored on the screen centre, or on the user dot while following. The system's Crown detent haptics mark the ends of the range.
- **Pan:** `DragGesture(minimumDistance: 4)` moves the camera in the same frame as the touch. On release, `value.velocity` starts a decay (rate 0.998 a millisecond, as a scroll view's normal deceleration) that a new touch stops.
- **Double-tap:** `SpatialTapGesture(count: 2)` zooms in one level about the tapped point over 250 ms. **Tap** on a pin selects it (hit target 44 pt). **Touch and hold** marks a location (31n).
- **Chrome, all stock:** the system time and back button; `ToolbarItem(placement: .topBarTrailing)` **Recentre** (`location`, `location.fill` while following); `ToolbarItemGroup(placement: .bottomBar)` with **Search** and, when a pin is selected, its name as a `.glass` button opening the place (31o, else the route overview). The credit is a `Text` in `.caption2`, `.secondary`, at the bottom edge inside the safe area.
- **Swipe-back:** a drag that starts on the map pans; leaving is by the system back button, as in Apple Maps.

**Wear OS** (`android/wear/.../components/map/MapCanvas.kt`, inside `ScreenScaffold`):

- **Drawing:** a Compose `Canvas` drawing `ImageBitmap` tiles, then the overlays, with a `MapCameraState` holding `Animatable`s for the centre and zoom. Nothing recomposes while the map is still.
- **Rotary zoom:** `Modifier.onRotaryScrollEvent { … }` with a `FocusRequester` and `focusable()`, focus requested on resume (`rememberActiveFocusRequester`). High-resolution crowns zoom continuously (`verticalScrollPixels / pixelsPerZoom`, about 3 levels a turn). Low-resolution rotating bezels (Galaxy Watch) animate half a level per detent. `View.performHapticFeedback(SEGMENT_TICK)` at each whole level, `SEGMENT_FREQUENT_TICK` at the ends of the range.
- **Pan:** `pointerInput` with `awaitEachGesture` and a `VelocityTracker`; release starts `animateDecay(splineBasedDecay())`.
- **Double-tap and hold:** `detectTapGestures(onDoubleTap, onLongPress, onTap)`, the same actions as watchOS.
- **Swipe-to-dismiss:** the screen's `SwipeToDismissBoxState` with `Modifier.edgeSwipeToDismiss(state)` on the map, so only a swipe from the left edge leaves. Drags anywhere else pan.
- **Chrome, all stock:** `TimeText` from the scaffold; **Recentre** as a `FilledTonalIconButton` (`my_location`) at the end edge inside the round safe area; the `EdgeButton` is **Search**, or the selected pin's name, opening it; the credit as a `Text` in `labelSmall`.

**Both:**

- **Follow mode.** Opening the map without a target centres on the user and follows. Any drag or zoom off the dot leaves follow mode; Recentre returns to it at the current zoom (zoom 16 if the map is further out than 13).
- **North-up**, with the heading as a cone on the dot. Heading-up is decision 13.
- **Zoom range** 2–18; overzoom past the tiles' 18 isn't offered.
- **Previews in lists.** The route overview, a friend's page and the guidance map page show the same view with `interactive: false`, inside a stock `List` row / `Card` / page. The Crown keeps scrolling the list or turning pages there; a tap opens the full map. This replaces exception E1 and the phone's snapshots.
- **Always On / ambient.** watchOS luminance reduced: tiles at 50 % brightness, overlays outline-only, redrawn once a minute (`TimelineView(.everyMinute)`). Wear OS ambient: tiles hidden (burn-in), the route as a 1 px outline and the dot, once a minute.

### Overlays drawn on the watch (exception E7)

On Wear OS these are the engine's layers over `watch-mono` (`MapOverlays`): the route and its casing as line layers, pins as one symbol layer of pictures drawn once each, the dot as circle layers with a symbol for the cone. The dot is the accent with a white ring, not the system blue, so it stands out on the grey map. The table is the watchOS `Canvas`'s.

| Overlay | Look | Source |
|---|---|---|
| **User dot** | The system blue dot with a white ring; a 15 % accuracy halo when accuracy is worse than 20 m; a 60° heading cone | `CLLocationManager` (heading via `startUpdatingHeading`, 5° filter) / Fused Location Provider and `Sensor.TYPE_ROTATION_VECTOR` |
| **Route line** | 14e's route style: the accent, 5 pt with a 1.5 pt casing in the variant's background colour; walked part dimmed | The plan's geometry, thinned on the server (*Data*) |
| **Pins** | The place's Maki/Lucide icon (the apps' existing set) in its colour on a 28 pt disc; selected pin 36 pt | Search results, saved places, the destination, marked locations |
| **Friends** | 28 pt avatar (E4) | 31f / 31m |
| **Transit stops** while guiding a transit trip | Line bullets (E2) at boarding and alighting stops | The plan |

Overlays are drawn in the same `Canvas`, in screen space, so they stay crisp at any zoom. Nothing else is drawn by hand.

### Tile loading

Pure and shared: **`TilePyramid`** in `ParchmentKit/lib/map/` and `:core` `lib/map/`, ported once each, with the same tests on both platforms.

1. **Which level.** The ideal tile zoom is `round(zoom)`, so each tile is drawn at a scale between 0.71× and 1.41×.
2. **What to draw** for each tile in the viewport, every frame: the tile if it's decoded. Otherwise its nearest decoded ancestor (up to 4 levels up), cropped and scaled up. Otherwise its decoded children one level down. Otherwise the variant's background colour. **The screen never shows a hole.**
3. **What to fetch,** in priority order: visible tiles at the ideal level, nearest the centre first; the parent level over the viewport, so zooming out is instant; then, once the map is still, a ring one tile beyond the viewport.
4. **During a Crown or rotary zoom** no new level is requested until the zoom has been still for 150 ms (`onIdle` / a debounce); scaled tiles fill in meanwhile. A quick flick through four levels fetches only the level it lands on.
5. **While panning,** requests for tiles that have left the viewport and its ring are cancelled once the map has moved more than two tiles.
6. **Concurrency:** 4 requests at once over one HTTP/2 connection to the API; decoding off the main thread.
7. **New tiles fade in** over 150 ms (no fade with Reduce Motion).
8. **Errors:** a failed tile retries once after 2 s, then waits until the map next moves. `429` / `503` honour `Retry-After`.

### On the watch

- **Memory:** decoded tiles in an LRU of 24 (about 24 MB at 512 × 512 RGBA), dropped on a memory warning.
- **Disk:** encoded tiles in a 64 MB LRU in the caches directory (about 2,000 tiles), keyed by `version/variant/scale/z/x/y`. A tile from an older version is shown while the current one loads. Offline packs (31l) are read before the cache and never evicted by it. All wiped on sign-out.
- **Location** only while the map is on screen and the wrist is raised: `kCLLocationAccuracyNearestTenMeters` / `PRIORITY_HIGH_ACCURACY` at 1 fix a second, heading at 5°. Off as soon as the map leaves the screen or the screen dims.

### Targets

| What | Target |
|---|---|
| Frame rate while panning, zooming or coasting | 60 fps, p95 frame ≤ 16.7 ms, ≤ 1 % janky frames over a 10 s pan (Series 9 and later, Pixel Watch 2 and later); ≥ 30 fps on SE 2 and Galaxy Watch 4 |
| Touch or Crown to pixels | The camera moves in the frame the input arrives in: no network, decoding or allocation on the gesture path |
| First full screen on open | ≤ 300 ms from the watch's cache; ≤ 1 s on Wi-Fi, ≤ 1.5 s on LTE from the server's cache |
| A new area after a pan | p75 ≤ 300 ms on Wi-Fi, ≤ 600 ms on LTE, ≤ 2.5 s over the phone's Bluetooth; a cache-miss render adds ≤ 400 ms p75 |
| Data | ≤ 1.5 MB for a minute of steady browsing (about 40 tiles); median tile ≤ 30 KB, p95 ≤ 70 KB |
| Battery | 10 minutes of browsing with the screen on ≤ 3 % (Series 10 46 mm, Pixel Watch 3 45 mm) |
| Memory | Map screen ≤ 40 MB resident on top of the app |

### Accessibility (31i)

- **VoiceOver / TalkBack:** the map reads as one element, *Map, centred on {place or street}, zoom {street | neighbourhood | city}*, refreshed when the map settles. Adjustable (swipe up/down, or the Crown in VoiceOver) zooms one level; pins and the user dot are separate elements in reading order, nearest first, each *{name}, {distance} {direction}*.
- **Reduce Motion:** no coasting (the map stops on release), no fade-in, double-tap zooms without animation.
- **Large text:** the credit and chrome follow text size; the tiles don't, so the watch styles' labels start one step up.

### Copy keys (31i)

`watch.home.map` *Map*, `watch.map.recentre` *Show my location*, `watch.map.zoomIn` *Zoom in*, `watch.map.zoomOut` *Zoom out*, `watch.map.a11y.centredOn` *Map, centred on {place}*, `watch.map.a11y.zoom.street` / `.neighbourhood` / `.city` / `.region`, `watch.map.offlineArea` *Not saved for offline* (the grey area outside packs while offline, 31l).

### Acceptance (31i)

1. Turning the Crown from z12 to z17 and back zooms continuously, with no step and no blank tile; the logs show requests only at the level it stopped on.
2. A fast flick pans and coasts to a stop; a touch during the coast stops it at once.
3. Double-tap zooms one level about the tapped point; Recentre returns to the dot and follows it.
4. Wear OS: a drag from the middle pans; only a swipe from the left edge leaves. Galaxy Watch bezel detents zoom half a level each.
5. With the network off, the cached area shows sharp, the edges show scaled parents, and nothing is blank.
6. Frame stats over a scripted 10 s pan meet *Targets* on Series 9 (Instruments) and Pixel Watch 2 (`dumpsys gfxinfo`).
7. The server: tile requests from a watch session succeed; an API token gets 403; a burst over the limit gets 429 and the watch keeps drawing.
8. VoiceOver and TalkBack read the map, zoom by adjusting, and reach every pin.

## 31j · Standalone baseline

Moves every 31a–31h path that leans on the phone to the watch's own session, so the middle column of *Standalone and companion* is true. The phone link stays, but only as an accelerator.

### Sign-in on the watch alone

The signed-out screen gains a third way in, so a watch with no phone, or with a phone that isn't signed in, never needs another device:

1. **Sign in on your phone** (31a, when a phone with Parchment is in reach; hidden otherwise).
2. **Use a code** (31a's device code, approved on any signed-in device).
3. **Use email** (`watch.signIn.useEmail`), new: a stock `TextField` (watchOS, the system input with dictation, Scribble and the keyboard) / `RemoteInput` (Wear OS) for the address, then 01's existing email code (`POST /auth/verify { email }` sends it, `POST /auth/sessions { method: 'otp', email, token }` redeems it) with a code field. The session it creates is marked as a watch's (`platform`, `model` in the request, as companion sessions are), so it shows in Sessions with the watch glyph. `POST /auth/sessions` sets a cookie for clients without `Authorization`, so the watch sends `X-Session-Transport: bearer` and gets the token in the body only (a small server change, documented in Swagger).

Order on the screen: the phone button when a phone is in reach, else **Use email** as the primary (`EdgeButton` / `.glassProminent`), then the other two as secondary buttons. Passkey-only accounts still sign in by email or code; the watch never needs the identity.

### Data, straight from the server

| What | Before (31a–31h) | Now |
|---|---|---|
| Frequents, saved places | The phone's context, the server's plaintext rows as a fallback | The server's rows always (`GET /library/bookmarks/frequents`, `GET /library/bookmarks`), refreshed on open and every 6 h by the glance worker. The phone's context adds encrypted collections only |
| Recents | The phone's context | **The watch's own recents**: the last 20 places and searches opened on the watch, stored on the watch (encrypted at rest like the context). Sent to the phone with `addRecent` whenever it's in reach (31e already does this) and merged with the phone's list for display. With 31m (b) they sync through 13d's blobs instead |
| Leave by's saved trips | The phone's context (`upcomingTrips`) | `GET /library/trips` (13e's saved trips), the upcoming ones picked on the watch with 23i's rule |
| Glances (31g) | Partly from the context | Every glance fetches for itself through the watch's session, within 31g's budgets |
| Map pictures | The phone's snapshots | 31i's map; `requestSnapshot` and `WatchSnapshotRenderer` are deleted, with their images, keys and tests |
| Sign-out from elsewhere | The phone's `signOut` message, or the next `401` | Also a push: the watch registers for APNs (watchOS independent apps can) / FCM (Wear OS). Push tokens hang off a device, so the watch registers one (`POST /devices` with `platform: watchos | wearos`, `formFactor: watch`) only to hold them (`PUT /devices/current/push-tokens`). A revoked session sends a silent `sessionRevoked` push and the watch wipes at once, once `GET /auth/sessions/current` confirms its own session is gone (204 or 401): the push may name an older session the watch has just replaced by signing in again |
| Units, language, appearance | The phone's context | `GET /users/me/preferences` (11b's synced settings), the phone's context only refreshing them sooner |

- **No phone, no waiting.** No screen shows a spinner for the phone. A request to the phone that hasn't answered in 2 s is abandoned for the server path.
- **Polling, not the socket.** Screens that are live on the phone over the realtime socket poll on the watch while on screen: departures every 30 s (31d), friends every 60 s (31m). Never in the background.

### The phone as an accelerator

What the phone still adds, and only when it's in reach: signing the watch in with no tap; hand-off of guidance (31k); encrypted collections, friends and synced recents decrypted for the watch (until 31m); the route's geometry at guidance start so the watch can prefetch the map along it (31l). The phone never relays tiles or API calls: Bluetooth is slower than the watch's own Wi-Fi or LTE for anything bigger than a message.

### Copy keys (31j)

`watch.signIn.useEmail` *Use email*, `watch.signIn.emailLabel` *Your email*, `watch.signIn.emailSent` *Enter the code we sent to {email}*, `watch.signIn.codeLabel` *Code*, `watch.signIn.wrongCode` *That code didn't work*, `watch.recents.onWatch` *On this watch* (the section header when the phone's list isn't available), `watch.signIn.noAccount` *No account uses that email*, `watch.companion.friends` *Friends show here when your phone is nearby*, `watch.companion.private` *Private places show here when your phone is nearby*.

### Server (31j)

Built (2026-12-12), identical on both platforms' branches:

- `POST /auth/sessions` (01's code redemption) accepts `X-Session-Transport: bearer` (no cookie; the token in the body) and optional `{ platform, model, deviceId }`. Such a session is stored with the companion user agent and `deviceId`, has no parent, replaces an earlier session for the same `deviceId`, and lists in Sessions as that watch. A watch's session, paired or not, can't create companion sessions. Swagger documents the header and the fields.
- `POST /devices` accepts `platform: watchos | wearos` and `formFactor: watch` (`server/src/types/devices.types.ts` gains both). A watch never claims primary; `POST /devices/current/primary` and `POST /devices/current/location` answer `409` for it (`errors.devices.watchNotAllowed`). Swagger notes both.
- `sessionRevoked` (`lib/push/push-payload.ts`): an APNs background push / an FCM high-priority data message carrying only its type, sent to a watch device's tokens whenever its session ends (sign-out, revocation, *Sign out of every device*, removing the device). The tokens are read before the device row, and with it the tokens, is deleted. Wear OS takes FCM and watchOS APNs; the Apple Watch's APNs topic is `<bundle id>.watchkitapp`, and the relay is told the platform.

### Acceptance (31j)

1. Phone switched off, watch on Wi-Fi: sign in by email, see Home, Work and plaintext saved places with times, search, open departures, plan a walk; no screen mentions the phone.
2. Same on an LTE watch with Wi-Fi off.
3. Revoking the watch's session from the web wipes the watch within 10 s (push), with the watch app closed.
4. A place opened on the watch shows in its recents at once, and in the phone's recents after the phone next connects.
5. Every glance refreshes for an hour with the phone switched off, within 31g's budgets.
6. A grep finds no `requestSnapshot`, `WatchSnapshotRenderer` or snapshot image cache left in either app.

## 31k · Guidance on the watch

Turn-by-turn that runs on the watch itself: its own GPS, its own engine, its own taps and voice, with the phone left at home or never there.

### The engine, shared

The guidance logic is already pure on both platforms: none of the 76 files in `ios/Parchment/lib/guidance/` imports UIKit, SwiftUI or MapLibre, and none in `android/app/.../lib/guidance/` imports Android or MapLibre. 31k moves the parts the watch needs into the shared modules, unchanged:

| Moves to `ParchmentKit/lib/guidance/` and `:core` `lib/guidance/` | Stays in the phone app |
|---|---|
| `GuidanceEngine` (fix fusion), `RouteMatcher`, `NavRoute`, `OffRoute`, `Reroute`, `TurnAround`, `Announcements`, `Phrases`, `InstructionText`, `TurnCallout`, `GuidanceDisplay`, `LiveProgress`, `LegNavigation`, `ModeProfiles`, `GpsCadence`, `PowerBudget`, `HeadingFilter`, `SpeechDelivery`, `SpeechRate`, `StartEligibility`, and for transit `TransitStageText`, `TransitProgress`, `TransitSegments`, `TransitAnnouncement`, `AlightWatch`, `Aboard`, `StationProgress`, `MissedRecovery` | Camera, lanes, hazards, parking, decks, picture-in-picture, the vehicle puck, station guides, along-route search |

- The phone app imports them from the shared module; no copies. Their tests move with them and run for both targets.
- **A new store on the watch,** `WatchGuidanceSession` (`stores/guidance/`), drives the engine with the watch's inputs (location, heading, network) and publishes the same `WatchGuidanceState` 31c renders, so **31c's screens don't change**: they render the local session when the watch owns guidance and the phone's mirror when it doesn't.
- The phone's `GuidanceStore` is the reference: the watch session is a subset of it, not a rewrite. Anything the watch skips is listed in *Platform differences*.

### Starting on the watch

31b's **Start** now starts guidance on the watch when the phone isn't in reach, or when the phone is in reach and the user's setting is *Guide on: This watch* (below). It no longer reads *Start on your phone*.

1. The plan already on screen is used (`POST /directions/` from 31b, with `fields=guidance` for the steps, the thinned geometry ≤ 30 KB and voice instructions).
2. Location permission: the system prompt alone, the first time (watchOS *While Using* plus the `location` background mode; Wear OS `ACCESS_FINE_LOCATION`, then `ACCESS_BACKGROUND_LOCATION` is **not** needed because a foreground service runs).
3. 31c's guidance screen opens on the turn page.

### Location while guiding

| | watchOS | Wear OS |
|---|---|---|
| **Keeping it running** | `WKBackgroundModes` `location`, `allowsBackgroundLocationUpdates = true` and a `CLBackgroundActivitySession` for the trip, so updates continue with the wrist down | A foreground service of type `location`, with the ongoing activity (31h) as its notification |
| **Accuracy and cadence** | From the ported `GpsCadence` and `ModeProfiles`: walking `kCLLocationAccuracyNearestTenMeters`, 5 m filter; cycling and driving `kCLLocationAccuracyBest`, 1 s | Fused Location Provider: walking `PRIORITY_HIGH_ACCURACY`, 2 s; cycling and driving 1 s |
| **Activity type** | `.fitness` walking and cycling, `.automotiveNavigation` driving, `.otherNavigation` transit | `Priority` as left, `setWaitForAccurateLocation(true)` at start only |
| **Back to the app** | While the session runs, raising the wrist returns to the guidance screen (the system's session-app behaviour; spike S2 confirms it for a background-location session, else *Return to app* in Settings is documented in Help) | Tapping the ongoing activity |

### Taps and voice

- **Taps:** 31c's table, played locally from the engine's announcement points. watchOS plays `WKInterfaceDevice.play(…)` while frontmost or in its background location session (**spike S2**: confirm `play` is heard while backgrounded in a `CLBackgroundActivitySession`; if not, each `now`, `getOff` and `arrive` cue posts a time-sensitive local notification with no banner text beyond the headline, which taps the wrist). Wear OS plays the `Vibrator` waveforms as today.
- **Voice:** the ported `Announcements` and `SpeechDelivery`, spoken with `AVSpeechSynthesizer` (`AVAudioSession` category `.playback`, mode `.voicePrompt`, ducking others) / `TextToSpeech` with `AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE` and transient audio focus with ducking. Bluetooth headphones are used when connected.
- **Voice setting** on the watch, a three-way `Picker` / `ButtonGroup` on the trip page's options: **Voice and taps**, **Taps only**, **Silent** (`watch.guidance.voice.*`). Preselected: *Voice and taps* when headphones are connected, else *Taps only*: the watch speaker in a quiet street is rarely what people want.
- **Mute** on the trip page still means *Silent* for this trip, and on the phone too when it mirrors.

### Off route and rerouting

- The ported `OffRoute` and `Reroute` with the phone's thresholds per mode. The road line reads *Rerouting…*; one `reroute` cue, then nothing until the new route's first cue.
- **Reroute request:** `POST /directions/` from the current fix and heading, same mode, remaining waypoints, `fields=guidance`, 10 s timeout, one retry. Transit: 14g's `MissedRecovery` asks for the next connections.
- **No connection:** guidance continues on the existing route. Off route, the turn page shows *Head back to the route* (`watch.guidance.backToRoute`) with a bearing arrow (E9) and the distance to the nearest point of the route, until it's rejoined or the network returns.

### Hand-off between phone and watch

One owner at a time (*Shared rules*). The phone sends the route's geometry and steps to the watch when guidance starts and on every reroute (extending 31c's `/parchment/route` message with `geometry`, ≤ 30 KB thinned, and `planId`), so the watch can take over without a request.

| Situation | What happens |
|---|---|
| **Phone guiding, user walks away from it** | When the phone has been out of reach for 30 s (`WCSession.isReachable` false / the `parchment_phone` node gone) and *Continue on this watch* is on for that mode, the watch starts its own session on the route it holds, from its own fix, and taps once with *Guiding on your watch* (`watch.guidance.tookOver`). On by default for walking and cycling, off for driving (the phone is usually in the car), as Google's auto-launch is set per mode |
| **…and comes back** | On reconnection the watch sends `ownership { owner: watch, progress }`. If the phone hasn't moved more than 50 m in the last 2 minutes, it ends its own session quietly and mirrors the watch; otherwise the phone keeps ownership and the watch returns to mirroring |
| **Watch guiding, phone in reach** | The phone shows a banner *Guiding on your watch* with **Continue here** (`watch.guidance.continueOnPhone`). CarPlay or Android Auto connecting takes over automatically (14h) |
| **Start pressed on the watch, phone in reach** | The watch's setting **Guide on** (`watch.settings.guideOn`): *This watch* or *My phone*. Preselected *My phone* for driving, *This watch* for walking and cycling, transit *My phone* |
| **Watch guiding, user taps End on the phone** | Ends on both |

Messages (phone link, both directions): `handoff { route, planId, progress { legIndex, stepIndex, distanceAlong }, muted, voice, startedAt }` → `accepted | refused`; `ownership { owner, progress }`. Neither involves the server.

Their fields, exactly (JSON; unknown fields ignored, absent optionals omitted):

```
/parchment/route  (31c's WatchRouteSteps, two optional fields added)
  routeId, steps [ { maneuverIcon?, text, distanceMeters? } ], route [[lng, lat]]   // 31c, unchanged
  planId?                                     // the plan's id; the watch's own plan or the phone's
  geometry? [ {                               // one entry per segment of the guided leg, in order
    mode,                                     // walking | cycling | driving | transit …, as the segment's
    points [[lng, lat]],                      // thinned so the whole message stays ≤ 30 KB
    instructions [ { type, modifier?, text, at? [lng, lat], distance, duration, street?, exit? } ],
    duration?                                 // planned seconds, wait included
    plan? { mode, startTime, endTime, duration, distance, waitSeconds?, ownership, legIndex, end?, details? }
                                              // the plan's own segment without its line or steps (a ride's stops and
                                              // times, a dock, where it ends); on every segment or none
  } ]

handoff    { route: <the /parchment/route object above>, planId?, progress { legIndex, stepIndex, distanceAlong },
             muted, voice: all | taps | off, startedAt }          // startedAt: epoch ms the trip began
ownership  { owner: phone | watch | none, progress? { legIndex, stepIndex, distanceAlong } }
```

- **Transport.** Both are commands on the existing command paths, in either direction: `/parchment/cmd/handoff/<id>` and `/parchment/cmd/ownership/<id>`, answered on `/parchment/reply/<id>` with 31a's `WatchReply`. For `handoff`, `ok: true` is *accepted* and `ok: false` *refused*. For `ownership { owner: watch }` sent by the watch on reconnection, `ok: true` means the phone ended its session and the watch keeps guiding; `ok: false` means the phone keeps it and the watch goes back to mirroring.
- **`owner: phone`** from the phone's *Continue here*: the watch answers by sending `handoff` to the phone and, once accepted, ends its own session and mirrors. **`owner: none`**: End on the phone's banner; the watch ends its session (*Ends on both*).
- `distanceAlong` is metres along the guided leg; `stepIndex` indexes the leg's maneuvers in `steps`.

### LTE, Wi-Fi and paired

| | Paired, phone owns | Paired, watch owns | Phone away, LTE or Wi-Fi | No network |
|---|---|---|---|---|
| Position | The phone's | The watch's GPS | The watch's GPS | The watch's GPS |
| Reroutes | The phone | The watch (its own network; the phone's when Wear routes through it) | The watch | None: back-to-route |
| Transit realtime | The phone | The watch, every 30 s while waiting or riding | The watch | Schedule only, marked |
| Map | Watch tiles | Watch tiles, corridor prefetched | Same | Packs and the corridor (31l) |

### Battery (31k)

- GPS is the cost; the ported `PowerBudget` and `GpsCadence` decide it. The screen stays off between cues; the guidance screen updates once a second only while the wrist is raised.
- **Targets** for an hour of standalone guidance with the wrist raised at each turn (Series 10 46 mm, Pixel Watch 3 45 mm): walking ≤ 15 %, cycling ≤ 20 %, driving ≤ 20 %, transit ≤ 10 % (GPS only near stops).
- **Low battery:** below 20 % the watch drops to *Taps only* and walking's cadence to one fix every 4 s; below 10 % with the phone in reach it hands guidance to the phone. Both are silent changes shown on the trip page, not dialogs.
- **Network:** reroutes and transit realtime only; ≤ 100 KB for a typical hour on foot.

### Copy keys (31k)

`watch.guidance.tookOver` *Guiding on your watch*, `watch.guidance.continueOnPhone` *Continue here*, `watch.guidance.onWatch` *Guiding on your watch* (the phone's banner), `watch.guidance.backToRoute` *Head back to the route*, `watch.guidance.voice.all` *Voice and taps*, `watch.guidance.voice.taps` *Taps only*, `watch.guidance.voice.off` *Silent*, `watch.settings.guideOn.title` *Guide on* (a key can't be both a string and the parent of `.watch` and `.phone`), `watch.settings.guideOn.watch` *This watch*, `watch.settings.guideOn.phone` *My phone*, `watch.settings.continueOnWatch` *Continue on this watch*, `watch.guidance.lowBattery` *Saving battery: taps only*.

### Acceptance (31k)

1. Phone off, walking fixture replayed into the watch's location (simulator GPX / `adb emu geo` script): every maneuver shows and taps at the same points as the phone's run of the same fixture; distances match its banner strings.
2. Leaving the route by 60 m reroutes within 10 s on Wi-Fi; with the network off, *Head back to the route* shows with an arrow.
3. Wrist down for the whole walk: every `now` cue still taps (both platforms), voice speaks through headphones.
4. Phone guiding a walk, phone put in airplane mode: the watch takes over within 40 s and keeps guiding; airplane mode off with the phone left behind: the phone ends its session and the watch keeps ownership.
5. Transit fixture standalone: waiting, boarding, stops left and get-off fire from the watch's GPS and its own departures polling.
6. Battery over a 30-minute real walk is within the walking target, pro rata.
7. The shared guidance tests pass in `ParchmentKitWatch` and `:core` (the same suites the phone runs).

## 31l · Offline on the watch

> **Apple Watch: removed (2026-12-20).** The Apple Watch keeps *What works with no connection* minus the map.

**Wear OS (2026-12-20):** saved areas and the route corridor are the engine's own offline regions of `watch-mono` (*Vector map on Wear OS*). The raster pack design below is kept for history; no watch uses it now.

Raster tile packs on the watch: for areas the user saves, and along the route they're about to take. 31i's raster format makes this cheap: a 10 × 10 km city at z10–z16 is about 550 tiles, roughly 16 MB, against hundreds of MB for 21's vector areas.

### What a pack is

- **One PMTiles file** of 31i's WebP tiles for one variant and scale, z10–z16 by default (z17 for areas under 4 km², z18 for 31n's hikes). Read on the watch by a small pure PMTiles reader (`ParchmentKit/lib/map/PMTilesReader`, `:core` `lib/map/`), tested against the same fixture file on both platforms.
- **Made by the server,** so the watch downloads one file instead of thousands of tiles. Packs for the same tiles are shared between users: the server snaps the bounds out to z12 tiles and caches by `version/variant/scale/zooms/tile range`.
- **Pinned on the watch,** never evicted by 31i's cache; checked before it.

### Where packs come from

| Source | How |
|---|---|
| **The phone's offline areas (21)** | The phone's Offline maps page gains one switch, **Save on my watch too** (`watch.offline.syncToWatch`), on by default when a watch with Parchment is paired. The phone sends each area's bounds and name to the watch (`offlineAreas` in the context); the watch fetches the packs itself |
| **Saved on the watch** | The map's toolbar gains **Save this area** (`watch.offline.saveArea`, `arrow.down.circle`), saving the area on screen plus 2 km (the standalone path; no phone needed) |
| **The route** | When guidance starts, or a route overview is opened for a trip more than 1 km long, the watch prefetches z13–z16 within 300 m of the route into its cache, pinned until the trip ends. Up to 8 MB on cellular and 40 MB on Wi-Fi |
| **Hikes (31n)** | Saved hikes add their corridor at z12–z17 in the outdoors variant |

### Downloading

- **watchOS:** a background `URLSession` download per pack. The system runs it when it can, faster on the charger and on Wi-Fi.
- **Wear OS:** WorkManager, `NetworkType.UNMETERED` and `setRequiresCharging(true)` by default, asking for a high-bandwidth network while it runs (Google's guidance) and releasing it when done. Progress in a foreground notification.
- Cellular downloads only when the user allows them (*Decisions for the user* 9). The route corridor is the exception, within its cap above.
- **Refresh:** when a pack's version is more than 60 days older than the current one, it's refreshed on the next charge. The old pack keeps working until the new one is complete.
- **Storage:** a 1 GB cap by default, the oldest unused area going first; the Offline maps page on the watch shows the total.

### Offline maps on the watch

A **Offline maps** row at the bottom of home (`watch.offline.title`) opens a `List` / `TransformingLazyColumn`: each area with its size and state (*Ready*, *Waiting for Wi-Fi*, *Downloading 40 %*, *Waiting to charge*), swipe to delete (watchOS `.swipeActions` / Wear `SwipeToReveal`), and *120 MB of 1 GB used* as the footer.

### What works with no connection

| Works | Doesn't |
|---|---|
| The map inside packs and the cache; outside, a grey area (`watch.map.offlineArea`) | Planning a new route (decision 11) |
| Guidance on a route already planned: maneuvers, taps, voice, *Head back to the route* | Rerouting |
| Saved places, Home and Work, recents, the last departures with their age | Search beyond saved places and recents; place details beyond what was cached |
| Marked locations and Backtrack (31n) | Transit realtime |

Apple's watch plans routes offline in every mode from its synced areas, and Google's only for driving. Parchment's watch plans none offline: decision 11 asks whether to bring 21c's street packages and local routing to the watch later.

### Server (31l)

| Call | Does |
|---|---|
| `POST /tiles/raster/packs { bounds \| corridor { polyline, bufferMetres }, variant, scale, minZoom, maxZoom }` | `202 { packId, tileCount, estimatedBytes }`. ≤ 60,000 tiles and ≤ 1.5 GB a pack; 20 packs a day per user |
| `GET /tiles/raster/packs/:packId` | `{ status: queued \| rendering \| ready \| failed, progress, bytes, version }` |
| `GET /tiles/raster/packs/:packId/file` | The PMTiles file, with `Range` support, `ETag` and `Content-Length` (resumable downloads) |

Rendered by `parchment-render` at low priority, kept 30 days after the last download. Swagger tag `Tiles`; each documented with its limits and the polling interval (10 s).

**As built (2026-12-12)**, the same on both watches' branches:

- **No pack files on disk.** A pack is its list of tiles pinned in `parchment-render`'s existing cache plus the PMTiles layout over them (`render/src/packs.ts`, `pmtiles.ts`). The file endpoint streams the header and directories, built from the tiles' lengths, then the pinned tiles themselves, with `Range`, `If-Range`, `ETag` and `Content-Length`. Pinned tiles count inside `CACHE_MAX_GB`, and packs may pin at most `PACKS_MAX_GB` of it (default 40 % of the cache: 4.8 GB of production's 12 GB). Over that, `POST` answers `503` with `Retry-After: 3600`. Only the pack's metadata is written, as small JSON in the cache volume's `.packs/`.
- **The archive:** PMTiles v3, uncompressed directories (leaf directories past 16 KB of root), clustered, one entry per tile. `format` picks WebP (default) or PNG, since the Apple Watch can't decode WebP; the pack id covers the format.
- **Request body:** `bounds { west, south, east, north }` or `corridor { polyline: [[lng, lat]], bufferMetres }` (10–5,000 m, at most 10,000 points), never both; `variant`, `scale` (default 2), `format`, `minZoom`, `maxZoom`. Defaults: an area z10–z16 (z17 under 4 km²), a corridor z12–z16. Bounds snap out to z12 tiles; corridors don't snap. A pack over 60,000 tiles or 1.5 GB estimated answers `413` with the counts.
- **Limits:** 20 new packs a day per user; status 600 requests per 10 minutes and downloads 120 per 10 minutes per session, with at most 2 downloads in flight. Scoped API tokens get `403`.
- **Rendering:** at most 32 packs queued, one built at a time, 8 tiles in flight through the pool's new background queue, which runs only when no map request waits and always leaves one worker for the map. A pack whose styles change mid-build fails, and the watch asks again under the new version.
- **Kept** 30 days after it was last made or downloaded, swept hourly. The renderer reloads packs and re-pins their tiles before its cache index evicts anything.
- **Pure parts** with tests beside them: `server/src/lib/tiles/raster-pack.ts` (snapping, corridor cover, defaults, caps) and the renderer's `pmtiles.ts` and `packs.ts`. `scripts/pmtiles-fixture.ts` writes the PMTiles fixture both watches' readers test against (`android/core/src/test/resources/pmtiles/pack.pmtiles`).
- **Test server:** `scripts/native-test-server` makes packs from its numbered tiles with the server's own planner, rendering for 3 s so progress shows.

### Copy keys (31l)

`watch.offline.title` *Offline maps*, `watch.offline.saveArea` *Save this area*, `watch.offline.syncToWatch` *Save on my watch too*, `watch.offline.ready` *Ready*, `watch.offline.waitingWifi` *Waiting for Wi-Fi*, `watch.offline.waitingCharge` *Waiting to charge*, `watch.offline.downloading` *Downloading {percent}*, `watch.offline.storage` *{used} of {total} used*, `watch.offline.none` *Save an area from the map to use it with no connection*.

### Acceptance (31l)

1. An area saved on the phone appears on the watch and is *Ready* after a charge on Wi-Fi, with the phone switched off for the download.
2. Network off: the area pans and zooms from z10 to z16 with no grey tiles inside it.
3. A planned 5 km walk prefetches its corridor; network off at the start, the whole walk is guided with the map.
4. A watch-only install saves an area from its own map.
5. Deleting an area frees its storage; the footer updates.

## 31m · Private data without the phone

Friends' locations, places in encrypted collections, and the synced recents are end-to-end encrypted. 31m decides what happens when the phone is away. **Decided (2026-12-13): option (b), synced automatically and on by default** (*Decisions for the user* 8); built as *31m as built* below.

### What needs which key

| Data | Encrypted with | Derived from |
|---|---|---|
| Friends' locations (20, 22) | ECDH between the friend's key and the user's X25519 encryption key | The seed (`deriveEncryptionKeyPair`, HKDF) |
| Recents, search history, friend pins | The personal key (`parchment-personal-v1`) | The seed |
| The user's own private collections | A key per collection and version (`deriveCollectionKey`, HKDF of the seed and the collection id) | The seed, per collection |
| Collections shared with the user | The owner's collection key, held outright by the recipient | Received through 13g's sharing, stored under the personal key |
| Signatures (identity, friend requests, transfers, rotation) | The Ed25519 signing key | The seed |

### Options

| | (a) Phone-only | **(b) Read keys on the watch (recommended)** | (c) A key per device |
|---|---|---|---|
| **What the watch holds** | Nothing | The X25519 encryption private key, the personal key, the metadata key, and the current key of each of the user's private collections. **Not** the seed, **not** the signing key | Its own X25519 key pair, registered by the phone and signed by the identity |
| **What works without the phone** | Nothing private: friends and encrypted places show their last-received copy with its age, then *Open Parchment on your phone to see the rest* | Reading friends, private and shared collections, synced recents and search history; writing recents | The same as (b) |
| **What still needs the phone** | Everything private | Anything that signs: adding friends, accepting shares, rotating keys, sharing location | Same |
| **How keys get there** | — | 13i's device transfer with a new scope: the watch is the receiver; the phone, or any device holding the seed, the sender. Over the phone link when paired, or the watch shows 13i's QR and match code for a phone or browser to scan | The phone signs the watch's public key; friends and collection owners encrypt to every device key the user has |
| **If the watch is stolen** | Exposes the last context until sign-out | Exposes read access to private data until the user **rotates keys** (13i): revoking the session wipes the watch at its next connection, but a watch kept offline keeps the keys | Revoking the one device key ends its access to new data; no rotation needed |
| **Cost** | None | One new transfer scope, storage on the watch, a wipe path | Changes every client's encryption (20e's broadcaster, 13's collection sharing) and federation; months, not a phase |

**Recommendation was (b), opt-in; Alex chose (b) on by default, with no setup,** and (c) as the long-term fix if watch use grows. (b) reuses 13i's audited transfer and keeps the two things that matter most off the watch: the seed (so the watch can never become the identity or recover it) and the signing key (so a stolen watch can't impersonate the user to friends). Its weakness is revocation: once a key is on a device that stays offline, only rotation takes it back. The opt-in and its one line of copy make that the user's choice.

### If (b) is chosen

- **Turning it off:** on the phone, the watch section of Settings → Navigation → **Friends and private places on your watch** (`watch.keys.toggle`), with one line under it, *Your watch can show them without your phone. If you lose your watch, reset your keys* (`watch.keys.detail`). **On by default**; the keys go with no setup. The watch-only QR transfer is not built.
- **Transfer:** 13i's protocol with `scope: "watch-read"`: the watch makes an ephemeral X25519 key; the sender seals `{ encryptionPrivateKey, personalKey, metadataKey, collectionKeys: [{ collectionId, version, key }], kmVersion }` to it and signs with the identity key; the watch verifies the signature against the user's published identity key before storing. Paired, the sealed bundle goes over the phone link; otherwise over `/device-transfer` with the QR. The server never sees plaintext keys.
- **Storage:** watchOS Keychain, `kSecAttrAccessibleWhenPasscodeSetThisDeviceOnly` (gone if the passcode is removed); Wear OS encrypted with a Keystore key that requires a secure lock screen (`setUserAuthenticationRequired` isn't usable on a watch, so the app refuses to store keys when `KeyguardManager.isDeviceSecure` is false and says *Set a screen lock to use this*). Wrist detection off: keys are dropped and fetched again when the phone is next in reach.
- **Wipe:** on sign-out, session revocation (31j's push), the switch turned off, or a `kmVersion` change (13i rotation): the watch deletes the keys and asks for a new transfer when the phone is next in reach.
- **New collections:** collection keys can't be derived without the seed, so a private collection created or rotated after the transfer shows on the watch only once the phone next sends a bundle update (sealed the same way, over the phone link).
- **Use:** the shared decryption code from `ParchmentKit` / `:core` (13's envelopes, 20's friend decryption) runs on the watch. Friends poll `GET /location/e2ee/friends` every 60 s while their screen is open, never in the background; encrypted collections and recents refresh on open.

### Server (31m)

As built: the transfer runs over the paired link, so the server never sees it and `/device-transfer` is unchanged. Instead the watch records what it holds on its own session: `PUT /auth/sessions/current/key-scope { scope: "watch-read" | null }` (204; 403 for a session that isn't a watch's), stored in `sessions.key_scope` (migration 0075). `GET /auth/sessions` returns `keyScope` on each row, and Sessions shows *Can read private data* (`settings.auth.sessions.canReadPrivate`). Both documented in Swagger.

### Acceptance (31m, if b)

1. Switch on, phone switched off: the watch shows friends with fresh positions on Wi-Fi and private collections' places.
2. Key rotation on the phone wipes the watch's keys at its next request; friends fall back to (a)'s line.
3. A test on the transfer payload: no seed, no signing key; a bundle with a bad signature is refused.
4. Wear OS with no screen lock: the switch refuses with the line above.

## 31n · Outdoors

Apple's hiking features on the watch, from our own data: trails and trailheads in search, elevation along the route, marked locations and Backtrack. OpenStreetMap and Mapterhorn's DEM are global, so this works everywhere our data reaches.

> **Status (2026-12-13):** the outdoor map layers moved out of scope to PAR-457. Both watches always draw the standard variant; the Standard / Outdoors picker, the clients' variant switching and the Outdoors-only elevation line are gone (git history and PAR-457 keep them). The server's `outdoors-*` variants and the renderer stay, unused by the watches. Elevation along routes, marked locations, Backtrack and Trails search are unchanged. *The outdoors map* below is kept as PAR-457's starting point.

### The outdoors map (PAR-457)

- **Variants** `outdoors-light` and `outdoors-dark` in the watch profile (31i), plus `-ft` copies for imperial units, because contour labels are baked into raster tiles.
- **Contours** at 10 m / 20 m / 50 m (or 25 / 50 / 100 ft) by zoom, index lines thicker and labelled. Generated in Barrelman from Mapterhorn's terrarium DEM (the source 06 already uses) with `gdal_contour`, served by Martin as a vector source. Barrelman work, documented in its repo.
- **Hillshade** from the same DEM as a `hillshade` layer (MapLibre Native draws it on the server).
- **Trails:** paths and tracks drawn by `sac_scale` and `trail_visibility`, hiking route relations (`route=hiking`) labelled with their names, trailheads (`highway=trailhead`) as green dots, peaks and saddles with their elevation. If Barrelman's schema lacks route relations or trailheads, 31n adds them to its import.
- **When it's used:** the map's options (a toolbar button, `map` / `layers`) switch **Standard** and **Outdoors** (`watch.map.style.*`); the watch remembers the choice. Starting a walk whose route is mostly on paths or tracks switches to Outdoors for that trip.

### Trails and elevation

- **Trail search:** *Trails* joins the search categories (31e), backed by a `trails` category in 12b's list (added if missing) that returns trailheads and named routes near the user with length and ascent.
- **Elevation along a route:** `POST /directions/` gains `elevation: true`, adding `elevationProfile { distances[], elevations[], ascent, descent }` (≤ 200 samples, from the elevation GraphHopper already returns to `trip.service`). Swagger documents the field.
- **Route overview** for walking and cycling shows *↑ 320 m ↓ 140 m* under the duration, and a profile row: Swift Charts `Chart` with an `AreaMark` (watchOS, a system framework) / exception E8 (Wear OS). During guidance, the trip page shows the profile with the current position and *420 m to the top*.
- **Current elevation** from the barometer (`CMAltimeter` absolute altitude / `Sensor.TYPE_PRESSURE` corrected by the DEM at the first fix), read while the map is open and saved with each marked location.

### Marked locations

- **Touch and hold** on the map marks a location (Apple's *Mark Location*), with the system's confirmation haptic. The Apple Watch, with no map, marks from *Mark location* on its Outdoors page. A pin appears; its page has the coordinates, elevation, distance and a bearing arrow (E9), **Directions** and **Delete**.
- Up to 50, stored on the watch. Sent to the phone (`addMarkedLocation`) when it's in reach, which saves them into a private **Marked locations** collection (13c), so they sync to the user's devices; with 31m (b) the watch writes them itself. Never written to a plaintext collection: they're often where someone parked or lives.

### Backtrack

- **Start** from the map's options (Outdoors on the Apple Watch) (*Record my path*, `watch.backtrack.start`), or automatically when guidance starts on a walk more than half on `path`, `track` or `bridleway` (`TrailWalk`).
- **Recording:** one fix every 5 s with a 10 m filter, through 31k's background location session; drawn on the map as a dashed line in the accent (Wear OS).
- **Retrace** (`watch.backtrack.retrace`) reverses the recorded path and guides along it with 31k's engine (off-track alerts, taps at bends over 45°), all on the watch, with no network.
- **Privacy:** the path never leaves the watch. It's deleted 24 hours after recording stops, or on sign-out.

### Server as built (31n, 2026-12-12)

- **Contours** (Barrelman PR #598, on `dev`, not released): `scripts/build-contours.sh` ("Build Contours" in the console) draws contours from Mapterhorn's z12 terrarium tiles with GDAL, one z10 cell at a time, into `contours.mbtiles`. Martin serves it as the `contours` source once its commented-out `mbtiles` entry is enabled.
  - **Bands:** 50 m at z10–11, 20 m at z12 and 10 m from z13, with 100, 50 and 25 ft in a second layer. The layers are `contour` and `contour_ft`, with `ele` and `idx` (index lines). Tiles stop at z13 and are overzoomed past it.
  - **Coverage** is `CONTOUR_COVERAGE` over the areas in `config/contours.json`. A stopped build resumes.
  - **Measured:** North America and Europe come to about 48 GB (112,056 cells). The six mountain areas come to about 9 GB. The Alps alone run about 2.3 MB and 9 s a cell on vega2. Decision 14 is still open.
- **Styles:** `outdoors-light`, `outdoors-dark` and their `-ft` copies (`web/src/lib/map-style/outdoors-style.ts`) are the watch style plus:
  - Mapterhorn hillshade (DEM to z12).
  - Contour lines, with index lines labelled.
  - Paths and tracks drawn as trails, dashed by `sac_scale`.
  - Trailhead dots.
  - Peaks and saddles with their height in the variant's unit.
  
  They're exported in `watchStyles`, so `parchment-render` and `GET /tiles/raster/manifest` list them with no code change. The manifest's `attribution` adds © Mapterhorn when they're present. Adding them changes the style version, so the renderer's cache starts afresh once.
- **Not in the tiles yet:** `sac_scale`, `trail_visibility`, trailheads and hiking route names. Barrelman imports all four into `geo_places`, but no vector source carries them; the basemap's paths and `mountain_peak` do. The style reads those fields wherever a source provides them. Showing them needs a Barrelman `trails` tile source.
- **Elevation:** `POST /directions/` with `elevation: true` adds `elevationProfile { distances, elevations, ascent, descent }` beside `trip` in each `trips[]` entry (`server/src/lib/directions/elevation-profile.ts`).
  - At most 200 samples, taken from the heights GraphHopper already returns.
  - Ascent and descent are the router's segment totals, as the web's trip detail shows them, not counting driving.
  - The field is absent for a trip with no heights.
- **Trails:** the category `group/trails` covers `highway/trailhead`, `type/route/hiking` and `type/route/foot`. A result that is a trail carries `trail { value: { length, ascent } }`: the length comes from its line or its `distance` tag, and `ascent` comes from its `ascent` tag, or is null.
- **Test server:** the outdoors variants are numbered tiles over shaded relief and contours of two NoDa hills. `elevation: true` and `group/trails` answer through the server's own code.

### Copy keys (31n)

`watch.map.markLocation` *Mark location*, `watch.map.marked` *Marked location*, `watch.route.ascent` *↑ {ascent} ↓ {descent}*, `watch.route.toTop` *{distance} to the top*, `watch.map.elevation` *Elevation {value}*, `watch.backtrack.start` *Record my path*, `watch.backtrack.stop` *Stop recording*, `watch.backtrack.retrace` *Retrace my path*, `search.categories.trails` *Trails* (if 12b lacks it).

### Acceptance (31n)

1. Outdoors map over a fixture mountain area shows contours, hillshade, trails and trailheads at z13–z16, light and dark, metres and feet.
2. A walking route over a hill shows ascent and descent matching the web's trip detail within 5 %.
3. A marked location survives a restart, reaches the phone's *Marked locations* collection encrypted, and is never sent in plaintext (test on the command payload and the phone's save path).
4. Backtrack over a recorded GPX fixture retraces with taps at the bends, network off.

## 31o · Place and trip depth

The rest of the gap table: the things Apple Maps and Google Maps show on the watch that Parchment doesn't yet.

| Feature | What the watch does | Data |
|---|---|---|
| **Place details** | A search result, saved place or map pin opens a place page: name, category, *Open until 9 PM* / *Closed*, today's hours (a row opens the week), address, phone (**Call**: `tel:` through `openSystemURL` / `ACTION_DIAL`, cellular watches call directly), rating when 10b has one, a map preview (31i, Wear OS), and **Directions** as the primary action (`.bottomBar` / `EdgeButton`). **Save** to Home, Work or a plaintext collection; to private ones only with 31m (b) or the phone | `GET /places/details` (10), with `fields=watch` to keep the response under 20 KB |
| **Route choices** | The route overview shows up to 3 routes; the Crown scrolls them (Apple's behaviour). Each row: duration, *via Main St* or the line bullets, arrival. Start uses the selected one | `POST /directions/`: its `trips` already hold the planner's options for the mode |
| **Collections as guides** | *Collections* on home (after Saved places): each collection's places as a list and as pins on the map. Shared collections from friends appear here too (Apple's Guides) | `GET /library/collections` and their bookmarks; encrypted ones per 31m |
| **More categories** | Search's four categories become eight, the phone's first eight browse shortcuts (12b), plus Trails (31n) | `POST /search/category` |
| **Share arrival** | During guidance, **Share arrival** on the trip page sends *{name} is on the way, arriving at 9:14* to chosen friends and keeps it updated | Decided (decision 12): sent by the phone through its own location sharing; see *31m as built* |
| **Siri** (watchOS) | App Intents on the watch: *Directions home*, *Directions to {saved place}*, *Nearby departures*, as App Shortcuts | `ParchmentKit` intents (23e) compiled for watchOS |
| **Double Tap and the Action Button** | Double Tap: Start on the route overview (31g already maps the rest). Ultra's Action Button: the *Directions home* control (31g) | — |

### Accessibility polish (31o)

- Place pages read as one element per row; *Call* and *Directions* labelled.
- Route choices read *Route 2 of 3, 14 minutes, via Main Street, arrive 9:14*.
- The map's pins (31i) gain a VoiceOver rotor / TalkBack navigation by pin.

### Copy keys (31o)

`watch.place.openUntil` *Open until {time}* (or 10's existing key), `watch.place.call` *Call*, `watch.place.hours` *Hours*, `watch.route.via` *via {road}*, `watch.route.choice` *Route {n} of {total}*, `watch.home.collections` *Collections*, `watch.guidance.shareArrival` *Share arrival*, `watch.guidance.sharingArrival` *Sharing arrival with {names}*, `watch.guidance.arrivalQueued` *Sends when your phone is back*; what friends read: `friends.arrival.onTheWay` *{name} is on the way, arriving at {time}* and `friends.arrival.arrived` *{name} has arrived*. Reuse 10's place keys wherever they already exist.

### Server (31o)

- `GET /places/details` accepts `fields=watch` (the subset above). Swagger documents it. **Built (2026-12-12):** `lib/place/watch-fields.ts` answers the same `Place` shape with the name, type, icon, the geometry's centre only, address, phone, opening hours, rating, time zone and the caller's bookmark; photos, reviews, amenities, tags, widgets, related places and other contacts are left out. An unknown field set is a 422. The native test server trims recorded and upstream places the same way.
- `POST /directions/` has no `alternatives` field: its `trips` already carry the planner's options for the selected mode, and the watch reads up to 3 of them. Measured on the recorded Charlotte plans, a whole response gzips to 6 KB (walk), 16 KB (transit) and 19 KB (drive or ride), inside the 30 KB budget, so no `fields=summary` was added.

### Acceptance (31o)

1. A café from search shows open hours, call and directions; *Call* dials on a cellular watch.
2. A drive with two alternatives shows three routes, scrolled with the Crown; Start uses the chosen one.
3. A shared collection appears under Collections, its places on the map.
4. *Hey Siri, directions home with Parchment* on the watch opens the route overview.

## Map rendering

**Decision (31i, revised 2026-12-20): Wear OS draws our MapLibre engine in `watch-mono` under the Extreme budget, with overlays as its own layers. The Apple Watch has no map (*Apple Watch: no map*).** v1 had no live map: the phone drew static snapshots with the fork's snapshotter and sent them as images (*Snapshots*, retired by 31i). The table below is v1's analysis; 31i's *How the map is drawn* has the measured Wear OS case.

### Feasibility

| | watchOS | Wear OS |
|---|---|---|
| **Our MapLibre Native fork, live** | **Not possible.** MapLibre Native renders through Metal (or OpenGL ES). The watchOS SDK ships no public Metal surface (`CAMetalLayer` is unavailable on watchOS, and `Metal.framework` isn't declared in the SDK) and no OpenGL ES. The fork builds `ios`, `ios-simulator` and `maccatalyst` slices only; upstream MapLibre closed watchOS support as won't-fix. Apple Watch being arm64 (Series 9 and later) doesn't change this: the missing piece is a GPU surface, not the architecture. Loading Metal at runtime past the SDK has passed review for a few apps but breaks guideline 2.5.1 (public APIs only); not a basis for a shipping feature | **Possible, not worth it in v1; drawn since 2026-12-20 (31i).** Wear OS has OpenGL ES 3 and the fork's Android AAR runs on it in principle. Costs: the fork would need an `armeabi-v7a` build beside `arm64-v8a` (many watches still run 32-bit userspace; Play requires both for native code since 15 Sep 2026), ~15 MB of native libraries, tile downloads over the watch's link, and a GPU surface that a 300 mAh battery feels in minutes. Google Maps on Wear OS draws a map, but it ships Google's own engine. 31i measured it and chose raster tiles, with a gate to revisit |
| **The platform's map** | SwiftUI `Map` (MapKit, watchOS 10+) draws Apple's basemap with `MapPolyline`, `Marker` and `Annotation`. Works, no network design needed; but it's Apple's cartography, not ours, and offline isn't controllable. *Decisions for the user* 5 | Google's Maps SDK for Wear OS draws Google's basemap and needs a Maps API key and billing. Not ours either; not proposed |
| **Phone-drawn snapshots** | **v1.** `MLNMapSnapshotter` on the phone, as 23i's Around you | **v1.** `MapSnapshotter` on the phone, as 23i's Around you |
| **Server-drawn raster tiles** | Built in 31i, removed 2026-12-20: not our map as the other apps draw it | **31i** |

### Snapshots

*v1 only; retired by 31i and deleted by 31j.*

- **Who draws:** the phone's `WatchSnapshotRenderer`, on demand (`requestSnapshot { kind, key, bounds | centre+zoom, route? }` from the watch) and on its own for guidance (every new step, at most every 30 s).
- **Size:** the watch sends its screen size and scale in its hello message; the phone draws at the screen width × scale (e.g. 396 × 484 px for a 46 mm watch's full screen; 16:10 crops for the overview), round crops for round Wear OS screens, PNG, ≤ 120 KB (quantize to 8-bit palette if needed).
- **Style:** the user's basemap with labels scaled up one step (a watch is read at arm's length), the route line in the accent (14e's route style), the destination pin, the position dot. No canvases, friends layers, offline outlines or tools; friend snapshots add that one friend's avatar pin. Light and dark per the watch's appearance (watchOS is always dark: draw dark; Wear OS: dark).
- **Credit:** the short credit line from 23i (`MapAttribution.short` / the Android equivalent) in the bottom corner, inside the round crop's safe area.
- **Cache on the watch:** last 20 images by key, LRU, wiped on sign-out.

## Data

### What the watch calls directly (its own session)

| Call | Used by | Notes |
|---|---|---|
| `POST /directions/estimates` | 31b list times | One call for up to 10 destinations, one mode each |
| `POST /directions/` | 31b overview | One mode, no alternatives |
| `GET /transit/departures?lat&lng&radius=400&n=12&windowMinutes=90` | 31d, 31g | As `NearbyDeparturesService` (ParchmentKit) calls it; server caches 30 s |
| `GET /transit/alerts` | 31d alert glyphs | Daily for saved lines, on open for nearby |
| `GET /search?autocomplete=true`, `POST /search/category` | 31e | With location bias |
| `GET /library/bookmarks/frequents`, `GET /library/bookmarks` | 31a/31b without the phone | Plaintext rows only; encrypted collections need the phone |
| `GET /places/widgets/transit` | 31d line page | The stop page's board, with line colours, as 23d's widget uses |
| `POST /auth/device-codes*` | 31a | New |
| `DELETE /auth/sessions` (01's sign-out) | 31a | Watch sign-out: ends the calling (watch) session only |
| `GET /tiles/raster/manifest`, `GET /tiles/raster/…` | 31i | New |
| `POST /auth/verify`, `POST /auth/sessions` | 31j | 01's email code, with the bearer transport |
| `POST /devices`, `PUT /devices/current/push-tokens` | 31j | Push tokens only |
| `GET /users/me/preferences`, `GET /library/trips` | 31j | Settings, Leave by's trips |
| `POST /directions/` with `fields=guidance`, `elevation`, `alternatives` | 31k, 31n, 31o | Reroutes from the watch |
| `POST /tiles/raster/packs`, `GET …/packs/:id`, `GET …/packs/:id/file` | 31l | New |
| `PUT /auth/sessions/current/key-scope`, `GET /location/e2ee/friends`, `GET /library/collections/:id/encrypted-points`, `GET /users/me/blobs/recent-places` | 31m | With the phone's read keys |
| `GET /places/details?fields=watch` | 31o | |

### What the phone sends (the phone link)

`WatchContext` (*31a*), `WatchGuidanceState` (*31c*), snapshots and avatars, plus `upcomingTrips` (23i's upcoming saved trips: name, destination, plan summary) for Leave by.

### Commands the watch sends to the phone

`requestSession`, `startGuidance { destination, mode, planId? }`, `endGuidance`, `setMuted { muted }`, `addRecent { … }`, `addMarkedLocation { … }` (31n), `watchActive { active }`, `refreshContext`, and in both directions `handoff { … }` and `ownership { … }` (31k). Each replies `{ ok }` or `{ error: needsPhone | signedOut | failed }`. `requestSnapshot` is removed by 31j.

### New server work

| Endpoint | Purpose | Swagger |
|---|---|---|
| `POST /auth/sessions/companion` | Phone signs its watch in | As *Watch sessions* |
| `POST /auth/device-codes`, `POST /auth/device-codes/token`, `GET /auth/device-codes/:userCode`, `POST /auth/device-codes/:userCode/approve`, `…/deny` | Code sign-in | As *Device codes* |
| `sessions.parent_session_id` (migration) | Cascade sign-out | Sessions list response gains `platform` (`watchos` / `wearos`) so 11 can show a watch glyph |

v1 needed no new data endpoints. If the directions plan response is too large for a watch (measure: target ≤ 30 KB gzipped for a 5 km walk), add a `fields=summary,steps` option to the plan endpoint rather than a watch-only endpoint.

**v2 (31i–31o):**

| Work | Phase | Swagger |
|---|---|---|
| **`parchment-render`**: a new internal service built from the fork's `platform/node` on Linux (EGL, Mesa `llvmpipe`), its Docker image and compose entries (dev and prod), a disk cache, a pre-render job per version | 31i | Internal, not in the public API |
| `GET /tiles/raster/manifest`, `GET /tiles/raster/:version/:variant/:scale/:z/:x/:y.webp` | 31i | Tag `Tiles`, as 31i |
| The `watch` profile in `export-map-styles.ts` (`watch-*`, later `outdoors-*` variants) and the data epoch in the version | 31i, 31n | — |
| `POST /auth/sessions` bearer transport and watch fields | 31j | Header and body documented |
| `POST /devices` watch values; primary and location refused for watches; `sessionRevoked` push | 31j | Documented on each |
| `POST /tiles/raster/packs`, `GET …/:packId`, `GET …/:packId/file` | 31l | Tag `Tiles`, with limits |
| `PUT /auth/sessions/current/key-scope`, `keyScope` on `GET /auth/sessions` | 31m | Documented |
| Contours (Barrelman: `gdal_contour` over the DEM, served by Martin), trail relations and trailheads in the import | 31n | Barrelman's own docs |
| `elevation: true` on `POST /directions/`, a `trails` search category | 31n | Documented |
| `fields=watch` on `GET /places/details` | 31o | Documented |

## Budgets

### Battery

| Activity | Budget |
|---|---|
| App open, idle on home | No location, no network after the first load; departures refresh only on their own screen |
| Nearby departures on screen | One location fix on open; one request per 30 s while visible |
| Guidance mirrored | No location and no GPS on the watch. Receive-only: ≤ 1 state a second while the watch app is in front, ≤ 1 a minute (or on cue) otherwise; the phone decides by `watchActive` |
| Haptics | ≤ 2 cues per maneuver |
| Complications / tiles / widgets | ≤ 4 network refreshes an hour in total; countdowns by the system's timer text |
| Background | Nothing runs between uses except the WorkManager job (Wear OS, only with a tile or complication active) and WidgetKit timelines (watchOS) |
| Target | An hour of mirrored guidance with the screen raising at each turn costs ≤ 8 % of the watch battery (Series 10 46 mm, Pixel Watch 3 45 mm) |
| Map on screen (31i) | GPS and heading only while visible with the wrist raised; ≤ 3 % for 10 minutes of browsing |
| Guidance on the watch (31k) | An hour: walking ≤ 15 %, cycling and driving ≤ 20 %, transit ≤ 10 % |
| Pack downloads (31l) | On the charger and on Wi-Fi by default |

### Data on cellular

| Activity | Budget |
|---|---|
| A minute of map browsing | ≤ 1.5 MB |
| Opening home with times | ≤ 60 KB |
| An hour of standalone guidance on foot | ≤ 100 KB plus the route corridor (≤ 8 MB, once) |
| Nearby departures on screen | ≤ 10 KB a refresh |
| Glances | ≤ 200 KB a day |
| Tile packs | None unless the user allows cellular (decision 9) |

### Performance

- Cold launch to a usable home list: ≤ 1.5 s on watchOS (Series 9), ≤ 2 s on Wear OS (Pixel Watch 2). The list renders from the stored context before any request.
- Every scroll at 60 fps; no image decoding on the main thread; snapshots decoded once and cached.
- Watch app size: ≤ 15 MB (watchOS), ≤ 12 MB (Wear OS APK per ABI) before the map engine. Wear OS's MapLibre adds 16.6 MB (arm64) / 12.0 MB (armeabi-v7a) installed and about 6 MB to the download (2026-12-20), accepted for the real map. No on-device ML.
- The map: 31i's *Targets* (60 fps, input in the same frame, tile latencies).
- Requests: each ≤ 30 KB gzipped; a 10 s timeout (shorter than the phone's 15 s: the user is waiting with a raised wrist) with one retry.

## Accessibility

- **VoiceOver / TalkBack:** every row reads as one element in this order: name, time, detail (*Home, 12 minutes by bike*). Line bullets read the line name and mode (*Blue Line train*), countdowns read in full (*in 4 minutes*). Icon-only buttons have the labels named in each section. The guidance card reads as one element, *In 300 meters, turn left onto Main Street*, and announces a new maneuver (`AccessibilityNotification.Announcement` / `LiveRegion.Polite`) only when the maneuver changes, not on distance ticks.
- **Large text:** watchOS Dynamic Type up to the accessibility sizes (AX3); Wear OS font scale up to 2.0 (Wear OS's largest). Rows wrap to two lines then truncate; the guidance distance keeps its size with the road line dropping first. No fixed-height rows.
- **Reduce Motion:** no page slide animations beyond the system's; the stock placeholder without its animation; countdown digits don't animate.
- **Haptics are additive:** every haptic cue has the same information on screen; users who disable haptics lose nothing visible.
- **Contrast:** bullets with low contrast against the background get a hairline outline, as 23i's tinted mode does. Increase Contrast (watchOS) raises secondary text to primary.
- **Touch:** the stock components' own target sizes; nothing shrinks them. The mode picker's buttons meet it on the 40 mm / small round sizes by dropping to three visible modes and a *More* button.
- **Crown and rotary:** every scrolling screen scrolls with the Digital Crown / rotary input; the guidance pages turn with it.

## Strings

New keys under `watch.*` in `web/src/lib/i18n/en-US.json` and `es-ES.json` (Spanish written by the build agent). Reuse an existing key whenever it already says the same thing (the build agent greps first; the keys named in each section above are reused).

| Key | English |
|---|---|
| `watch.signIn.title` | Sign in to see your places and directions |
| `watch.signIn.onPhone` | Sign in on your phone |
| `watch.signIn.useCode` | Use a code |
| `watch.signIn.codeHint` | Go to map.parchment.app/link and enter this code |
| `watch.signIn.finishOnPhone` | Finish on your phone |
| `watch.signIn.fromPhone` | Signing in as {handle} |
| `watch.signIn.expired` | This code has expired |
| `watch.signIn.denied` | Sign-in was declined |
| `watch.signIn.newCode` | Get a new code |
| `watch.link.title` | Sign in on a watch |
| `watch.link.codeLabel` | Code from your watch |
| `watch.link.confirm` | Sign in to Parchment on your {device}? |
| `watch.link.done` | Your watch is signed in |
| `watch.link.invalid` | That code didn't work. Check it and try again |
| `watch.companion.needed` | Open Parchment on your phone to see your places |
| `watch.companion.update` | Update Parchment on your phone |
| `watch.home.saved` | Saved places |
| `watch.home.noPlaces` | Save places on your phone to see them here |
| `watch.account.signedInAs` | Signed in as {handle} |
| `watch.route.steps` | Steps |
| `watch.route.start` | Start |
| `watch.route.startOnPhone` | Start on your phone |
| `watch.guidance.phoneAway` | Phone out of reach |
| `watch.guidance.needsPhone` | Open Parchment on your phone to start |
| `watch.departure.countDown` | Count down |
| `watch.leaveBy.notify` | Leave now for {place} · {plan} |
| `watch.offline.times` | Times need a connection |
| `watch.offline.search` | Search needs a connection |
| `watch.settings.haptics` | Tap my wrist before turns |
| `watch.settings.leaveBy` | Remind me when to leave |
| `watch.sessions.appleWatch` | Apple Watch |
| `watch.sessions.wearOs` | Wear OS watch |
| `watch.store.name` | Parchment |

31i–31o list their new keys in each phase's *Copy keys*; the same rules apply (grep first, English and Spanish, sentence case, no trailing periods). `watch.route.startOnPhone` is deleted by 31k, `watch.companion.needed` stays only for decision 8 (a).

**`scripts/export-native-strings.ts`** learns two outputs: the watchOS app's `Localizable.xcstrings` (under `ios/ParchmentWatch/`) and the Wear module's `res/values*/strings.xml` (`android/wear/`). Today the script exports every key in the web base locale to `ios/Parchment/Localizable.xcstrings` and `android/app/src/main/res/values{,-es}/strings.xml`, with no allowlist. The watch gets the same full catalogue, as follows:

- **iOS:** the script's iOS output is also written to `ios/ParchmentWatch/Localizable.xcstrings`. Alternatively, the watch target lists the app's catalogue as a resource in `project.yml`, which saves a second file; the builder decides. Either way the watch's pre-build step runs `ios/scripts/export-strings.sh`.
- **Android:** the string resources move to `:core` along with the shared code. The Gradle `exportNativeStrings` task writes there, and `:app` and `:wear` both get them.
- **Size:** about 4,300 keys in 2 languages is a few hundred KB. That's acceptable on both watches. A per-target filter isn't worth its upkeep.

## Testing

### Simulators and emulators

- **watchOS:** an iPhone 17 Pro simulator paired with an Apple Watch Series 11 (46 mm) simulator (`xcrun simctl pair <watch> <phone>`), plus Apple Watch SE 3 (40 mm) and Ultra 3 (49 mm) for sizes. WatchConnectivity works between paired simulators; check `isReachable` toggling by suspending the phone app.
- **Wear OS:** a Pixel 9 API 36 phone emulator with the Wear OS companion app, paired to a Wear OS 5 (API 34) Large Round emulator and a Wear OS 7 emulator (the Android Studio pairing assistant, or `adb -d forward tcp:5601 tcp:5601`); a Small Round and a Square image for sizes. Data Layer works between paired emulators.
- **Watch-only:** the watch simulator/emulator unpaired, on the host network, with the code flow against a local server.

### Fixtures

- `-watch-fixture <name>` launch argument on the phone app (iOS) and `--es watch-fixture <name>` (Android) makes `WatchLinkService` send a fixed context, guidance states, and snapshots, so the watch can be shot without a session. Names: `home` (Grand Central, same places, friends and plans as 23i's `PlatformFixture`), `guidance-drive`, `guidance-walk`, `guidance-transit-<stage>`, `signed-out`, `watch-only`, `stale`.
- The watch apps accept `-watch-fixture` / `--es watch-fixture` too, loading the same JSON directly, for screenshots without a paired phone.
- **v2 fixtures:** `map-<city>` (a camera and a cached tile set, served from the bundle so the map shoots with no server), `guidance-standalone-<mode>` (a GPX replayed into the watch's location), `offline-area`, `outdoors`, `backtrack`. The renderer has a fixture style and a 3 × 3 tile golden set at z15 compared within 1 % per pixel.
- **v2 unit tests:** `TilePyramid` (cover, fallback parents and children, priority order, cancellation), `PMTilesReader`, the camera maths (Crown and rotary to zoom, decay), `WatchGuidanceSession` against the phone's guidance fixtures, the hand-off state machine, the 31m bundle (no seed, no signing key), and the server's raster and pack controllers.
- **Unit tests:** `WatchContextBuilder` (size limit, trimming order, no key material), `WatchGuidanceState` building and cue dedup, the haptic pattern table, the device-code client's polling and back-off, Leave by and Nearby on the watch (already tested in the shared modules), server tests for the companion session cascade and every device-code state.

### Screenshots

Same names on both platforms, light (Wear OS only) and dark, at the default and largest text sizes:

`31i-map-follow`, `31i-map-panned`, `31i-map-loading` (parents scaled while children load), `31i-map-pin`, `31i-map-always-on`, `31i-preview-route`, `31j-sign-in-email`, `31j-home-standalone`, `31k-turn-on-watch`, `31k-took-over`, `31k-back-to-route`, `31k-voice`, `31l-offline-list`, `31l-map-offline-edge`, `31m-keys-switch` (if b), `31n-outdoors`, `31n-profile`, `31n-marked`, `31n-backtrack`, `31o-place`, `31o-route-choices`, `31o-collections`, `31a-signed-out`, `31a-code`, `31a-signing-in`, `31a-home`, `31a-home-empty`, `31a-watch-only`, `31b-saved`, `31b-route-overview-walk`, `31b-route-overview-transit`, `31b-steps`, `31b-start-on-phone`, `31c-turn`, `31c-turn-then`, `31c-trip`, `31c-map`, `31c-transit-waiting`, `31c-transit-riding`, `31c-get-off`, `31c-arrived`, `31c-phone-away`, `31c-always-on`, `31d-nearby`, `31d-line`, `31d-empty`, `31e-input`, `31e-results`, `31f-friends`, `31f-friend`, `31g-complications` (each family on a face), `31g-smart-stack`, `31g-tile-places`, `31g-tile-departures`, `31g-widget-small`, `31g-widget-large`, `31h-live-activity`, `31h-ongoing`, `31h-status-chip`.

### Acceptance (all)

Each phase's list above, plus:

1. Native components: a review of each screen's code finds only the components in *Native components (hard rule)*, no custom metrics, and custom drawing only at E1–E6.
2. Design pass: every screenshot compared with Apple Maps on Apple Watch and Google Maps on Wear OS; spacing measured at 40 mm / small round; no text clipped at the largest size.
3. VoiceOver and TalkBack walk every screen with no unlabelled element.
4. A 30-minute guided walk on real hardware (when available) with the phone in a pocket: every turn taps the wrist, no duplicate cues, battery within budget.

## iOS as built (31a–31i)

**Status:** 31a–31c built on `feature/watchos-app`; 31d–31h and the 31a–c leftovers on `feature/watchos-31d-h` (2026-12-11). 31i built on `feature/watchos-31i-map` against local test tiles (*31i* below), merged with 31d–31h on `t3/integrate-watchos-map`.

- **Targets.** `ParchmentWatch` (`app.parchment.watchkitapp`, watchOS 26, `WKRunsIndependentlyOfCompanionApp`) embedded in the iOS app, and `ParchmentWatchWidgets` (`app.parchment.watchkitapp.widgets`) holding only a placeholder *Directions home* complication until 31g. `ParchmentKit` isn't given a second destination: a separate `ParchmentKitWatch` target compiles the same sources for watchOS (module `ParchmentKit`), so the iOS framework's settings stay untouched. UIKit-only code in the kit is behind `os(watchOS)` (`AppInfo`, `TypeScale`, `Color(light:dark:)`, the Live Activity conformances). Watch simulator slices are arm64 only.
- **Strings.** The watch lists the app's `Localizable.xcstrings` as a resource rather than getting a second file. Two keys beyond the table: `watch.signIn.phoneNotification` (the phone's notification when a signed-out phone is asked) and `watch.guidance.then` (*Then {road}*).
- **Phone link.** `WatchLinkService` builds `WatchContext` from the 23w `PlatformSnapshot` (hooked into `PlatformSnapshotService`), mirrors guidance from `GuidanceStore.publish` and takes cues from `GuidanceVoiceController.say` (`WatchCues`). Messages are one envelope, `WatchMessage` (kind plus a JSON payload). The context has no `lastModes` map: it carries 23i's `TripMemory` and the watch asks it. Friends and avatars are in the model but empty until 31f.
- **Sign-in.** The phone signs the watch in once per account and server after its first hello; *Sign in on your phone* sends `requestSession`; *Use a code* polls with RFC 8628 back-off. Server calls follow this spec's shapes and are covered by stubs only, as the endpoints are being built on `feature/watch-server-auth`.
- **Start.** `CarPlanner.plan` gained a mode and an origin; the phone refuses (`needsPhone`) without precise location, and without Always unless it's in front.
- **Components.** Two additions to the allowed list: `ScrollView` with a `VStack` for the signed-out and code screens (a `List` would put the glass buttons on platters), and `NavigationLink` for list rows. The mode picker is a row of four `.glass` / `.glassProminent` icon buttons at the top of the list; Start is the `.bottomBar` item. The duration comes before the mode picker so it shows in the first glance.
- **Estimates.** `POST /directions/estimates` takes one origin and destination per call, so the watch makes one call per place (frequents plus the first 6 favourites) rather than one call for all.
- **31d · Transit.** `NearbyView` lists the two nearest stations (header: name and *4 min walk*, `watch.nearby.walk`), a row per line and direction with the bullet beside the headsign and the next two runs, live ones in the accent with the live glyph, then *Saved stops* (`watch.nearby.savedStops`). Rows put the bullet on the headsign's line rather than in a `Label` icon: rail bullets carry whole names (*New Haven*) that the icon slot can't hold. `NearbyDeparturesService` gained a `runs` count; the watch asks for 5, shows 2 per row and all 5 on the line's page, each a *Count down* button (`watch.departure.countDown`, then `watch.departure.counting`) that schedules a time-sensitive notification 2 minutes before and adds the run to the Nearby complication. The line's alert headers are fetched on its page. Refresh every 30 s only while the app is active; offline, the last board shows with *Updated 5m ago*. Leave by (`LeaveByStore`) ranks the frequents and the context's `upcomingTrips` with 23i's `LeaveByPrediction`, plans with `LeavePlanService`, feeds the home rows (*Leave in 6 min*, in whole minutes) and the complications, and schedules the reminder when the phone's *Remind me when to leave* is on.
- **31e · Search.** Home's toolbar button opens `SearchView`: a `TextFieldLink` (the system input sheet with dictation, Scribble and the keyboard; watchOS can't open the sheet without a tap, so it's the first row), the context's recents and the four quick categories (Restaurants, Coffee, Gas, Groceries from 12b's common categories). `WatchSearchService` calls `GET /search?autocomplete=true` and `POST /search/category` (a 0.03° box around the user, nearest first), 8 results with *0.2 mi · Coffee*. Searches and opened results go to the phone as `addRecent` and into 13d's recents there.
- **31f · Friends.** The phone builds friends from `FriendLocationsStore`'s decrypted positions, taking each one's place name (only within 300 m of where it was named) and picture from the 23i widget feed; pictures cross once each as files (`WatchImage`, key `avatar-<handle>`). Updates are coalesced to every 30 s while the watch app is in front and every 5 min otherwise. The list and the friend page use 23i's order and line (`FriendsNearby.line`, now shared with the phone's widget), the page adds battery and Directions.
- **31g · Glances.** `ParchmentWatchWidgets` ships *Leave by* (rectangular, circular gauge of the last hour, inline, corner), *Nearby departures* (rectangular; a running countdown takes its place) and *Directions home* (circular with the travel time, corner), plus a *Directions home* control (`OpenURLIntent`). All read `WatchGlances` from the watch's App Group; Nearby fetches with the watch's session when the board is older than 15 min. Countdowns are one timeline entry a minute (`GlanceTimeline`) with our own *6 min* text, not `Text(timerInterval:)` (m:ss) or `.offset(to:)` (it spells out *minutes*); still no reloads. Relevance uses `WidgetRelevance`: Leave by from an hour before leaving, Nearby within 300 m of a saved stop or a station the app showed. Taps open the app through `WatchDeepLink`; the app registers the `parchment` scheme for the control. The app reloads Nearby at most every 5 min; the phone sends `transferCurrentComplicationUserInfo` when frequents change.
- **31h · Live surfaces.** The watch app lists `GuidanceActivityAttributes` and `DepartureActivityAttributes` in `WKSupportsLiveActivityLaunchAttributeTypes` and opens guidance (or Nearby) from the activity's link or `NSUserActivityTypeLiveActivity`. The phone fires the guidance activity's `AlertConfiguration` for `now` and `arrive` cues, and `getOff` while the phone app is in front (the background get-off already alerts), only when *Tap my wrist before turns* is on and the watch app isn't in front (`WatchGuidanceSync.alertsWrist`).
- **Leftovers cleared.** `WatchSnapshotRenderer` draws route, guidance and friend maps on the phone (dark basemap through the new shared `SnapshotStyle`, route in the accent, pin, position dot or avatar baked in, credit line) and sends them with `transferFile`; the route overview shows its map under the mode picker, guidance gains a third page with the map (redrawn on a new step, at most every 30 s), the friend page shows theirs. The trip page has *Steps*, from the phone's remaining steps (`WatchMessage.steps`, sent when they change). Settings → Navigation has an *Apple Watch* section with *Tap my wrist before turns* and *Remind me when to leave*, stored in `navigation.guidance` (`watchHaptics`, `watchLeaveBy`) so 11b syncs them. Sessions shows a watch session as *Apple Watch · Watch7,5* with the `applewatch` glyph. Shot at AX3 (46 mm) and at 40 and 49 mm.
- **Components.** Two more on the allowed list: `TextFieldLink` (search, the system input sheet as a button) and `LabeledContent` (battery). Exception E1's map page fills the page. The alert glyph on a bullet (E2) is an SF Symbol overlay.
- **Debug.** `-watch-text ax3` (the watch simulator can't set the text size), `-watch-no-location YES` (it can't be granted location either, so paired runs use the phone's fix), `-watch-link YES` (fixture screens still ask the paired phone for maps) and `-watch-screen complications|complications-small|smart-stack`, a gallery drawing every family from the widget extension's own views (the simulator can't script a watch face).
- **Checked.** 2416 `ParchmentTests` pass, including new suites for the protocol, polyline, nearby, countdown, Leave by, friends, search, deep links, the phone's friend building, guidance sync and alert rules, the synced switches and session names. Every new screen shot at 42 and 46 mm from fixtures, plus AX3 and 40/49 mm. A paired iPhone 17 Pro and 46 mm simulator ran end to end: the phone's fixture session and context signed the watch in and filled home, Leave by planned live against production, and the phone's guidance showed on the watch home. That run found and fixed a crash: WatchConnectivity's reply handlers inherited main-actor isolation. **Not run:** maps drawn end to end (the debug style's tiles and fonts come from the local dev stack, which wasn't running, so the snapshotter failed to connect); Live Activity alerts and the Smart Stack (the simulator can't scroll to it); complications on a real face; the control in Control Center.
- **Not yet:** the phone's native `/link` approval screen (the web page works); the time-sensitive notifications entitlement, so countdown and Leave by reminders arrive as ordinary ones until the capability is added to the App IDs; map labels a step larger for the wrist (the snapshots use the phone's label sizes).

### 31i

**Removed (2026-12-20)** with 31l's packs (*Apple Watch: no map*). Built on `feature/watchos-31i-map` and drawn from `parchment-render`'s PNG tiles; git history keeps it. Gone with it:

- On the watch: `components/map/`, `WatchMapView`, `MapTileStore`, `MapFrameStats`, the map previews on the route overview, place page, friend page and collection, guidance's third page, and the *Map* row on home. `MapLocationService` became `LiveLocationService`, which now serves only the bearing arrows and *Mark location*.
- In `ParchmentKit`: `MapCamera`, `MapMotion` (`MapInertia`, `MapAnimation`, `CrownZoom`), `MapZoomScale`, `TilePyramid`, `TileFetchQueue`, `LRUCache`, `WebMercator`, `RasterTileManifest`, `RasterTileLoader`, `TileDiskCache`, `WatchRoute.path` and `WatchMessage.routeLine` (the phone no longer sends the route's line). `RouteThinning` stays, in `lib/geo/`, for 31k's route hand-off and Backtrack.
- Tests and tools: `WatchMapTests`, `RasterTileManifestCreditsTests`, `WatchMapUITests`, `ios/scripts/watch-test-tiles.py`, `-watch-tile-manifest`, `-watch-frame-stats`, `-watch-map-autopan` and the `map`, `map-place`, `map-route` and `guidance-map` screens.
- On launch, `RetiredMapFiles` deletes what the map left on disk: the packs in Application Support, the cached tiles and manifest, the App Group's area list, and any pack download still queued with the system.

### 31j

- **Sign-in.** The signed-out screen shows *Sign in on your phone* only when the paired phone is reachable and has Parchment (`isReachable` and `isCompanionAppInstalled`); otherwise *Use email* is the `.glassProminent` button, with *Use a code* below. *Use email* (`EmailSignInView`, `EmailSignInStore`) is a `List` with a `TextField` for the address, then one for the code. It sends `POST /auth/verify { email }`, then redeems with `POST /auth/sessions { method: otp, email, token, platform: watchos, model, deviceId }` and `X-Session-Transport: bearer`. A 404 reads *No account uses that email* (`watch.signIn.noAccount`, a key beyond the table) and a 401 *That code didn't work*. The code is 01's 8 digits, not 6. A 401 on any request now asks the phone for a new session only when it is reachable.
- **Data.** `WatchServerSync` fetches `/library/bookmarks`, `/library/bookmarks/frequents`, `/users/me/preferences` (units, language, and `navigation.guidance.watchHaptics` / `watchLeaveBy`) and the handle from `/users/me/identity`, falling back to the session's alias. It runs on open (at most once a minute) and on a 6 h `appRefresh` background task. `WatchContextStore` keeps the server's rows, the phone's last context and the watch's recents, and merges them with `WatchStandalone.merge` in `ParchmentKit/lib/watch/`. The server's frequents, settings and plaintext places win; the phone adds encrypted favourites, friends, its synced recents, trip memory and `upcomingTrips`. Every screen still reads one `WatchContext`, so none had to change shape. Saved stops are the saved places wearing a station icon, as on the phone.
- **Not standalone: Leave by's saved trips.** `/library/trips` rows are sealed end to end, so the watch can't read them without keys. Leave by uses the frequents alone until the phone sends `upcomingTrips` (31m).
- **Phone timeout.** `PhoneLink.send` gives up after 2 s (15 s for `requestSession`, which waits on `POST /auth/sessions/companion`).
- **Recents.** `WatchRecentsStore` holds the last 20 searches and places opened on the watch, encrypted at rest in the App Group. Those not yet sent go to the phone as `addRecent` whenever it becomes reachable. The watch's come first, then the phone's that aren't duplicates (a place within 10 m with the same name, or a search case-insensitively). With no phone list, the header reads *On this watch*.
- **Push sign-out.** The watch registers with `POST /devices` (`watchos`, `watch`) and `PUT /devices/current/push-tokens` (`apns`) only when `ParchmentPush` is on (`PARCHMENT_PUSH`, off until the watch App ID has Push Notifications), and a `sessionRevoked` background push wipes it. `WKBackgroundModes` lists `remote-notification`. The server sends the push to the watch's own topic, `<bundle>.watchkitapp`.
- **Friends and private places away from the phone.** Saved places ends with *Private places show here when your phone is nearby* (`watch.companion.private`, shared with Wear OS) while the phone is away. The friends list shows the last positions the phone sent, with their ages, and *Friends show here when your phone is nearby* (`watch.companion.friends`) whenever the phone isn't reachable. With no friends and no phone, it shows only that line. A home with no data yet shows a spinner instead of *Open Parchment on your phone*.
- **Snapshots deleted.** `WatchSnapshotRenderer`, `requestSnapshot`, `WatchSnapshotRequest`, `WatchScreen` and the hello's screen size are gone, along with their tests. `ImageStore` keeps only friends' pictures, and `WatchImage` carries only a key.
- **Push race.** A new sign-in on the same watch ends its earlier session, and with it comes a `sessionRevoked` push. The watch therefore checks `GET /auth/sessions/current` and wipes only when it answers 204 (or 401); a network error keeps the session.
- **Nearby fix.** `TransitDepartures.departureDate` now reads an ISO instant in `departureTime`, which current feeds send. It used to expect only a GTFS clock time, so Nearby dropped every departure and said *No stops nearby*.
- **Debug.** `-watch-server <url>` sets where a signed-out watch signs in, for the native test server. `-watch-screen email` opens *Use email*. `-watch-typed-email`, `-watch-typed-code` and `-watch-typed-search` are submitted once as if typed, because XCUITest can't open the watch's system input sheet.
- **Checked.** 2472 `ParchmentTests` pass, including the new `WatchStandaloneTests` (places from bookmarks, the merge, recents) and a test of the ISO departure time. `WatchStandaloneUITests` ran on unpaired Series 11 simulators at 42 and 46 mm against this branch's native test server, with no phone at any point: email sign-in, home with travel times and Leave by from the server, search with distances, a walking route, recents *On this watch* after relaunch, and Nearby at Grand Central and in Charlotte. The test server's `/search` now answers `autocomplete=true` in the server's slim shape. Not run: push on a device; an LTE watch; glances over an hour; category search, which is a POST the test server doesn't forward.

### 31k

On `feature/watchos-31k` (2026-12-12).

- **The engine in `ParchmentKit`.** The listed files moved unchanged apart from `public`, with what they reach: `AlongRouteFilter`, `BetterItinerary`, `DeadReckoning`, `Handoff`, `Hazards`, `Lanes`, `Motion`, `Pedometer`, `RampSteps`, `Relocation`, `RideEstimator`, `RouteLine`, `Spring`, `StationGuide`, `StationSteps`, `Vertical`, `WalkSteps`, `GuidanceActivityProgress`, the `sim/` fix synthesiser the engine tests drive, `Geodesy`, `GeoLine`, `JSONValue`, `TravelMode`, `StartHeading`, `StartMotion`, `TripRebooking`, `StationGuidance`, `TransitRun`, the trip types (`TimelineSegment`, `TripOption`) and `WatchCues`. Splits instead of moves, where a file also named phone-only types: `TripResponse` keeps the planner parser in the kit while `tripsResponse` and the leg-end places stay on the phone (`TripsResponse.swift`); `Waypoint`, `PlannedWaypoint` and `TripsResponse` stay in `Waypoint.swift`; `RouteHazard` left `TripLegs`; `SoundMode` and `SpeechPreferences` left `GuidancePreferences`; `GuidanceText` and `GuidanceActivityContent` moved, with the premium overload of `nextRoad` and `TravelMode.adjustLightness` kept as phone extensions, and `TravelModeColors` stays. `LiveProgress` and `TransitSegments` are Android names with no iOS file; `PowerBudget` stays on the phone because on iOS it budgets the map's frames. Memberwise initialisers the phone uses became explicit `public` ones. The engine's suites are in `ParchmentKitTests/`, compiled into `ParchmentTests` and a new watchOS target, `ParchmentKitWatchTests`, hosted by the watch app; the suites that also test phone code (facing, the timeline, lanes and hazards, speech preferences) stay in `ParchmentTests`.
- **`WatchGuidanceSession`** (`stores/guidance/`) runs `GuidanceEngine`, `Announcer`, `GpsCadence` and `GuidanceDisplay` over the leg's `TimelineSegment`s, ticks once a second, reroutes with `Reroute.splice` as the phone does, and publishes 31c's `WatchGuidanceState` through `WatchLocalGuidance` (the phone's `GuidanceActivityContent` and `GuidanceText`), so `GuidanceView` renders it unchanged and only chooses the local state over the mirror. Not in the watch session: joining a route from far away, lanes, hazards, turn-around, free roam, stops added mid-trip, motion samples for dead reckoning, and from the phone's transit guidance the ride estimate, station steps, which run was boarded, missed-ride recovery and earlier plans.
- **Start** always reads *Start* (`guidance.start`). `WatchGuide.guidesHere` sends it to the watch when no phone is in reach or *Guide on* says *This watch* for the mode; the route overview now keeps the planner's whole trip (`WatchRoute.trip`) for that. Location is asked by the system prompt alone.
- **Location.** `GuideLocation`: `UIBackgroundModes` `location` (CoreLocation checks that key, not `WKBackgroundModes`), `allowsBackgroundLocationUpdates` and a `CLBackgroundActivitySession` for the trip. Walking asks for 10 m accuracy, the rest for the best; `.fitness`, `.automotiveNavigation` or `.otherNavigation`. No fixed 5 m filter: as on the phone, fixes come every second and `GpsCadence` widens the interval through the distance filter and `setFixInterval`, because the engine dead-reckons when fixes stop and a 5 m filter on a walker standing still let it coast to the next maneuver.
- **Taps and voice.** Announcements map to 31c's cues with `WatchCues` and play `WKInterfaceDevice.play` in front. **Spike S2 not settled**: the simulator can't say whether a backgrounded location session plays haptics, so with the app in the background `now`, `getOff` and `arrive` post a time-sensitive notification with the spoken line (the documented fallback, `WatchNotifications.cue`). Voice is `AVSpeechSynthesizer` on `.playback` / `.voicePrompt` with `.duckOthers`, saying the phone's standard prompts (`Phrases.text`). The trip page keeps Mute (silent for this trip) and adds a stock `Picker`, *Sound* (`guidance.sound.title`), with the three choices, kept on the watch; until one is picked it is *Voice and taps* with headphones connected, else *Taps only*.
- **Rerouting** is `POST /directions/reroute` from the fix and heading to the end of the segment underway, 10 s timeout and one retry. With both failing, the turn page shows `location.north.fill` turned by the compass toward the nearest point of the route ahead, its distance and *Head back to the route*; the next successful reroute clears it.
- **Hand-off.** iOS carries *Messages* in its `WatchMessage` envelope: new kinds `route` (the `/parchment/route` object, sent with the phone's existing `steps` and in the application context), `handoff` and `ownership`, each payload exactly the spec's JSON (`WatchGuideRoute`, `WatchHandoff`, `WatchOwnership` in `types/watch/`, with `WatchGuideRoutes` building and reading the geometry under 30 KB). `handoff` and `ownership` go by `sendMessage` with a reply in either direction: `WatchReply.ok` is accepted, `.error(.refused)` (a new failure) refused. The phone answers `handoff` by planning afresh from where it is to the route's end (`WatchGuidanceStarter`), and `ownership { owner: watch }` by stopping its own guidance only when it stayed within 50 m for 2 minutes (`WatchGuidancePolicy.phoneYields`). The watch takes over 30 s after the phone goes out of reach while mirroring, if *Continue on this watch* is on for the mode, and claims ownership when it comes back; below 10 % battery it hands the trip to a phone in reach. The phone's banner is the guidance return bar's slot (see *Phone banner* below).
- **Transit stages** (`WatchTransitStages` in `ParchmentKit/lib/watch/`, driven by the session): the shared `TransitProgress.stage` places the watch's own fixes as to the stop, waiting, riding or missed, from the furthest point reached; each stage's event is spoken once with `TransitAnnouncement`, and getting off taps (31c's `getOff`). Turn prompts, off route and rerouting stand back from waiting on. While a ride is waited for or ridden, the session asks `GET /transit/departures` at the boarding stop (waiting) or the alighting stop (riding) every 30 s (`DepartureBoard.refreshMs`) and finds the booked run by its trip, else the one timetabled within 45 s (`DepartureBoard.booked`). A live run moves the ride's times by its delay; with no answer or no live run the timetable stands and the turn page says *Scheduled* (`platform.departure.scheduled`) under the countdown (`WatchGuidanceState.scheduled`). A route handed over from the phone carries no stops, so it guides its walks only. To share this, `DepartureBoard`'s leg, runs, pool and matching, `NearbyDeparture` and `TransitDeparturesService` moved to `ParchmentKit` (the phone's cards stay in an extension on the phone), with `PortolanBullets.boardingPoint`; the phone's banner wording for a stage is `GuidanceActivityContent.addTransit`, used by both.
- **Turn page.** Standard watchOS margins (`scenePadding(.horizontal)`), the road wraps to two lines, and the progress bar is the stock `ProgressView` tinted white, animated from the published value; on the accent tint the default tint left the fill invisible.
- **Phone banner.** *Guiding on your watch* on `.glassEffect(.regular)` in a rounded rectangle, the applewatch symbol in the tint, *Continue here* as the one `.glassProminent` button and the system close button (`Button(role: .close)`); closing it or swiping it up puts it away until the watch next starts guiding. Ending the trip from the phone is in its context menu (*Ends on both*).
- **Checked (transit and polish).** 2500 `ParchmentTests` and 202 `ParchmentKitWatchTests` pass, 5 new for the stages (walk, wait, ride and get-off from fixes; a live run moving the wait; the timetable marked with no answer; no stages on a handed-over route; the booked run's matching). Unpaired Series 11 simulators against the native test server with the recorded park-and-ride on the 501 replayed by `simctl location` (drive at 12 m/s, walk to Parkwood Station, the ride at 9 m/s, walk to Work): on 46 mm *Departs in* with the live countdown 2 minutes behind the plan, polls every 30 s at the boarding stop then at 7th St Station, *Get off at 7th St Station* with the next stop and stops left, *Get off at the next stop*, *Get off now*, the walk and arrival; on 42 mm the server stopped at the stop and the countdown went back to the timetable, marked *Scheduled*. A walk on 42 mm for the turn page. The iPhone still guides a walk on its own (`GuidanceWalkTests`), and an iPhone 17 Pro paired with the 42 mm watch shows the new banner when Start on the watch claims the trip. **Not run:** the get-off tap felt; the banner's close button, swipe and *Continue here* tapped; a road long enough to wrap on the turn page (the fixtures' roads fit one line).
- **Settings.** *Guide on* opens from the account page: per mode, a `Picker` (*This watch*, *My phone*) and a *Continue on this watch* `Toggle` (not for transit), kept on the watch.
- **Battery.** Below 20 % the sound drops to taps, walking fixes to one every 4 s at least, and the trip page says *Saving battery: taps only*.
- **Debug.** `WatchGuidanceUITests` signs in by email against the test server, starts a walk to Work and then takes commands from files (`WATCH_CONTROL`: shot, tap, crown, wait) while the host replays a walk with `simctl location`.
- **Checked.** 2495 `ParchmentTests` pass after the move and the merge with `feature/native-apps`, the engine's off-route test for fixes leaving faster than the reach check among them; 197 shared tests pass in `ParchmentKitWatchTests` on watchOS, 13 of them new for 31k (route geometry round trip and its 30 KB cap, Wear's JSON decoding, the exact `handoff` and `ownership` fields, voice, battery, *Guide on* defaults, take-over and yield timing, back-to-route, the card worded as the banner). Unpaired Series 11 simulators at 42 and 46 mm against the native test server, with the recorded NoDa-to-uptown walk replayed by `simctl location` at 3 m/s: Start guides on the watch, the turn page follows the walk through its turns, walking 150 m off the route reroutes by `/directions/reroute` within about 10 s, a stalled server shows *Rerouting…* and then *Head back to the route* with the arrow, and the server's return reroutes again; the sound picker and *Guide on*. The phone still guides a walk on its own after the move (`GuidanceWalkTests`). An iPhone 17 Pro paired with a 46 mm watch: Start on the watch claimed ownership and the phone showed *Guiding on your watch*. **Not run:** taps or voice heard, in front or with the wrist down (S2); *Continue here*, the take-over after 30 s and the phone's yield, end to end; arrival at the end of a whole walk; low battery on a device; battery over a real walk.

### Guidance complete (2026-12-20)

On `t3/watch-guidance-complete`, after the map's removal. An audit of the watch's guidance against the iPhone's (14e, 14g), then every gap that fits a watch with no map.

| Feature | iPhone | Watch before | Watch after |
|---|---|---|---|
| GPS and wrist down | Background location | `GuideLocation` with a `CLBackgroundActivitySession` | Unchanged; checked with the app in the background mid-trip |
| Off route and rerouting | `POST /directions/reroute` | Built (31k) | Unchanged; rerouted 7 to 18 s after leaving the route |
| No connection | Keeps the route | *Head back to the route* with its arrow | Unchanged |
| Arrival | Once | Announced twice, by the announcer and by the arrival check | Once |
| Multi-stop | Leg after leg | One destination | Phone only, see below |
| Glyph, distance, road, *Then*, roundabout exit | Banner | Built | Unchanged |
| Lane guidance | Planner's lanes and the arrows painted on the road | None | The planner's lanes on the watch's own trips, the phone's lanes when mirroring |
| Turn taps | Watch taps from the phone (31c) | Raised wrist only; wrist down went to a notification a frontmost app never shows, with no sound, so no tap | `WKHaptic` while frontmost, raised or lowered; in the background a time-sensitive notification with sound for turns, getting off and arrival |
| Voice | Spoken prompts | Built; other audio stayed ducked for the whole trip; system voice language | Ducks only while speaking; the app's language |
| Mute, sound choice | Yes | Built | Unchanged |
| ETA, time and distance left | Yes | Built | Unchanged |
| Transit stages | 14g | Built (31k) | Unchanged |
| Walking and cycling | Yes | Built | Unchanged |
| Steps | Yes | Built | Unchanged |
| Hand-off and mirroring | 31c, 31k | Built | Unchanged; mirrored states carry lanes |
| Always On | n/a | Progress bar hidden | Unchanged |
| Smart Stack | Live Activity | The phone's Live Activity only | A *Next turn* widget while the watch guides on its own |
| Ending | Yes | Built; turn notifications stayed in Notification Center | Cleared when the trip ends; each one replaces the last |
| Notification permission | n/a | Asked at the first background turn, mid-walk | Asked when the trip starts |
| Restore after a relaunch | Offers *Resume* within 30 min | Trip lost | Resumes where it was within 30 min (*Mixed-mode trips*) |
| Mode changes | Handoff cards and voice | Transit stages only | Handoff cards, taps and voice (*Mixed-mode trips*) |
| Siri, Double Tap, Action Button | Yes | Built (31o) | Unchanged |
| Battery | `PowerBudget` | Built (31k) | Unchanged |

- **Keeping it running.** A background location session (`UIBackgroundModes` `location`, `allowsBackgroundLocationUpdates`, `CLBackgroundActivitySession`), not a workout session or `WKExtendedRuntimeSession`. A workout would log a fitness activity the user didn't start, and App Review rejects workouts used for something else. Extended runtime sessions only come in self care, mindfulness, physical therapy and smart alarm types, and none of them fits navigation. A location session keeps the app frontmost, so raising the wrist returns to it.
- **Taps** (`WatchCueDelivery` in `ParchmentKit`). Active or inactive (frontmost with the wrist down), the app plays 31c's `WKHaptic` itself. In the background, `now`, `getOff` and `arrive` post a time-sensitive notification with the default sound, which taps the wrist (silent mode makes it a tap alone); `prepare` stays silent there. Each notification replaces the last, and they are cleared when the trip ends. Notification permission is asked when a trip starts.
- **Voice.** `GuideVoice` releases the audio session when it finishes speaking, so music comes back up between prompts, and speaks in the app's language.
- **Lanes.** `Lane`, `LanePlan` and `LaneArrow` are `Codable`, and `WatchGuidanceState` gains `lanes`: the phone sends its `lanesAhead`, and the watch's own session sends the planner's `lanePlan` for the next step. Both use one rule, `Lanes.showsAhead` (within 500 m, or 30 s at the current speed). `LaneGlyph` and `LaneStrip` moved to `ParchmentKit`. The turn page draws the strip at 22 pt per lane under the road, which drops to one line. Lanes read from the arrows painted on the road stay phone-only, because they come from the map's tiles.
- **Smart Stack** (`GuidanceComplication`, `app.parchment.watch.guidance`, rectangular and circular). watchOS has no ActivityKit, so the watch can't start a Live Activity of its own. Instead the session writes its state, without the cue, to `WatchGlances.guidance`. It reloads the widget at once for a new turn, road, status or transit stage, and at most every 10 s for a distance that only counted down (`WatchGuidanceGlance`). WidgetKit doesn't count reloads from an app using location against the budget. Relevance runs from now until 10 minutes past the arrival time. A tap opens guidance. Copy keys: `watch.widget.guidance.title` *Next turn*, `.description`, `.idle` *No trip right now*.
- **Multi-stop stays on the phone.** Adding stops needs the planner's stop editor, which the watch doesn't have. A trip the phone hands over carries only the leg underway (*Hand-off*), so the watch arrives at that stop, and the phone carries on with the next leg once it's back in reach.
- **Debug.** `-watch-replay <m/s>` walks the route being guided and follows each reroute from where it starts; `-watch-replay-detour <m>` leaves the first route at right angles at that distance. The location session still runs, so the app keeps going in the background, but its fixes are dropped. `WatchGuidanceUITests.testReplaysATrip` launches with `WATCH_ARGS` and takes `notify`, `home` and `activate` commands.
- **Checked** on a watchOS 26.2 Series 11 46 mm simulator, with Xcode 27.1, against the native test server `--offline`, signed in by email with no phone:
  - A walk to Discovery Place Science: each turn tapped *prepare* then *now*, left turns as `navigationLeftTurn`. Voice spoke every prompt. Leaving the route at 400 m and 600 m said *Rerouting* and rerouted on the first attempt. Arrival tapped `success` once.
  - With the app sent behind watch Settings, guidance kept running. *Prepare* stayed silent, and each turn posted a notification that showed as a banner (*Bear left onto North Tryon Street*).
  - The park-and-ride transit trip, from the drive to Parkwood Station on.
  - 274 `ParchmentKitWatchTests` pass, 12 of them new (lanes on the card and over the link, cue delivery, the Smart Stack's reloads and relevance).
- **Not run:** a tap felt on a device in the background (spike S2 remains open, so the notification is the path); the Smart Stack on a real face (the simulator can't scroll to it); Always On; lanes on a real drive (the test server's plans carry no `lanePlan`, so lanes are covered by tests).

### Mixed-mode trips (2026-12-20)

Trips whose segments change mode, against the phone's trip types (`directions.tripTypes`, `TripType`, now in `ParchmentKit`). The watch plans by mode: its transit button asks the planner for `selectedMode: transit`, which brings back every intermodal trip, and cycling brings bike and scooter share.

| Trip type | Plan on the watch | Hand-off and mirroring | Mode changes in guidance | Reroute | ETA and progress | Smart Stack | Restore |
|---|---|---|---|---|---|---|---|
| Walk, transit, walk (with transfers) | Transit, with its bullets | Mirrored; carries its rides | Transit stages per ride: walk to the stop, wait, board, stops left, get off, the transfer walk, the next ride | Walks only, in walking | Whole trip | Bullet and stage | Yes |
| Transit and a long walk | Transit | As above | As above | As above | Whole trip | As above | Yes |
| Park and ride | Transit, named *Park and ride* | As above | *Park* before the walk to the station, then transit stages | Drive and walks | Whole trip | Parking sign, then bullet | Yes |
| Transit and bike | Transit, named | As above | Turns by bike, then transit stages; riding straight to the stop, the stop's stage takes over from *Lock up your bike*, as on the phone | Bike and walks | Whole trip | Turns, then bullet | Yes |
| Transit and bike share | Transit, named | As above, with docks | *Unlock a bike at {station}*, turns by bike, then transit stages (a dock right at the stop gives way to them) | Bike and walks | Whole trip | Unlock, turns, bullet | Yes |
| Transit and scooter | Transit, named | As above | As bike share (the phone's words) | Scooter and walks | Whole trip | As bike share | Yes |
| Transit and rideshare | Transit, named | As above | Transit stages; the ride itself has no turns, as on the phone | Walks only | Whole trip | Bullet | Yes |
| Walk to the car | Driving | Mirrored | Turns on foot, *Get in your car*, then turns by car; *Park* when a walk follows | Walk and drive | Whole trip | Car, then turns | Yes |
| Bike share, scooter share | Cycling, named | Mirrored | *Unlock a bike*, turns, *Dock the bike* | Bike and walks | Whole trip | Lock, turns, bike | Yes |
| Walking, cycling, driving | Their own button | Mirrored | Turns | In their mode | Whole trip | Turns | Yes |
| Rideshare alone | Not offered (no button; the phone books rides) | Mirrored | No turns, as on the phone | None | Whole trip | Arrival | Yes |

- **Planning.** Up to 3 choices, first to arrive first, as before. A choice whose type isn't plainly the mode asked for names it under the time, from `directions.tripTypes` (*Park and ride*, *Transit and bike share*, *Bike share*), and VoiceOver reads it too (`WatchRoute.typeLabel`).
- **Handoffs.** The watch's session runs the phone's `Handoffs` (due near a segment's end, or after 20 s stopped close to it; settled by moving on), says `Phrases.handoffText`, and taps once (`now`, `handoff:<segment>`). The card shows the handoff's symbol (`HandoffKind.symbol`: `parkingsign`, `lock.fill`, `lock.open.fill`, `bicycle`, `car.fill`), *Park* and *then walk 1 min to Parkwood Station* (`Phrases.handoffParts`). When the next segment is a ride, transit stages own the stop and no handoff shows, as on the phone. `GuidanceActivityContent.addHandoff` writes the same content for the phone's Live Activity (and the Smart Stack through it), the mirrored state and the watch's own *Next turn* widget; `ContentState.handoff` and `WatchGuidanceState.handoff` carry the kind.
- **Hand-over.** `/parchment/route`'s segments gain optional fields: `startTime`, `endTime` (epoch ms), `waitSeconds`, `ownership`, `endLabel`, `line { name, color, textColor, routeType, headsign, direction }`, `transit` (the ride's `trip`, `departureStop`, `arrivalStop`, `stops`, `realTimeData`, `delay`, `routeOptions`) and `shared` (`sharedMobilityDetails`). A trip taken over from the phone therefore keeps its rides and stages, its docks and its *then* times. *Continue on this watch* now has a switch for transit too, off by default. Wear OS should read the same fields.
- **Rerouting** stays in the segment under way, in that segment's mode, and keeps the segments after it (`Reroute.splice`). A transit segment isn't rerouted, which is 14g's rule.
- **Restore.** The session writes `WatchTripSnapshot` (segments, destination, plan id, start, mute and metres along) to Application Support on start, on each reroute and every 50 m, and removes it when the trip ends, arrives or the watch signs out. A launch within 30 minutes of the last write starts the trip again where it was (`GuidanceEngine.relocate`) and opens guidance. The phone offers *Resume* instead, because a phone relaunch is often deliberate; on the watch it's nearly always the system's doing.
- **Test server.** `--plan transfer|park-and-ride|bike-transit|bikeshare-transit|walk-to-car` answers its mode with that mixed plan alone, the recorded park and ride or one made from the recordings (`fixtures/multimodal.ts`).
- **Car apps.** The car now plans drives to the door (`CarTrips.routing`, on `t3/car-only-driving`). The watch's planner sends only `selectedMode`, and the phone's start for the watch passes `carOnly: false`, so both keep planning mixed trips.
- **Checked** on a watchOS 26.2 Series 11 46 mm simulator against the native test server `--offline`, with the app's replay at 12 m/s:
  - *Transfer:* the walk's turns, *Board the 11*, *Get off at Church & 23rd St* (a tap), the transfer walk, *Board the Sprinter* with its stops counting down, *Get off at the next stop*, *Get off at Church St & 6th St* (a tap), the last turn and arrival.
  - *Park and ride:* the drive's turns with *Then Parkwood Station*, the *Park* card (*then walk 1 min to Parkwood Station*, a tap and the spoken line), the walk, *Departs in* for the 501, the ride, getting off at 7th St Station, the walk and arrival.
  - *Restore:* the app killed mid-drive at 600 ft and launched again with no arguments reopened guidance at 450 ft, with no new plan.
  - 283 `ParchmentKitWatchTests` pass, 9 of them new for mixed trips: the *Park* card, a share bike unlocked at its dock and left to transit at the stop, the handoff tap, the card's lines matching the spoken words, a hand-over keeping rides, bikes and times, a route from an older phone, the snapshot's window and progress, and trip-type names.
- **Not run:** bike, bike share and walk-to-car trips in the simulator (covered by tests and the test server's plans); a hand-over of a mixed trip between a paired phone and watch; the Live Activity's handoff on an iPhone.

### 31o

On `feature/watchos-31lo` (2026-12-12), with *Server (31o)* unchanged.

- **Place pages** (`views/place/PlaceView.swift`, `PlaceModel`). A search result, a recent place, a saved place, a collection's place or a map pin (not a friend) opens one; Home and Work on home still open the route overview in one tap. The page shows the row's name at once and fills in from `GET /places/details?fields=watch` (by the place's own `source/id`, else by name and point, else by point for a frequent): the name, *Cafe · 4.5 ★ · 120 ratings*, the opening status in green or red, **Directions** as a `.glassProminent` button with Double Tap, **Hours** with today's spans opening the week from today, **Call** with the number (`openSystemURL` with `tel:`), the address and **Save**. Directions sits under the header rather than in the `.bottomBar`: there it covered the list's last row at full scroll. With no connection the page keeps the name and Directions.
- **Save** lists Home, Work and the collections the user can write to (their own, and shared ones as an editor). It tags or files the bookmark that already holds the place (any provider id in common), else creates one with Cobalt (`POST`/`PUT /library/bookmarks`), then refetches the Library; a stock `.alert` says *Saved* or *Couldn't save*. Private collections aren't offered (31m).
- **Route choices.** `WatchRouteService.routes` keeps up to 3 trips with a segment in the chosen mode (else all of them), first to arrive first, lettered with one bullet-index load (`LeavePlanService.letteredEach`). With more than one they replace the big duration as stock `Button` rows with a checkmark on the chosen one: the time, then *via Madison Ave* or the line bullets, and *Arrive 6:20 AM*. The steps and Start follow the chosen route. VoiceOver reads *Route 2 of 3, 16 min, Blue, Arrive 6:33 AM*.
- **Collections** after Saved places on home, when there's one: `/library/collections`, `…/shared-with-me` and each shared one's page (at most 10) are fetched with the Library and kept in `WatchServerData.collections`, so they open offline. A collection opens as a list of its places.
- **Categories.** The phone's first eight browse shortcuts.
- **Siri** (`intents/WatchShortcuts.swift`): App Shortcuts *Directions home*, *Directions to {saved place}* (an entity over the watch's frequents and saved places) and *Nearby departures*, each opening the app on that screen. **Double Tap**: Start on the route overview, Directions on a place page. The Action Button keeps 31g's *Directions home* control.
- **Moved to `ParchmentKit`:** `PlaceHours` (with its tests), the place value types (`AttributedValue`, `Address`, `OpeningHours`, `OpeningTime`, `PlaceRatings`), and `RouteVia.street` (the car's `viaStreet`, now by mode). New there: `WatchPlaceRef`, `WatchPlaceDetails`, `WatchPlacePage`, `WatchPlaceSave`, `WatchCollection` and `WatchStandalone.collections`.
- **Also:** the 31k riding card's duplicated stop count was already gone at the start of this branch (the extra `stopsLeft` line went in `aa426c55a`); the fixture card shows it once.
- **Not built:** collections the phone alone can open (31m).
- **Checked** on unpaired Series 11 simulators at 42 and 46 mm against the native test server, no phone: Collections on home, the user's three and Maya's shared one with its map, Amélie's from the Coffee category with status, rating, Hours and the week, Call, Save to, three transit routes with the second chosen by a tap, a drive with one route, eight categories, and the recent kept *On this watch*. **Not run:** a call placed, a save sent through (the test server answers writes without storing them), Siri and Double Tap on hardware.

### 31l

**Removed (2026-12-20)** with the map (*31i* above). Gone: `OfflineAreasStore`, `OfflineDownloads`, `RouteCorridor`, *Offline maps* on home, *Save this area*, and the phone's *Save on my watch too* with `WatchContext.offlineAreas`; in `ParchmentKit`, `PMTilesReader`, `OfflinePacks`, `GeoBounds`, `OfflineArea`, `OfflineAreaText`, `OfflineAreaSync`, `OfflineTileSource` and `OfflinePacksTests`. `FormatBytes`, `OfflineAreaName` and `OfflineAreaNamer` stay for the phone's own offline maps. Guidance with no connection still works on a route the watch already has (31k).

### 31n

On `feature/watchos-wearos-31n` (2026-12-12), merged with *Server as built (31n)*.

- **Shared (`ParchmentKit/lib/outdoors/`, mirrored in `:core` `lib/outdoors/`):** `TrailWalk` says a walk is more than half on `path`, `track` or `bridleway`, for Backtrack. `RouteElevation` reads `elevationProfile` beside `trip` (or inside it), interpolates, finds the distance to the highest point ahead, reverses, samples recorded heights to 200 and counts climb past 3 m of noise. `BacktrackPath` keeps a fix every 5 s and 10 m (none worse than 50 m) and expires 24 h after recording stops; `Backtrack` simplifies it (Douglas–Peucker at 5 m), finds bends over 45° measured 15 m either side, and builds one walking segment with a start, a turn per bend and the end, worded with `guidance.voice.maneuvers.*`. `MarkedLocation` and the 50-mark list. `DistanceFormat.elevation` is shared with the phone's OSM rows.
- **Outdoors** (since 2026-12-20, when the map went): a home row opening *Mark location*, *Record my path* / *Stop recording*, *Retrace my path* and the marked locations, newest first, each with its distance and bearing arrow. `AltimeterStore` reads `CMAltimeter`'s absolute altitude while the page is open, for marks (`NSMotionUsageDescription`). Before that, the same actions sat in the map's options.
- **Marked locations.** *Mark location* marks where the watch is (as Apple's *Mark Location*), with the success haptic, and opens its page: date, coordinates, Directions (`.glassProminent`), the distance with `location.north.fill` turned to the bearing (E9), its height, Delete. Kept in Application Support (excluded from backup, complete protection) and sent as `addMarkedLocation` whenever the phone is reachable. The phone (`WatchMarkedLocations`) files them as sealed points in a `user-e2ee` *Marked locations* collection it makes once and remembers; it refuses until the library has loaded, so it never makes a second.
- **Backtrack.** Recording runs its own `GuideLocation` (31k's background session). It starts from Outdoors, or by itself when the watch guides a walk mostly on trails. *Retrace* guides the reversed path with 31k's engine, never asks the server to reroute (off the path it goes straight to *Head back to the route*), never hands to the phone, and names each turn on the turn page. The trip page shows the way back's heights when the fixes had them. Wiped on sign-out.
- **Elevation.** Walking and cycling plans ask for `elevation: true`; the route overview shows *↑ 249 ft ↓ 171 ft* and a Swift Charts `AreaMark` with the highest and lowest heights; the guidance trip page adds a `RuleMark` at your position and *2.5 mi to the top* (*↑ ↓* once past it).
- **Trails** is the ninth search category (`group/trails`, `figure.hiking`): a route reads *8.0 mi · ↑ 459 ft* (length alone when `ascent` is null), a trailhead its type.
- **Debug.** `-watch-mark`, `-watch-backtrack record|retrace|fixture`, `-watch-start`, `-watch-mode`, `-watch-guidance-page`, `-watch-altitude` and the `route-charlotte` and `trails` screens, because after macOS 27.2.1 Xcode 26.2's XCTest can't drive the simulators.
- **Checked** on Series 11 42 and 46 mm simulators against the native test server's real 31n fixtures, by launch arguments: options, Outdoors with elevation, a marked location's page, the walking profile (matching Wear's numbers), the trip page with *to the top*, Trails, and a retrace of a recorded walk with the server stopped (*Turn left* in 500 ft on 46 mm, arrival on 42 mm). 256 `ParchmentKitWatchTests` passed before the OS update (24 new for 31n). **Not run:** `ParchmentTests` and the watch UI tests (the test runner hangs before connecting on every simulator since the OS update); a walk recorded on the simulator (`simctl location` no longer reaches the watch, so Backtrack used a recorded-walk fixture); the barometer; a paired phone receiving `addMarkedLocation`.

## 31m as built

Both platforms, 2026-12-13, on `feature/watch-31m`, with Share arrival (31o).

- **Shared crypto.** Key derivation, the v2 envelope, friend shares (ECIES v2), signing, canonical JSON, handles, Library crypto and `LocationData` moved into `ParchmentKit` and `:core` unchanged apart from visibility. New beside them: `WatchKeyBundle` (`encryptionPrivateKey`, `personalKey`, `metadataKey`, `collectionKeys [{ collectionId, version, key, ownerId }]`, `friendKeys [{ handle, name, signingKey }]` from the phone's pins, `kmVersion`, and never the seed or signing key), `WatchKeys.seal` / `open` (an ephemeral X25519 key per bundle, HKDF `parchment-watch-keys-v1`, the v2 envelope bound to the watch's device id and both public keys, an Ed25519 signature over those and the sealed text's SHA-256; the watch checks it against the published identity, then that the opened encryption key is the published one), `WatchKeyVault` (the link key and bundle; a wipe drops both, so a bundle sealed before it can't open after) and `WatchPrivateData` (friends, private collections, the `recent-places` blob).
- **The link.** The watch announces its link key: in its hello on iOS (sent live whenever the phone comes into reach, as queued transfers can wait for the phone app's next launch), as the `DataItem` `/parchment/linkKey` on Wear OS. The phone seals a bundle to it and sends it as the `keys` message (live when in reach, else queued) / `DataItem` `/parchment/keys`, again after every hello and whenever collections, friends or the identity change, unless the bundle is unchanged. Turning the switch off sends `keysRevoked` / a revoked envelope.
- **Storage.** watchOS Keychain, `kSecAttrAccessibleWhenPasscodeSetThisDeviceOnly` (simulators can't set a passcode, so simulator builds use `WhenUnlockedThisDeviceOnly`); without a passcode the watch announces no link key and gets no keys. Wear OS: the watch's Keystore-sealed store, only while `KeyguardManager.isDeviceSecure`; without a screen lock, Friends says *Set a screen lock to use this* (`watch.keys.noLock`). What the keys open stays in memory.
- **Wipe.** Sign-out on either device and `sessionRevoked` (both go through the watch's wipe), the switch turned off, the phone app removed or the phone unpaired (iOS: `isCompanionAppInstalled` going from true to false, remembered across launches; Wear OS: no paired node with `parchment_phone` where there was one), and a `kmVersion` that no longer matches `GET /users/me/identity`. Except after sign-out, a wipe announces a fresh link key and clears the session's key scope. The watch also ignores a phone context sent before its last wipe: WatchConnectivity replays the last application context at every launch, which put the previous account's friends back after a watch sign-out (a 31a leak this fixes).
- **Use.** Friends: `GET /location/e2ee/friends`, decrypted with the pinned keys, once on open and every 60 s while the Friends screen is open, never in the background. Private collections: each readable one's `encrypted-points`, on open, listed under Collections and added to Saved places. Synced recents: `recent-places`, on open. The *phone nearby* lines show only with neither keys nor a phone.
- **Share arrival.** The trip page (both watches) has **Share arrival**, which opens a friend picker (stock toggles, a lone friend comes chosen); then *Sharing arrival with Maya Chen and Priya Patel*. The watch asks the phone (`shareArrival`), which acknowledges at once and then, through its own location sharing: shares with each chosen friend it wasn't sharing with until 30 minutes past the arrival time, and sends them its location carrying `arrival: { name, at, arrived }`, sent directly rather than waiting on the broadcaster, so it goes even when friends otherwise see the user only on request. Moved by 2 minutes or more, the arrival time goes again. At arrival, friends get `arrived: true` and a share started for the trip is cut to end 10 minutes later. A trip ended early cancels and stops those shares. The phone follows its own guidance's arrival and end too. A friend's page (iOS, Android) shows *{name} is on the way, arriving at 9:14*, or *{name} has arrived* for 10 minutes. **Phone out of reach:** the watch keeps the latest request, sends it when the phone is back, and drops it if stale: *on the way* once its arrival time has passed, *arrived* or *cancelled* after 15 minutes (`WatchArrival.isStale`). A send that fails as the phone comes into reach is retried once.
- **Tests.** `WatchKeysTests` (ParchmentKit, also run on watchOS) and `WatchKeysTest` (`:core`): a bundle sealed on the phone's side opens on the watch's, no seed or signing key in it, a stranger's signature, another watch's device id and a bundle whose keys aren't the published identity's are refused, a wipe drops the keys and the link key so an earlier bundle can't open, `kmVersion` staleness, friends decrypted only with pinned keys, private collections and recents, the merge, `WatchArrival` staleness and following, `arrival` in `LocationData`, the friend's line. Wear OS: `ArrivalRelayTest` and `WatchKeysStoreTest` (which wipes ask for new keys), the merge in `WatchLibraryTest`. Server: the key scope in the controller and DB tests.
- **Checked on iOS** with Xcode 27.1, an iPhone 18 Pro on iOS 27.0 paired to a Series 11 46 mm on watchOS 26.2, against the native test server, which now has a private collection, *Date night*: the phone signed the watch in, sent the bundle (1 collection, 3 friends), the watch recorded `watch-read`, and with the iPhone simulator shut down the watch showed Jonah and Maya decrypted on the watch and *Date night* with its sealed places. Signing out on the watch wiped the keys; signed back in by email with the phone off, friends and *Date night* were gone. Sessions shows *Can read private data*. Share arrival from a walk guided on the watch: the phone sent Maya a location whose decrypted `arrival` read *Discovery Place Science* at the trip's arrival time, and started a share with Priya ending 30 minutes after it.
- **Not run:** arrival and cancel end to end (the watch simulator's location didn't move the trip; covered by tests); on the simulators the phone's acknowledgement to `shareArrival` didn't reach the watch, so the row kept *Sends when your phone is back* though the phone had sent; just after the iPhone simulator shut down the watch still read it as reachable, so the *phone nearby* line didn't show; Wear OS paired with a phone (the Play image has no Wear OS companion app without a Google sign-in), so the Data Layer half is covered by unit tests only; a real passcode or screen lock.

## Platform differences

- **Wrist taps outside the app:** Wear OS plays turn-specific patterns from a background service; watchOS taps through the Live Activity's alert (generic) and plays turn-specific haptics only with the watch app in front, because third-party watch apps can't play haptics from the background.
- **Haptic patterns:** watchOS uses the system's navigation haptics (`.navigationLeftTurn`, `.navigationRightTurn`); Wear OS has no system navigation haptics, so Parchment defines its own (two pulses left, three right).
- **Guidance notification on the watch:** watchOS shows the phone's Live Activity in the Smart Stack; Wear OS posts its own ongoing activity (5–6) or Live Update (7) from the watch, and the phone's notification stops bridging.
- **Departure countdown:** Wear OS uses an ongoing activity with a chronometer; watchOS uses a notification and a complication entry, since a watch can't start a Live Activity.
- **Glances:** watchOS has complications, Smart Stack widgets and a control; Wear OS has complications, two tiles, and Wear Widgets on Wear OS 7.
- **Appearance:** watchOS apps are always dark; Wear OS follows the system theme and dynamic colour.
- **Sign-in:** both offer phone handoff and the code; Wear OS may add Credential Manager later.
- **Map:** Wear OS only. It draws our MapLibre engine in `watch-mono` under the Extreme budget (2026-12-20) and zooms with rotary events (continuous on crowns, half a level per detent on Galaxy bezels), leaving by an edge swipe only. The Apple Watch has none.
- **Guidance in the background (31k):** watchOS keeps a background location session and, if spike S2 shows haptics don't play there, taps through time-sensitive notifications; Wear OS runs a `location` foreground service with its ongoing activity.
- **Voice from the watch:** `AVSpeechSynthesizer` / `TextToSpeech`, both preferring headphones.
- **Offline downloads (31l):** Wear OS only, WorkManager on the charger and unmetered network, with a progress notification.
- **Private data (31m, b):** Keychain items that vanish without a passcode on watchOS; on Wear OS, refused without a secure lock screen.
- **Charts (31n):** Swift Charts on watchOS; exception E8 on Wear OS.
- **Siri (31o):** App Intents on watchOS. Wear OS has no third-party navigation intents for the Assistant or Gemini, so no voice shortcut there.

## Build briefs

Two agents build in parallel, one per platform, from this spec. The briefs are the same apart from the platform lines.

### iOS (watchOS) build agent

> Build spec 31 (`docs/native/features/31-watch.md`) for watchOS, phase by phase (31a with 31b first, then 31c–31h), on a branch off `feature/native-apps` named `feature/31-watch-ios`. Read CLAUDE.md (*UI copy and choices*), `docs/native/parity.md`, and specs 23 (23w, 23b, 23i) and 14h first.
>
> - **Targets:** add `ParchmentWatch` (watchOS 26 app, `WKRunsIndependentlyOfCompanionApp`) and `ParchmentWatchWidgets` to `project.yml`; give `ParchmentKit` a watchOS slice, moving UIKit/MapLibre/ActivityKit uses behind `canImport`. Tell main before touching `project.yml`.
> - **Phone half:** `ios/Parchment/services/watch/` (`WatchLinkService` on `WCSession`, `WatchContextBuilder`, `WatchSnapshotRenderer` on `MLNMapSnapshotter`). Feed guidance from the same values as `GuidanceActivityAttributes`; add `AlertConfiguration` to Live Activity updates for `now`, `getOff` and `arrive` cues.
> - **Native components only (hard rule):** every screen uses the stock components in *Native components (hard rule)* with default metrics and materials. Custom drawing is limited to exceptions E1–E6; a new one is added to that table in the same commit, with its reason.
> - **Watch UI:** SwiftUI with the watchOS 26 HIG and Liquid Glass: `NavigationStack`, `List`, `TabView(.verticalPage)`, `.glass`/`.glassProminent` buttons, toolbar placements, Digital Crown everywhere, `.handGestureShortcut(.primaryAction)` for Double Tap, `TimelineView` for Always On. Haptics with `WKInterfaceDevice.play(.navigationLeftTurn | .navigationRightTurn | .navigationGenericManeuver)`.
> - **Server:** `POST /auth/sessions/companion`, the device-code endpoints and the `/link` web page, with Swagger and tests, in a separate commit series (coordinate with the Android agent: one of you builds the server half, the other reviews it; default: iOS agent).
> - **Strings:** add `watch.*` keys to the web i18n JSON (English and Spanish) and teach `scripts/export-native-strings.ts` the watchOS catalogue.
> - **Tests and shots:** unit tests listed under *Testing*; fixtures `-watch-fixture`; every screenshot in the list on Series 11 46 mm, SE 40 mm and Ultra 49 mm simulators, default and AX3 text. Do the design pass against Apple Maps on Apple Watch.
> - Don't add MapLibre or MapKit maps to the watch. Don't send key material to the watch. Record what differs in an *iOS as built* section and update the parity table row.

### Android (Wear OS) build agent

> Build spec 31 (`docs/native/features/31-watch.md`) for Wear OS, phase by phase (31a with 31b first, then 31c–31h), on a branch off `feature/native-apps` named `feature/31-watch-android`. Read CLAUDE.md (*UI copy and choices*), `docs/native/parity.md`, and specs 23 (23c, 23d, 23i) and 14h first.
>
> - **Targets:** add the `:wear` module (same `applicationId` and signing as `:app`, minSdk 34, targetSdk 36, standalone metadata) and move shared code from `:app` (today the only module) into `:core` (minSdk 31: API client, `SecureStore`/`KeystoreCipher`, formatters, departure model and bullets, `lib/widgets/`, string resources and the `exportNativeStrings` output). Tell main before touching `settings.gradle.kts` and the manifests.
> - **Phone half:** `android/app/.../services/watch/` (`WatchLinkService` on the Data Layer's `CapabilityClient`, `DataClient` and `MessageClient`, `WatchCommandService` as a `WearableListenerService`, `WatchContextBuilder`, `WatchSnapshotRenderer` on `MapSnapshotter`). Set `setLocalOnly(true)` on 23c's guidance and countdown notifications while a `parchment_watch` node is connected.
> - **Native components only (hard rule):** every screen uses the stock components in *Native components (hard rule)* with default metrics and materials. Custom drawing is limited to exceptions E1–E6; a new one is added to that table in the same commit, with its reason.
> - **Watch UI:** Compose for Wear OS Material 3 (Expressive): `AppScaffold`, `ScreenScaffold`, `TransformingLazyColumn`, `EdgeButton`, `TitleCard`, `ButtonGroup`, `VerticalPager`, rotary input everywhere, `TimeText`, ambient mode through `AmbientLifecycleObserver` (or `LocalAmbientModeManager` on Compose for Wear 1.6). Haptics with `VibrationEffect.createWaveform` and the patterns in 31c, played from the listener service when the app isn't in front. Ongoing activity (`wear-ongoing`) on Wear OS 5–6, local Live Update (`ProgressStyle`) on 7.
> - **Glances:** complication data sources, the two tiles (protolayout-material3, 3-slot layout, dynamic time bindings), and Wear Widgets (Glance Wear) with the dual-service `group` attribute; one `CoroutineWorker` for all of them.
> - **Server:** review the iOS agent's companion-session and device-code work (or build it if assigned).
> - **Strings:** add the Wear output to `scripts/export-native-strings.ts` (or depend on `:core`'s resources).
> - **Tests and shots:** unit tests listed under *Testing*; fixtures `--es watch-fixture`; every screenshot in the list on Large Round (API 34 and the Wear OS 7 image), Small Round and Square, light and dark, font scale 1.0 and 2.0. Do the design pass against Google Maps on Wear OS.
> - Don't add MapLibre to the watch. Don't send key material to the watch. Record what differs in an *Android as built* section and update the parity table row.

### v2 (31i–31o) build briefs

Two agents again, one per platform, plus a server agent for the renderer and endpoints. Phase order: 31i, 31j, 31k, 31l, then 31n and 31o; 31m only once decision 8 is answered. **Standalone is the default path in every phase:** build and test each feature with the phone switched off first, then add what the phone accelerates.

#### Server agent

> Build the server half of spec 31's v2 (`docs/native/features/31-watch.md`, 31i–31o), on `feature/31-watch-server` off `feature/native-apps`. Read CLAUDE.md (server architecture, Swagger) first.
>
> - **Spike S1 first:** build the MapLibre Native fork's `platform/node` for Linux (EGL, Mesa `llvmpipe`) and measure 31i's render times; add `scripts/parchment/build-node-linux.sh` and a *Server renderer* section to the fork's `FORK.md`. Report the numbers before building on them.
> - `parchment-render` (top-level `render/`, Dockerfile, compose dev and prod, disk cache, pre-render job), the `watch` (then `outdoors`) export profile, `controllers/tiles/raster-tile.controller.ts` and `services/tiles/raster-tile.service.ts`, packs, the 31j auth and device changes, `elevation`, `fields=watch`, and 31m's transfer scope if decided. Contours and trails in Barrelman, in its repo.
> - Swagger on every endpoint as each phase says; tests beside each controller and service; rate limits through `rate-limit.middleware`.

#### iOS (watchOS) build agent

> Build spec 31 v2 (`docs/native/features/31-watch.md`, 31i–31o) for watchOS on `feature/31-watch-v2-ios` off `feature/native-apps`, against the server agent's endpoints (stub them by their Swagger until they land). Read CLAUDE.md, `docs/native/parity.md`, 31's *Native components (hard rule)* and *Standalone and companion*, and 14e/14g first.
>
> - **Standalone first:** test each phase with the paired iPhone simulator shut down and the watch on the host network, then with the phone.
> - **31i:** `MapCanvasView` (`Canvas` in `TimelineView`, `digitalCrownRotation` with `onIdle`, `DragGesture` with velocity decay, `SpatialTapGesture(count: 2)`), `TilePyramid` and the tile cache in `ParchmentKit/lib/map/` with tests, overlays per E7, stock toolbar chrome. Meet *Targets* in Instruments on Series 9.
> - **31j:** email sign-in, server-first data, watch recents, APNs, delete `WatchSnapshotRenderer` and `requestSnapshot`.
> - **31k:** move the listed `lib/guidance` files into `ParchmentKit` (the phone imports them), `WatchGuidanceSession`, background location session, haptics (spike S2 first), `AVSpeechSynthesizer`, hand-off messages.
> - **31l–31o** as specified: background `URLSession` packs and `PMTilesReader`, 31m only if decided, Swift Charts profile, App Intents.
> - Stock components only; new custom drawing only as a new row in the exceptions table with its reason. Record what differs in *iOS as built* and update the parity row.

#### Android (Wear OS) build agent

> Build spec 31 v2 (`docs/native/features/31-watch.md`, 31i–31o) for Wear OS on `feature/31-watch-v2-android` off `feature/native-apps`, against the server agent's endpoints (stub them by their Swagger until they land). Read CLAUDE.md, `docs/native/parity.md`, 31's *Native components (hard rule)* and *Standalone and companion*, and 14e/14g first.
>
> - **Standalone first:** test each phase on an unpaired Wear OS emulator on the host network, then paired.
> - **31i:** `MapCanvas` (Compose `Canvas`, `onRotaryScrollEvent` with focus, bezel detents, `pointerInput` drag with `VelocityTracker` and `animateDecay`, `detectTapGestures`, `edgeSwipeToDismiss`), `TilePyramid` and the tile cache in `:core` `lib/map/` with tests, overlays per E7, stock scaffold chrome. Meet *Targets* with `dumpsys gfxinfo` on a Pixel Watch 2 image. No MapLibre in `:wear`.
> - **31j:** email sign-in, server-first data, watch recents, FCM, delete `WatchSnapshotRenderer` and `requestSnapshot`.
> - **31k:** move the listed `lib/guidance` files into `:core` (the phone imports them), `WatchGuidanceSession`, a `location` foreground service with the ongoing activity, `Vibrator` patterns, `TextToSpeech`, hand-off messages.
> - **31l–31o** as specified: WorkManager packs and `PMTilesReader`, 31m only if decided, E8 profile, no voice intents.
> - Stock components only; new custom drawing only as a new row in the exceptions table with its reason. Record what differs in *Android as built* and update the parity row.

## Android as built

31a–31c on `feature/wearos-app`, 31d–31h on `feature/wearos-31d-h` (2026-12-11).

- **Modules.** `:core` (Android library, minSdk 31) holds the API client, `SecureStore` and `KeystoreCipher`, the formatters, `MessageFormat`, the maneuver kinds and glyph paths, the shared `types/`, `lib/widgets/` (23i), the departure model (`TransitDepartures`, `TransitAlerts`, `DepartureCountdown`, `PortolanBullets`), the line bullet bitmap, `CommonCategories` and the watch protocol (`lib/watch/`). Moving `types/` made Kotlin refuse smart casts on their nullable properties in eleven `:app` files; those now read the property into a local first. The tests' `webTranslate` is a `:core` test fixture. String resources stay in `:app`; the export script writes the same catalogue to `:wear`.
- **`:wear`**: `app.parchment` (`.debug` in debug), minSdk 34, target 36, standalone. Compose for Wear OS Material 3 1.7.2 and `compose-navigation`'s `SwipeDismissableNavHost`.
- **Theme.** Dynamic colour on Wear OS 6 and later; elsewhere Parchment's own accent tokens in Wear's roles (`parchmentColorScheme`), also given to tiles as their default scheme. A phone set to the light appearance gets the light Parchment scheme on the watch.
- **Phone half** (`app/.../services/watch/`): `WatchLinkService` watches the `parchment_watch` capability, signs each new watch in with `POST /auth/sessions/companion`, sends the context (debounced 2 s; friends' positions at most every 30 s while the watch app is in front, else every 5 minutes), avatars and maps as `/parchment/images/<key>` assets, the guided route's steps once per route on `/parchment/route`, and guidance (≤ 1 a second while the watch app is in front, else ≤ 1 a minute, at once for a cue or a new maneuver). `WatchCommandService` also answers `addRecent` (into 13d's recents) and `requestSnapshot`. `WatchSnapshotRenderer` draws the dark basemap with `MapSnapshotter`, the route in the accent, the ends and a friend's picture on the bitmap, round-crops for round faces and writes the engine's own credit inside the circle. The guidance map is redrawn at each new step and at most every 30 s. The phone's guidance and departure countdown notifications set `setLocalOnly` while a watch is connected. *Tap my wrist before turns* is in Settings → Navigation when a watch is paired, saved with the synced guidance preferences (`watchHaptics`). `--es watch-fixture home|signed-out` sends a fixed context.
- **Home**: Search first (the filled button), guidance, frequents (Leave by's words for the place it plans, else the time), *Nearby departures* with the nearest station, Saved places, Friends with up to three pictures, the three newest recents, the account.
- **31d.** Nearby departures from one coarse fix within 400 m, two stations, rows as `Button`s with the bullet, headsign and the next two runs (live in the accent with the live glyph), the alert glyph for lines with an alert in effect, refreshed every 30 s only while resumed; the age shows when the list is stale or offline. Saved stops open their own board (50 m). A line's page lists its next runs with the alert header; tapping one starts a countdown as an ongoing activity (`Status.TimerPart`), gone 2 minutes after it leaves. The watch has no Portolan curation, so bullets use the feed's colours and lettering.
- **Leave by** runs on the watch: `rankDestinations` over the frequents and the phone's upcoming saved trips (`upcomingTrips`), one transit plan for the top destination; it feeds home, the Leave by complication and is refreshed with the glances. The watch-side *Leave now* notification isn't built (decision 6 proposes it off).
- **31e.** The system input sheet (`RemoteInputIntentHelper`, voice and keyboard) opens at once over Recents and four categories (Food, Coffee, Gas, Groceries, the phone's first four browse shortcuts). Results come from `GET /search?autocomplete=true` or `POST /search/category` within 1.5 km; results without a point (lines, categories) are left out. Searches and opened places go to the phone as `addRecent`.
- **31f.** Friends from the context, nearest first, 12 at most, with the phone's pictures; the friend page has the phone's map around them, battery when shared, and Directions (walking).
- **31g.** Complications: Leave by (`SHORT_TEXT`, `RANGED_VALUE`, `LONG_TEXT`), Directions home (`SMALL_IMAGE`, `SHORT_TEXT`), Nearby (`LONG_TEXT`), all counting down with `TimeDifferenceComplicationText`. Tiles in ProtoLayout Material 3: Places (up to four frequents as icon buttons with their times, Search at the edge) and Departures (the nearest station's next lines with bullets and renderer-counted minutes, Refresh at the edge). The Departures tile shows two rows, not three: a third doesn't fit a round face at default metrics. One `GlanceWorker` refreshes every 15 minutes (network, battery not low) while any tile or complication is active and is cancelled when none is. Wear OS 7 widgets are under *Wear OS 7 widgets and Live Update* below.
- **31h.** `WatchDataService` posts the watch's own ongoing guidance from each state: an `OngoingActivity` with the maneuver glyph and *distance · road* on Wear OS 5–6, a promoted Live Update on Wear OS 7 (below). Mute and End go to the phone.
- **Route overview and guidance.** The overview asks the phone for a round map of its route once a plan arrives (none without the phone). The guidance trip page has Steps when the phone has sent them, and a third page shows the phone's map when there is one.
- **Accessibility.** Rows wrap to two lines then truncate at font scale 2.0; line bullets grow with their text and read once.
- **Checked:** unit tests for the codec (new commands, route steps, thinned routes), the phone's friends and recents for the context, the wrist-tap preference, runs text, Leave by, search rows, friend rows, the ongoing text, and the Nearby and Search view models. Every new screen, both tiles and the complications shot on Wear OS 5 large and small round emulators from `--es watch-fixture`, plus the light theme and font scale 2.0. **Not run:** a paired phone and watch over the Data Layer (so snapshots, avatars, steps, `addRecent`, `setLocalOnly` and the phone's fixture weren't seen on a watch), the Wear OS 7 Live Update, and anything against a live server.
- **Not built yet:** the watch's *Leave now* notification, the mode picker's three-plus-*More* on small round, bullets reading the vehicle (*Blue Line train*), the phone's native `/link` screen.

### Wear OS 7 widgets and Live Update

On `feature/wear-widgets` (2026-12-12).

- **Widgets.** `PlacesWidgetService` and `DeparturesWidgetService` (`GlanceWearWidgetService`, `androidx.glance.wear:wear` 1.0.0-alpha24 with `androidx.wear.compose.remote:remote-material3` alpha17) sit beside the two tile services: the **dual service** pattern. Each `wearwidget-provider` sets `group` to its tile's class name, so a carousel slot holding the tile moves to the widget on Wear OS 7 with partial-height support; Wear OS 5–6 and Wear OS 7 without it keep the tile. Small (2×1): the time to Home (`homeOf`: Home, else the first frequent) with its icon, or the soonest run from the nearest station (`nextDeparture`) with its bullet, clock time and headsign; the whole widget opens the route or Nearby. Large (2×2): the Places tile's four places as `RemoteIconButton`s in two `RemoteButtonGroup`s with their times, or the Departures tile's station and two `RemoteButton` rows (filled tonal, bullet, headsign, clock time). Content uses `RemoteMaterialTheme`'s own colours; bullets are E2 as `RemoteImage`s. `onAdded` and `onRemoved` join the tiles in `GlanceSurfaces`, and the 15-minute refresh calls `triggerUpdateAll` on API 37. A widget has no edge button, so Search and Refresh stay on the tiles. Picker previews reuse the tiles' preview drawables.
- **Live Update.** The watch's own guidance notification on API 37 takes `ProgressStyle` from `NotificationPalette.progressStyle`, now in `:core` and shared with the phone, so the segments, line colours and points are 23c's. The phone sends its bar and chip text in the guidance state (`bar`, `chip`); when the watch guides itself, `WatchGuidanceSession` builds the bar once per route with `liveProgress` and the chip with `distanceChip` / `stageChip`, the phone's own helpers. The chip: a chronometer counting down to the run being boarded (`setWhen`, `setChronometerCountDown`), else `setShortCriticalText` with the chip text (distance, or stops left while riding), else the icon alone. The tracker and end icons stay phone-only.
- **Small round.** Items that aren't surfaces (the route choices' mode row, centred text such as a place's type and rating or status, guidance's arrival lines, the alert row on a line) used only `transformedHeight`, so at the list's top edge they kept their full width and met the curve. They now use `transformedItem`, which adds the list's own container transformation (the scale cards get from `SurfaceTransformation`), so they shrink into the face the way Google Maps' rows do. The mode picker's three-plus-*More* is still not built.
- **Checked:** unit tests for `homeOf` and `nextDeparture`, the chip on the watch (`ongoingChip`), `distanceChip`, the bar's round trip through JSON, and the local state's chip; `:app` and `:wear` debug builds, with the widget services and `wear-sdk` in the merged manifest. **Not run:** anything on a Wear OS 7 image, and the small-round change on any emulator. The Wear OS 7.0 and 7.2 system images are in `sdkmanager` (about 1.2 GB each to download), but the disk was under the 15 GB floor for the whole session, so no emulator was booted. Neither the widgets, the carousel migration, nor the Live Update chip has been seen running.
- **Run on emulators** (2026-12-12, Wear OS 7.1 `android-37.2` large round, Wear OS 5 small round). The Live Update wasn't promoted until the watch declared `POST_PROMOTED_NOTIFICATIONS`; with it, a standalone walk shows the maneuver glyph on the face, the distance as the stream card's text, one walking segment advancing, and a transit wait counts down with the chronometer. The 7.1 emulator's WearServices supports only the fullscreen container (`supported_widget_container_types` is `[0]`, not overlayable on a user build), so the picker offers the tiles and no slot moves to a widget: the small and large widgets and the migration are still unseen. The provider XML parses with the platform's own parser. On small round, the route choices' mode row, a place's type and rating line, guidance's trip lines and sign-in text now shrink inside the face at the top edge.

### 31i on Wear OS

On `feature/wearos-31i-map` (2026-12-11).

- **`:core` `lib/map/`**: `MapCamera` (Web Mercator in world units as doubles, pan, zoom about an anchor, antimeridian wrap, `fitCamera`), `TilePyramid` (ideal level, cover, parent and child fill, fetch order, keep set, movement in tiles), `RotaryZoom`, `Inertia` (0.998 a millisecond, the watchOS constant), `RasterManifest`, `SizedLru` and `zoomWord`, with tests for coverage at fractional zooms, fallback, rotary mapping, inertia and coordinate conversion.
- **Coasting** uses `animateDecay` with `Inertia` as the decay spec rather than `splineBasedDecay()`: one exponential decay along the fling's direction keeps a diagonal fling straight, and matches watchOS.
- **Tiles**: `TileSource` (OkHttp, four at once, the session only to the server it belongs to), `TileDiskCache` (64 MB LRU under the caches directory, an older version as a stand-in), `TileLoader` (24 decoded tiles, the ring fetched to disk only, cancel after two tiles of movement, one retry after 2 s, `Retry-After`, dropped on a memory warning, wiped on sign-out).
- **Map screen**: the stock `EdgeButton` sits at the bottom of the map's own `Box` rather than in `ScreenScaffold`'s slot: Compose for Wear M3 1.7 doesn't compose the slot for a screen with no scrolling content. Focus uses `requestFocusOnHierarchyActive()`; `rememberActiveFocusRequester()` never fires inside `SwipeDismissableNavHost` in 1.7. Crown direction follows a list: the turn that scrolls a list down zooms in. The map is always pushed above home, so the activity's own swipe never closes the app from it.
- **Location**: `WatchLocation.fixes()`, fused high accuracy at 1 Hz plus the rotation vector at 5°, only while the screen collects it (`ACCESS_FINE_LOCATION` added, asked by the system prompt on opening the map).
- **Previews** replace the phone's snapshots on the route overview, the friend page and guidance's third page (always shown now, following the dot along the route the phone sends with the steps). The phone still renders snapshots; 31j deletes `WatchSnapshotRenderer`.
- **Debug**: `--es tile-server http://10.0.2.2:8090` points tiles at a test server; fixtures `map`, `map-route`, `map-pins` and `guidance-map`.
- **Checked** on Wear OS 5 large and small round emulators against a local test tile server drawing each tile's z/x/y and a grid: rotary zoom 16 → 18 requesting only z18 and its parent level; drag, fling and coast; a middle drag pans and a left-edge swipe goes back; overzoom shows the scaled parent until z18 arrives (5 s per tile); route, pins, friend avatar, user dot with halo and heading; previews in the route overview, friend page and guidance. Scripted 10 s pan, `dumpsys gfxinfo`: large round 551 frames, 2.7 % janky, p50 18 ms, p95 26 ms; small round 166 frames, 10 % janky, p95 38 ms (a second, warm run under host load was 15 %, p95 150 ms). The emulator's GPU alone takes 15 ms a frame at p50, so *Targets* need a Pixel Watch 2 to judge.
- **Not built or not run**: the server (`parchment-render`, the endpoints, watch styles), real map tiles, ambient mode, the 150 ms fade on a real device judged by eye, transit stop bullets on the map (the mirrored state has no stop positions), a direction word in TalkBack's pin labels, a Galaxy bezel, a Pixel Watch, and TalkBack driven by hand.

### Vector map on Wear OS

On `t3/wear-vector-map-impl` (2026-12-20). Replaces *31i on Wear OS*'s tiles and *31l on Wear OS*'s packs; their camera, rotary, chrome and offline-area screens stay.

- **Style.** `web/scripts/export-map-styles.ts` writes `watch-mono` (`watchMonoStyle`: the dark watch style through the Extreme saver's `roadsOnlyLayers`, icons and sprite dropped) and lists it under the manifest's `vectorWatchStyles`, which `parchment-render` doesn't read. `:wear`'s `bundleWatchStyle` copies it to `assets/map/watch-mono.json` (17 KB). `WatchMapStyle` fills its origins with `:core`'s `resolvePlaceholders` (moved from `:app`): tiles through the server's `/proxy/barrelman`, glyphs from its web origin. The map loads it as JSON, which works with no connection; offline downloads read it at `https://watch-style.parchment.invalid/watch-mono.json`, answered by an interceptor on the engine's OkHttp client, since they fetch only over HTTP. The style ships with the app and isn't refreshed from the web.
- **The map** (`components/map/MapCanvas.kt`): a `MapView` in `textureMode`, `pixelRatio` 1, inside a `MapFrame` that scales it up to the screen. The scale is done in the view tree because Compose doesn't map pointer input through a `graphicsLayer` to an interop view. `MapFrame` asks its parent not to intercept any touch that starts away from the left edge, or the nav host's swipe-to-dismiss took every pan after the first; a touch from the edge (`SwipeToDismissBoxDefaults.EdgeWidth`) still goes back. Pan, fling and double-tap are the engine's; rotate and tilt are off. Crown and bezel zoom, haptics and the zoom range are 31i's, through `MapCameraState`, which keeps `lib/map`'s 256-point zooms (the engine's are one less). Recentre, follow, pin taps (`queryRenderedFeatures`, 44 dp), touch and hold, and TalkBack's pin targets are as before. The engine's logo and attribution are off; ⓘ lists the source's attribution. The engine starts lazily, so Robolectric tests never load it.
- **Previews** are the same view with gestures off, under a pointer sink so the `Card` takes the tap. `TextureView` follows the list's scaling and clipping.
- **Offline** (`OfflineRegions`): each area is an `OfflineTilePyramidRegionDefinition` z9–z15 in the engine's zooms (31l's z10–z16), named by the area's id in its metadata. The route corridor is an `OfflineGeometryRegionDefinition` over the z15 squares within 300 m, z12–z15, stopped at 8 MB on cellular and 40 MB on Wi-Fi. `OfflineDownloads` follows a region's status, gives up for the run after 2 minutes without progress, revalidates areas after 60 days (`region.invalidate`), and evicts past 1 GB as before. `PackDownloadWorker` binds the process to the Wi-Fi network it asks for (`bindProcessToNetwork`), since the engine takes no socket factory. *Not saved for offline* shows outside every ready area and the corridor. On first start, areas saved as raster packs are reset to download again, and the pack files and tile cache are deleted. Sign-out deletes every region and the ambient cache.
- **Retired:** `TileSource`, `TileLoader`, `TileDiskCache`, `OfflineTiles`, `PackClient`, `MapDrawing`, and from `:core` `TilePyramid`, `RasterManifest`, `PMTilesReader`, `SizedLru` and `Inertia`. `TileId` and `GeoBounds` have their own files. The PMTiles fixture stays: watchOS's tests read it.
- **Size** (release AAB, bundletool, XHDPI, SDK 34): download 3.06 → 9.07 MB on arm64-v8a and 3.05 → 8.35 MB on armeabi-v7a; installed 6.3 → 22.9 MB and 6.3 → 18.4 MB. The fork's AAR ships arm64-v8a, armeabi-v7a, x86 and x86_64.
- **Checked** on a Wear OS 5 large round emulator (host GPU), debug and R8 release builds: the map, route, pins and avatar pins, the dot with heading and halo, pan, crown zoom both ways, double-tap, Recentre, left-edge back, guidance's map page and a friend's page preview, *Save this area* (5.7 MB, *Ready*), and the area drawn with no network at four zooms. A 10 s scripted pan on the release build drew 234–265 frames (the 30 fps cap) with frame time p50 16 ms and p95 48–65 ms, with the host's load average near 110. A still map drew 0 frames in 10 s. Unit tests: 121 `:wear` pass.
- **Not run:** a real watch (frame time and energy against the gate), ambient mode, TalkBack driven by hand, a phone-synced area, WorkManager's own Wi-Fi and charger constraints. Once, a launch while Wi-Fi was switching on but not yet connected drew nothing until the connection came up.

### 31j on Wear OS

On `feature/wearos-31j` (2026-12-12), with the server's 31j pieces (*Server (31j)*), built once and shared with the watchOS branch.

- **Sign-in with no phone.** The signed-out screen leads with **Use email** when no phone is in reach (the phone button only when one is). The address and the code each come from the system input sheet (`RemoteInputIntentHelper`, keyboard and voice); the code is redeemed with `X-Session-Transport: bearer` and the watch's `platform`, `model` and `deviceId`. A wrong code asks again on the same screen; an unknown address says *No account uses that email*. *Use a code* is unchanged. The device id is the Data Layer node's when there is one, else an id kept for the install.
- **Data from the watch's own session.** `WatchLibraryService` fetches the account (`GET /auth/sessions/current`), `GET /library/bookmarks/frequents`, `GET /library/bookmarks` and `GET /users/me/preferences` on every sign-in, on opening the app (at most once a minute) and from the glance worker every 6 h. `WatchStore` keeps three sealed parts (what the server sent, the phone's last context and the watch's own recents) and every screen reads their merge (`mergeContexts`): the server's frequents, plaintext places, saved stops, units, language and wrist-tap setting lead; the phone adds encrypted places, friends, synced recents, trip memory, upcoming trips and appearance. Directions, estimates, departures, alerts and search were already the watch's own calls.
- **Recents** are the watch's own: the last 20 places and searches opened, sealed on the watch, listed first and then the phone's (deduplicated). Each is still sent to the phone with `addRecent`. With no phone context the header reads *On this watch*.
- **Phone away.** Home always offers Friends when the phone isn't in reach and no friends have arrived; the page says *Friends show here when your phone is nearby*. Saved places ends with *Private places show here when your phone is nearby*. Nothing waits on the phone: screens fill from the server.
- **Push sign-out.** After any sign-in the watch registers a device (`platform: wearos`, `formFactor: watch`) and its FCM token, both only when the build has `google-services.json` (the phone's, as the watch shares its application id). `WatchMessagingService` takes `sessionRevoked` and wipes once `GET /auth/sessions/current` answers 204 or 401, so a push about a session the watch has just replaced by signing in again is ignored.
- **Snapshots deleted.** `WatchSnapshotRenderer`, `requestSnapshot`, `WatchSnapshotRequest` and its keys are gone, with the guidance map the phone used to redraw; the phone still sends the route's steps and line, and avatars as images. `thinLine` lives on in `lib/watch/RouteLine.kt`.
- **Moved to `:core`** for the watch: `Frequents.kt` (frequent metadata and `frequentRank`), `isSavedStopIcon`, `savedPlaceId`.
- **Found on the way:** search results from the server carry a place's point in `metadata.place.geometry`, not `lat`/`lng`, so 31e's search showed no places against a real response. `AutocompleteResult` now carries `metadata` and the watch reads the point from it.
- **Not changed:** the phone's 2 s cut-off (*No phone, no waiting*) has nothing to apply to yet, since every data path is the server's and the remaining phone commands (sign-in, starting guidance) have no server path until 31k. Leave by's saved trips stay on the phone path: `/library/trips` rows are sealed end to end (31m).
- **Checked** on Wear OS 5 large and small round emulators with no phone paired, against the native test server: email sign-in, code sign-in, sign-out, home with travel times and Leave by, saved places, Friends away from the phone, search with results and recents, a route overview with the map, nearby departures (live, through the test server's upstream). Unit tests for the merge, the server library, recents, email sign-in and the result point. **Not run:** an FCM push end to end (no `google-services.json` in the build), a paired phone (the merge with a phone context is unit-tested only), LTE, the glance worker's 6 h refresh on a device.

### 31k on Wear OS

On `feature/wearos-31k` (2026-12-12).

- **The engine in `:core`.** The listed `lib/guidance/` files moved unchanged, with their tests, and so did everything they reach: `AfterRide`, `AlongRouteFilter`, `BetterItinerary`, `CameraFraming` (for `CameraMode`), `DeadReckoning`, `GuidancePreferences`, `Handoff`, `HazardCallouts`, `Hazards`, `Motion`, `Pedometer`, `RampSteps`, `Relocation`, `RideEstimator`, `RouteLine`, `Spring`, `StationGuide`, `StationSteps`, `Vertical`, `VehicleSwitch`, `WalkSteps`, `instructions/Borders`, and from `lib/directions/`, `lib/transit/` and `lib/color/` the trip types they read (`TripLegs`, `TripAdvice`, `TripAdviceStatus`, `TripDisplay`, `TripType`, `TravelMode`, `StartMotion`, `RouteInstructionManeuver`, `StationGuidance`, `TransitReachability`, `Palette`, `ThemeColor`, `ColorTint`). Hazards and camera framing stay phone features; they moved only because the engine's types name them. Small splits instead of moves: `GradientStop` and `shareableWaypointId` have their own files, `typeSegment()` lives with `TripType`, and the planner parser (`mapCandidate`, `tripOptionFromJson`) moved while `tripsResponse` stays in the phone (it names places with the search module). Three `internal` helpers became public to cross the module. The phone imports all of it from `:core`; nothing is copied.
- **`WatchGuidanceSession`** (`stores/guidance/`) runs `GuidanceEngine`, `Announcer`, `GpsCadence`, `summarizeProgress` and `hasArrived` over the leg's `NavSegmentInput`s, ticks once a second, and publishes 31c's `WatchGuidanceState` worded by `bannerRoad` and `bannerDistance`, so the 31c screens render it unchanged. Not in the watch session: joining a route from far away (the watch plans from where it is), lanes, hazards, turn-around, roam, stops added mid-trip, and from the phone's transit guidance the ride estimate, station steps, which run was boarded, missed-ride recovery and earlier plans.
- **Start.** The route overview's edge button always reads *Start*. It guides on the watch when no phone is in reach or *Guide on* says *This watch* for the mode, asking for precise location first by the system prompt alone; else it asks the phone as before.
- **Location.** A `location` foreground service (`WatchGuidanceService`) whose notification is 31h's ongoing activity; Mute and End on it act on the watch's session while the watch guides. Fused fixes at `PRIORITY_HIGH_ACCURACY`, `setWaitForAccurateLocation` at start only; the interval is the slower of `GpsCadence` and the mode's floor (walking 2 s, else 1 s).
- **Taps and voice.** The engine's announcements map to 31c's cues (`watchCue`, now in `:core`) and play the same waveforms. Voice is `TextToSpeech` with `USAGE_ASSISTANCE_NAVIGATION_GUIDANCE` and transient focus that ducks other audio, and plays through headphones when connected. The trip page has a row with the current sound that opens a picker of three `RadioButton`s; the choice is kept for later trips, and until one is made the default is *Voice and taps* with headphones, else *Taps only*. Walking routes get no *prepare* tap: the shared announcer has no early prompt on foot.
- **Rerouting** uses `POST /directions/reroute` (one segment from the fix and heading, as the phone reroutes, lighter than a full plan) with a 10 s timeout and one retry on a dropped connection. With no connection the turn page shows the Material `navigation` icon turned by the compass toward the nearest point of the route ahead (E9), the distance, and *Head back to the route*.
- **Hand-off** follows *Messages* exactly. The phone sends `planId` and `geometry` on `/parchment/route` and answers `handoff` by planning from where it is to the route's end in its mode (a fresh plan, not the watch's geometry), and `ownership { owner: watch }` by yielding when it moved no more than 50 m in the last 2 minutes. The phone's banner sits where the resume offer does, with *Continue here* and an End button. The watch takes over after 30 s without the phone when *Continue on this watch* is on for the mode (one 250 ms tap, *Guiding on your watch* on the trip page), claims ownership when the phone comes back, and hands to a phone in reach below 10 % battery. Below 20 % voice drops to taps, walking fixes slow to 4 s, and the trip page says *Saving battery: taps only*.
- **Settings.** *Guide on* (two `RadioButton`s under a `ListSubHeader` per mode) and *Continue on this watch* (a `SwitchButton` per mode but transit) open from the account page; kept on the watch only.
- **Transit stages** (`WatchTransitStages`, beside the session): the shared `transitStage` places the watch's own fixes as to the stop, waiting, riding or missed, from the furthest point reached; `transitAnnouncement` speaks each stage's event once, and getting off taps (31c's `getOff`). Turn prompts and rerouting stand back from waiting on. While a ride is being waited for or ridden, the watch asks `GET /transit/departures` at its boarding stop (waiting) or its alighting stop (riding) every 30 s, and finds the booked run by its trip, else the one timetabled within 45 s of the plan, with `departurePool`, `boardRuns` and `bookedRun`, moved from the phone's `DepartureBoard` to `:core` `lib/transit/BoardRuns.kt` (the phone imports them). A live run moves the ride's times by its delay; with no answer, or no live run, the timetable shows and the turn page marks it *Scheduled* (`platform.departure.scheduled`) under the countdown. Stages need the plan's own segments, so a route handed over from the phone guides its walks only.
- **Turn page polish.** Content keeps inside the square inscribed in the round screen (14.6 % each side), so *Head back to the route* wraps instead of meeting the bezel. The progress bar is the stock `LinearProgressIndicator` in `onPrimaryContainer` on a 24 % track, fed from state so it animates as it fills (a lambda over a plain value never left 0). The stock `VerticalPageIndicator` gets `Modifier.clipToBounds()`: it draws its dots by angle around the screen centre and left a faint dot at the opposite edge on the tinted page. The clock sits on the tint without its pill, as Maps does. A ride's countdown replaces the *Departs in* headline rather than repeating it (TalkBack still reads the headline).
- **Test server.** `scripts/native-test-server` answers `POST /directions/reroute` with a straight segment to the segment's end, and `GET /transit/departures` at the stops of the transit plan it last served: the booked run live and 2 minutes late, three others timetabled. The debug fixture `--es watch-fixture live` signs in to `--es server` with the real services.
- **Checked** on Wear OS 5 large and small round emulators with no phone paired, against the native test server, with the recorded NoDa-to-uptown walk replayed by `adb emu geo fix` at 3 m/s: Start guides on the watch under a `location` foreground service, the turn page follows the walk, the same *now* taps fire at the same turns on both sizes, voice prompts go to `TextToSpeech` with *Voice and taps*, walking 80 m off the route reroutes within seconds, a server that never answers shows *Rerouting…*, and with the server gone the arrow and *Head back to the route* show; the sound picker, low battery (taps only, the line on the trip page), *Guide on* and *Continue on this watch*. Unit tests for the session (taps, cadence, low battery, back-to-route offline, mute), the local state's wording, the defaults and take-over timing, route geometry round trips and the 30 KB cap, the phone's settled check, and Start on the watch. **Not run:** headphones and audio ducking heard, wrist-down taps on a real watch, battery over a real walk.
- **Checked for transit** on the large round emulator with its clock moved to the recorded bus trip (its first option leaves 1 h 45 min out), replaying the walk to Tryon St & 36th St, the wait, the 11 at 9 m/s and the walk to Work: *Departs in*, then *From Tryon St & 36th St* with the live countdown 2 minutes later than the plan, polls every 30 s at the boarding stop and then at the alighting stop, *Get off at Church St & 6th St* with the stops left, *Get off at the next stop*, the two-pulse get-off tap, the walk and arrival. On the small round, the server stopped at the stop: the countdown went back to the timetable, marked *Scheduled*. Unit tests: a walk, wait, ride and get-off with live departures; the timetable marked with no connection; no stages on a handed-over route; the booked run's matching.
- **Paired phone: blocked.** The only phone image on the machine (API 35 Google Play) has no Wear OS companion app, and installing it needs the Play Store signed in to a Google account; neither the pairing assistant nor `adb forward tcp:5601 tcp:5601` pairs without it. Covered instead by Robolectric tests of `WatchGuide` against a fake phone that answers as *Messages* says: take-over 30 s after the phone goes, none for driving, claiming with `ownership { owner: watch }` on its return and mirroring when refused, `handoff` from the phone accepted (and refused with no geometry), *Continue here* sending `handoff` and stopping once accepted or guiding on when refused, `owner: none` ending here, End here telling the phone, and the trip going to the phone below 10 %. The phone never sends `handoff` itself: guidance reaches the watch by Start there or by take-over. The phone's banner and its side of `ownership` and `handoff` aren't tested (`WatchLinkService` needs the Data Layer).

### Guidance completed on Wear OS

On `t3/wear-guidance-complete` (2026-12-20), from `t3/watch-maps`. The watch's guidance checked against the phone's (14e, 14g, `GuidanceStore`), feature by feature, then the gaps built.

| Feature | Phone | Watch before | Watch after |
|---|---|---|---|
| GPS, snapping, off route | Fused fixes, `GuidanceEngine`, `OffRoute` | Same engine (31k) | Unchanged |
| Rerouting | `POST /directions/reroute`, once at a time | Same (31k) | Checked on a drive: a wrong turn rerouted through the server |
| Arrival | `hasArrived`, ends 8 s later | Same | Unchanged; checked |
| Multi-stop | Next leg after a waypoint | Guides one leg | **Phone only**: the watch plans to one place and has no way to add stops; a trip handed over is guided to the end of its leg |
| Maneuver glyph | `ManeuverIcon` | Glyph (E3) | Unchanged |
| Roundabout exit | Number inside the glyph | Missing | **Built**: `exit` in `WatchGuidanceState`, drawn inside the glyph on the turn page and the steps, from the phone's mirror too |
| Distance, road, *then* | Banner | Same formatters | Unchanged |
| Lane guidance | `LaneStrip` from the plan's lanes and the painted arrows | Missing | **Built** from the plan's lanes (E10), mirrored from the phone too. Reading the painted arrows needs the phone's basemap layers; `watch-mono` has none |
| Taps before turns | — (14h's car has none either) | 31c's waveforms; walking gets no *prepare* (the shared announcer has no early prompt on foot) | Unchanged |
| Voice and mute | Device voice, three sound modes | `TextToSpeech`, *Voice and taps* / *Taps only* / *Silent* | **Fixed**: hyphenated keys (`keep-right`, `slight-left`, …) were spoken as the raw key; the watch now resolves them as the phone does (`resourceName`, moved to `:core`) |
| ETA, time and distance left | Summary | Trip page | Unchanged |
| Transit stages | 14g | Waiting, boarding, riding, get off (31k) | Checked again on a 501 trip; a route handed over still guides its walks only |
| Walking and cycling | Mode profiles | Same | Unchanged |
| Map: following | 3D, heading up, north up; look-ahead | North up, centred on a raw fix, a second GPS request | **Built**: heading up (default) or north up, camera from `frameCamera` (look-ahead bearing, the dot low, zoom by speed), the engine's own snapped dot while the watch guides; the phone's mirror follows the watch's fix and compass |
| Map: overview | Whole route | None | **Built**: the rest of the route, the dot still moving |
| Steps list | Upcoming steps only | Every step of the route | **Built**: from the next turn when the watch guides; every step while mirroring, which has no position |
| Hand-off and mirroring | 31k *Messages* | Built (31k) | **Fixed**: a hand-off from the phone now starts from its `distanceAlong`, so a route that doubles back isn't matched to its first pass. The format still drops the plan's edges, so a handed-over walk's steps can read differently (below) |
| Ongoing activity (Wear OS 5–6) | — | Bitmap glyph | **Fixed**: the watch face drew nothing for a bitmap icon; the glyphs are now vector drawables (`ic_maneuver_*`, generated from the shared paths, kept in step by `ManeuverDrawablesTest`) |
| Live Update (Wear OS 7) | 23c | Built | Same icons; not run on a Wear OS 7 image here |
| Screen off, ambient | — | The screen went to the watch face | **Built**: `AmbientLifecycleObserver` while guiding; dimmed, the turn page shows the same words in the content colour on black with no bar. With nothing to guide, dimming goes back to the watch face |
| App killed | Snapshot and resume offer | Trip lost | **Built**: the trip is sealed on the watch (`SavedTripStore`: the leg's `NavSegmentInput`s, now `@Serializable`, voice and distance along), refreshed every 250 m; the foreground service is `START_STICKY` and picks it up, and so does opening the app, within 30 minutes. Ending, arriving or handing to the phone clears it |
| No connection | Keeps guiding | Keeps guiding, *Head back to the route* | Unchanged |
| Battery saver | `PowerBudget` | 31k's low-battery rules; the map always on the Extreme budget | Unchanged |

- **New code.** `components/LaneRow.kt`, `components/Ambient.kt`, `components/map/GuidanceMap.kt`, `views/guidance/GuidanceMapPage.kt`, `lib/guidance/GuidanceCamera.kt`, `stores/guidance/SavedTripStore.kt`; `MapCanvas` takes a `guide` camera (`MapCameraState.guideTo`, padding for the dot's place, linear 950 ms glides). `:core` gains `LaneArrows.kt` (`lanesAhead`, `laneArrowTiers`, `arrowsUsed`), `LaneGlyph.kt` and `ResourceName.kt`, moved from `:app`. `androidx.wear:wear` 1.3.0 for ambient.
- **Settings.** The map view is kept with the watch's guidance settings (`camera`).
- **Checked** on a Wear OS 5 large round emulator against the native test server with `--offline`, mock GPS through the shell's test provider (`adb emu geo fix` never reached this image's GNSS): the recorded NoDa-to-uptown drive at 14 m/s with *Voice and taps*: *Now Left*, *Prepare Right* with *In 1 mile, turn right onto North Tryon Street*, *Now Right* with the turn spoken, all with the screen dimmed; a wrong turn 70 % of the way in rerouted through `POST /directions/reroute` and guided on to arrival, the arrival tap and *You have arrived*, and the foreground service ended. The map page heading up, north up and in overview. The watch face's ongoing icon before and after the fix. A walk killed part-way and reopened, before and after keeping the exact leg. The 501 from 36th St Station: the countdown (live, 2 minutes late), *Get off at 7th St Station* with 4 stops, *Get off at the next stop*, the get-off tap and the walk on. A roundabout with its exit and three lanes from a debug fixture (`guidance-lanes`). The R8 release build launches; a debug build minified with R8 guided a drive, restored a force-stopped trip and showed the face icon.
- **Not run:** a real watch (taps felt, voice heard through headphones), Wear OS 7's Live Update, the system restarting the service by itself (both kills here were by install or force-stop, so the app's opening restored the trip), a paired phone (mirroring, hand-off and the phone's lanes are unit-tested only), the basemap under the guidance map (the test server ran offline).
- **Left as they are:** the hand-off format carries no edges, so a take-over or a hand-off rebuilds a walk's steps without the sidewalk and crossing data `walkingSteps` reads, and they can be worded or merged differently than on the phone. Carrying edges would break the 30 KB cap and changes the shared message, which the watchOS app reads too. Walking still gets no *prepare* tap. Rerouting from a stand-still off the route can ask twice, 10 s apart.

### 31l on Wear OS

On `feature/wearos-31l` (2026-12-12), with *Server (31l)* above.

- **`:core` `lib/map/`:** `PMTilesReader` (header, root and leaf directories, tiles by Hilbert id, a small leaf cache), `GeoBounds`, and `OfflinePacks.kt`: the area to save (the screen plus 2 km), `corridorTiles` (the server's corridor cover), `packNeedsRefresh` (60 days and an older version) and `packsToEvict` (oldest unused first). `formatBytes` moved from `:app` to `:core` for the storage line.
- **Packs on the watch.** `OfflineStore` (sealed, like the context) keeps the areas; `OfflineDownloads` asks for each pack, polls every 10 s, downloads it with resume into `files/offline/packs/<id>.pmtiles`, opens it to check it, and drops the oldest unused areas past 1 GB. A refresh keeps the old pack in use until the new one is whole. `PackDownloadWorker` runs it under WorkManager on an unmetered network and the charger, in a `dataSync` foreground notification with the percent, holding a Wi-Fi network asked for with `requestNetwork` and released after. A daily run, only while any area exists, refreshes old packs. One run at a time: a mutex, since the daily and one-off runs can start together.
- **Reading.** `OfflineTiles` answers before the 31i cache: the style's own variant, then any pack at the same scale, then the route corridor. The manifest is kept on disk so the map opens with no network.
- **The map.** *Save this area* is a stock `FilledTonalIconButton` at the start edge, mirroring Recentre, showing a check while the screen is already inside a saved area. The new area is named like the phone names one (`GET /geocoding/reverse`, else *Saved area*). With no network, places no pack or decoded tile can draw are `surfaceContainerHigh`, and *Not saved for offline* shows in `labelSmall` under the time while the middle of the screen is one of them.
- **Offline maps** is the last row on home before the account (`watch.offline.title`): a `TransformingLazyColumn` of `Button`s with the area's name and state, *Ready · 9 MB*, *Waiting for Wi-Fi*, *Waiting to charge* or *Downloading 40 %* (rendering and downloading share one percentage), stock `SwipeToReveal` to delete, and the storage line. Tapping an area opens the map framed on it. Its notification opens it too. *Couldn't save* (`watch.offline.failed`) and *Saved for offline* (`watch.offline.saved`, the button's label) are keys beyond the table.
- **The route corridor** (`RouteCorridor`): z13–z16 within 300 m, fetched four at a time into `files/offline/corridor` up to 8 MB on cellular and 40 MB on Wi-Fi, when guidance starts on the watch and when a route overview of more than 1 km opens. It goes when the trip ends.
- **From the phone.** The phone's Offline maps page has *Save on my watch too* (a stock `ListItem` with a `Switch`, on by default, shown while a watch is connected). The context carries `offlineAreas` (id, name, bounds; at most 20); the watch adds what's new, drops what the phone deleted or the switch turned off, and fetches the packs itself.
- **Debug:** `--ez offline-any-network true` lets packs download on any network and off the charger, for emulators.
- **Checked** on Wear OS 5 large and small round emulators against this branch's test server: *Save this area* from the map, the pack made, polled and downloaded (8.9 MB), *Ready* in Offline maps; then with the network off and the 31i tile cache deleted, the map drew from the pack at z10–z16 and scaled z16 past it, grey with *Not saved for offline* beyond the area's edge. 31k with the network off: guidance kept going along the walk (a turn onto West 6th Street, then arrival), the guidance map page drew from the pack and corridor, and leaving the route showed *Rerouting…* then *Head back to the route* with the arrow (large round). Unit tests for the reader against the fixture, the pack rules, area status and the phone sync, and the download flow against a mock server (make, wait, download, resume with `Range`, refused, busy, refresh after 60 days).
- **Not run:** the phone's switch reaching a paired watch (no paired phone, as for 31k); a real `parchment-render` building a pack (the renderer's pack code is unit-tested only); WorkManager's own Wi-Fi and charger constraints (the emulators ran with `offline-any-network`); the 1 GB eviction on a device; the daily refresh. On small round, back-to-route didn't show: after leaving the route mid-walk, the shared route matcher snapped to the route's last step (*Home 1.3 mi*) and never went off route, which is a 31k matter.

### 31o on Wear OS

On `feature/wearos-31o` (2026-12-12), with *Server (31o)*.

- **Place pages.** A search result, a recent place, a saved place, a collection's place or a map pin (not a friend) opens a place page; Home and Work on home still go straight to the route overview, one tap as 31b has it. The page shows the row's name at once and fills in from `GET /places/details?fields=watch` (by the place's own `source/id`, else by name and point, else by point for a frequent): the name in a stock `ListHeader`, *Cafe · 4.5 ★ · 120 ratings*, the opening status from the phone's ported `PlaceHours` (*Open now · Closes 9 PM* in `primary`, else in `error`), **Hours** with today's spans opening the week from today, **Call** with the number (`ACTION_DIAL`: the watch's dialer opens with it, one tap from calling on a cellular watch), the address, a map preview, **Save**, and **Directions** as the `EdgeButton`. With no connection the page keeps the name, the map and Directions.
- **Save** lists Home, Work and the collections the user can write to (their own, and shared ones as an editor). It files the place as the phone's `setFrequent` and *Add to collection* do: tags or adds to the bookmark that already has the place, else creates one (`POST`/`PUT /library/bookmarks`), then refetches the Library; a stock success or failure confirmation follows. A new bookmark takes the theme colour Cobalt, because the watch doesn't fetch the category palette the phone colours it from. Private collections aren't offered (31m).
- **Route choices.** `parseRoutePlans` keeps up to 3 trips of the plan that travel in the chosen mode (the planner's walk under *Drive* is left out), each with its street (`viaStreet`, the street the trip spends longest on, moved from the car's `carViaStreet` to `:core`). With more than one, they replace the big duration as stock `RadioButton`s: the time as the label, then *via Madison Ave · Arrive 6:20 AM* or the line bullets and the arrival. The transit card, map and steps follow the chosen route, and Start guides it. TalkBack reads each as one element, *Route 2 of 3, 16 min, 501, Arrive 6:33 AM*.
- **Collections** sits after Saved places on home when there's one to show. The watch fetches `GET /library/collections`, `…/shared-with-me` and each shared collection's places (at most 10) with the Library, so they open offline: the user's own collections filled from their bookmarks' `collectionIds`, then friends' with *Shared by maya*. Private, archived and empty collections are left out; the page says private ones need the phone. A collection opens as a map of its places with the list below; a place opens its page.
- **Categories.** Search offers the phone's first eight browse shortcuts: Restaurants, Coffee, Gas, Groceries, Fast food, Parking, Pharmacy, Hotels. Trails waits for 31n.
- **Moved to `:core`:** `PlaceHours` (with its tests), `BookmarkFields` and `ExternalIds` (`isSamePlace`), and `viaStreet`.
- **Copy.** `watch.route.via` and `watch.place.openUntil` reuse `guidance.alternatives.via` and 10's `place.hours.*`; *Save to*, Home and Work, *Shared by* and the ratings count reuse existing keys too. `watch.collections.places` (*{count} places*) is beyond the table. `watch.guidance.shareArrival` and `watch.guidance.arrivalShared` aren't added until Share arrival is decided.
- **Not built, and why:** Siri, Double Tap and the Action Button are watchOS features, and the Wear OS brief has no voice intents. Collections the phone alone can open aren't listed (the context carries no collection names; 31m). Moving from pin to pin with TalkBack on the map isn't built; 31i's pins keep their own labels.
- **Also:** the route overview's title moved into a stock `ListHeader` too, as a long name met the round edge.
- **Checked** on Wear OS 5 large and small round emulators against the native test server, standalone: Collections on home (it showed only after a relaunch until the list was read inside its destination rather than captured when the nav graph was built), the user's and Maya's shared collection, its map and places, Amélie's from the Coffee category with hours, the week, Call opening the dialer with the number, Save to a collection (a `PUT` with the place added) and the confirmation, Directions, three transit choices with bullets and arrival chosen with a tap, a drive with the walk left out, walking choices with *via* from a debug fixture, a map pin opening its page, and the route choices' TalkBack labels from the accessibility tree. Unit tests for the page's wording, hours and lookup, the save bodies, the collections, the route choices and the chosen route's Start. **Not run:** a call on a cellular watch, TalkBack driven by hand.

### 31n on Wear OS

On `feature/watchos-wearos-31n` (2026-12-12), merged with *Server as built (31n)*, sharing `:core` `lib/outdoors/` with iOS (see *31n* under *iOS as built*).

- **The map.** `MapCanvas` always draws the manifest's `watch-*` variant (the style picker went to PAR-457 on 2026-12-13). *Map options* is a stock `FilledTonalIconButton` at the start edge, mirroring Recentre, with *Save this area* stacked above it and inset 24 dp where the face narrows; it opens tonal buttons for *Mark location*, *Record my path* / *Stop recording* and *Retrace my path*. `AltimeterStore` reads the pressure sensor's altitude while the map is open, offset at the first reading by the last fix's MSL altitude, for marks. `--es altitude` sets it on emulators.
- **Marked locations.** Touch and hold marks where the watch is with the `CONFIRM` haptic and selects its flag pin; the page has the date, coordinates, the distance with the Material `navigation` icon turned to the bearing (E9), the height, Delete, and Directions as the `EdgeButton`. Sealed in the watch's `SecureStore` and flushed to the phone (`AddMarkedLocation`) when it comes into reach; the phone files them into a sealed `user-e2ee` *Marked locations* collection (`WatchMarkedLocations`), as on iOS.
- **Backtrack.** `BacktrackStore` records fused fixes (5 s, 10 m) under its own `location` foreground service (`BacktrackService`, *Recording your path* with Stop), sealed, and draws them dashed on the map. *Retrace* starts `WatchGuide.startRetrace`: no claim, no hand-off and no server reroute, back-to-route offline. It also starts by itself when the watch guides a walk mostly on paths and tracks.
- **Elevation.** E8 `ElevationProfile`: a `Canvas` area in `primary` at 30 %, a 2 dp line at your position on the trip page, two labels; with the climb line on the route overview and *to the top* during guidance.
- **Trails** joins search after the eight categories; `TrailSummary` on `Place` gives *8.0 mi · ↑ 459 ft*.
- `ActionRow` moved from the place page to `components/Lists.kt` for the new screens.
- **Checked** on Wear OS 5 large and small round emulators against the test server's real fixtures: Outdoors in feet with contours and the height, options, touch and hold and the marked page, Trails (trailhead, route with and without a climb), the walking profile and the trip page with *2.5 mi to the top*, and Backtrack: a replayed walk recorded and drawn, then retraced in airplane mode (*Turn left* in 500 ft, the turn, *Back to start*, arrival). On large round one ANR came as Retrace started 2 s after airplane mode was switched on, with the main thread waiting on system_server while creating the guidance service and the host at a load average over 100; with airplane mode on 20 s earlier, small round had none. Unit tests: 663 `:core`, 2141 `:app`, 112 `:wear`, all passing, new ones covering the style choice and trip rule, the profile and its parsing, Backtrack recording, simplification, bends and the guided segment, marks and their flush, trail text and the phone's save path. **Not run:** a paired phone, the barometer on hardware, Wear OS 7.

### Mixed-mode trips on Wear OS

On `t3/wear-mixed-mode` (2026-12-21), from `t3/drive-and-watch`. Trips whose segments change mode, checked against the phone's guidance (14e handoffs, 14g stages) and the planner, then the gaps built. The Apple Watch is not covered here.

The trip types are the planner's (`tripType`): transit with walks (`transit`, `transitWalking`), transfers, `transitBike`, `transitBikeShare`, `transitScooter`, `parkAndRide`, `transitRideshare`, `bikeshare`, `scootershare`, and a drive or ride that starts with the walk to a located vehicle or ends with a walk from where it parks (`driving` / `cycling` with walks). Rideshare and shared vehicles aren't guided on the phone either; the watch plans them under Transit like the rest but has no unlock or dock flow beyond the handoff card.

| Capability | Walk + transit + walk, transfers | Bike + transit | Park and ride | Walk to the car, park and walk |
|---|---|---|---|---|
| **Planned on the watch** | Yes, before and after | Before: planned under Transit, shown as bullets only. **After:** *Transit and bike* on the choice | Before: bullets only. **After:** *Park and ride* on the choice | Before: never offered (the watch sent no parking preference and no vehicles). **After:** sends `useKnownParkingLocations`, `useKnownVehicleLocations` and the user's active located vehicles, as the phone does |
| **Handed over from the phone** (take-over, `handoff`) | Before: walks only, no stages. **After:** stages, live departures and the get-off tap (`plan` on each segment) | Same as left | Same as left, plus the park card | Before: no cards. **After:** cards, from the segments' modes alone if the plan is missing |
| **Mirroring the phone** | Stages, yes | Yes | Before: the phone's handoff card never reached the watch. **After:** `handoff` in `WatchGuidanceState` | Same as left |
| **Instructions, taps, voice per mode** | Yes (14g stages, per-mode cadence) | Yes | Before: no card, no tap, nothing spoken at the change. **After:** 14e's card on the turn page with the next mode's icon and Go, spoken (`handoffText`) and one 250 ms tap | Same as left |
| **Rerouting** | Before: a ride without stages (a restored or handed-over trip) off its line asked `/directions/reroute` in `transit` every 10 s. **After:** rides are never rerouted (`canReroute`, now in `:core`) | Walks and rides reroute in their own mode; the rest of the trip is kept | Same | The walk reroutes walking, the drive driving; the rest kept |
| **ETA** | Before: the plan's durations, so waiting for a late run didn't move it. **After:** the run's own (live) arrival plus the plan after it (`rideRemainingSeconds`) | Same | Same | Plan durations, as the phone |
| **Progress** | Before: restarted at 0 % after a reroute dropped the segments behind. **After:** counts the whole trip (`tripPercent`) | Same | Same | Same |
| **Map camera** | Per segment mode (`travelModeAt`), unchanged | Same | Same | Same |
| **Watch face (ongoing / Live Update)** | Stage headline, unchanged | Same | Before: the distance at the change. **After:** the card's words, then the destination | Same as left |
| **After a kill** | Before: the trip came back without its stages (walks only). **After:** the plan's segments are sealed with the trip (`plans`, `travelled`) and stages, live departures and cards return | Same | Same | Same |

- **`:core`.** `WatchHandoff` and `Handoff.toWatch` beside `WatchGuidanceState`; `watchCue` taps once for a handoff; `handoffSegment(NavSegmentInput)` for a route with no plan segments; `rideRemainingSeconds` in `TransitProgress`; `timelineSegments` reads stored planner segments back; `planSegment` / `planSegments` carry them on `/parchment/route` (`plan`, above) and in the saved trip; `canReroute` and `serverRouteMode` moved from the phone's `RerouteService`; `Vehicles` moved from `:app` (`lib/vehicles/`).
- **Watch session.** `GuideTrip.planned` (segments that line up with the inputs) feeds stages and handoffs. Each tick on the route runs the phone's `dueHandoff` / `handoffTransition` with `slowDuration`; Go on the card settles it. A reroute splices the plan's segments as the phone does (`spliceReroute`) and adds what it dropped to `travelled`.
- **Phone.** `WatchGuidanceBuilder` sends the phone's handoff card; `WatchLinkService` sends `plan` with the route.
- **Planning.** `RoutePlan.tripType` is set when the trip mixes modes the picker doesn't name (not walking, cycling, driving, transit or transit with walks); the choice shows `directions.tripTypes.*` before its bullets and TalkBack reads it. The vehicle list is fetched from `GET /vehicles` at most every 5 minutes; walking plans send none.
- **Test server.** `--multimodal` adds trips cut from the recordings: the 11 then the 16 with a 5-minute transfer across the street, a bike to the 11, and a walk to the car, the drive, and a walk from a car park.
- **Checked** on a Wear OS 5 large round emulator (`wear-mixed-mode`) against the test server with `--offline --multimodal`, mock GPS from the shell's test provider, the watch guiding alone: the three transit choices labelled (*Park and ride*, *Transit and bike*); the transfer trip end to end (walk and countdown to the 11, live 2 min late, *Get off at Church & 23rd St* counting stops, *Get off now*, the walk across to the 16 with its own countdown, the 16, the walk, arrival); park and ride end to end (*Park, then walk 1 min to Parkwood Station* with Go, the same words on the ongoing activity, a 250 ms tap, the 501, the get-off pulses, arrival); walk to the car and park and walk (*Get in your car, then drive 6 min to Car park*, *Park, then walk 3 min to Discovery Place Science*, the walk on to arrival) with *Voice and taps*, each prompt taking audio focus as `USAGE_ASSISTANCE_NAVIGATION_GUIDANCE`; a force-stop at the stop and reopening (the 11 and its live countdown back, *Arrive 12:07 AM* following the late run and the timed transfer where the plan's own sum said 11:59). Unit tests cover the handoff card, its words, tap and Go, a route with no plan segments, a reroute on the walk keeping the trip and its progress, no reroute on a ride, the ride-aware arrival, restore with stages, the plan carried on the route, trip-type labels and the mirrored card.
- **Not run:** a paired phone (mirroring and hand-off with `plan` are unit-tested only), bike + transit and bike share end to end on the emulator (planned and labelled only; the stages and the *Lock up your bike* card share the code paths above), Wear OS 7's Live Update, voice heard through headphones.
- **Left as they are:** the walk to a stop shows the stop countdown rather than turns, as on the phone (14g). The phone's own arrival still uses the plan's durations; `rideRemainingSeconds` is in `:core` for it. A bike carried onto a ride gets no card (`dueHandoff` leaves stops to transit stages, as the phone does).

## Decisions for the user

1. **Minimum Wear OS:** 5 (API 34, proposed) or 4 (API 33, a few more older watches, more testing).
2. ~~**Standalone in the stores.**~~ **Decided (2026-12-11): standalone.** The apps must work without a phone on Wi-Fi or LTE; 31j makes it true.
3. **Passkeys on Wear OS** through Credential Manager, later: needs the server's WebAuthn relying party to accept the Wear app's origin.
4. *Replaced by 8.*
5. ~~**Apple's basemap on the watch.**~~ **Decided (2026-12-20): no map on the Apple Watch,** neither MapKit nor the server's tiles.
6. **Leave by notifications on the watch:** off by default (proposed) or on.
7. **Paying for the renderer (31i, 31l).** `parchment-render` is a new always-on service: CPU rendering at about 40 ms a tile with WebP on one vCPU (S1, arm64), so 4 vCPUs render about 75 uncached tiles a second, plus 40 GB of disk cache and pre-rendering after each style or data update. OK to add it to production, and on what hardware? (A GPU host renders several times faster but costs more.)
8. ~~**Friends and private places away from the phone (31m).**~~ **Decided (2026-12-13): (b), synced automatically over the paired link and on by default,** with a switch on the phone. A lost watch that stays offline keeps read access until the keys are reset.
9. **Cellular data:** tile packs on Wi-Fi only (proposed) or on cellular too; the map itself and the route corridor always load on cellular within their caps. Do you want a *Use cellular data for maps* switch, and its default?
10. **Hand-off defaults (31k):** the watch takes over walking and cycling when the phone is left behind, but not driving (proposed, as Google's auto-launch); and Start on the watch guides on the watch for walking and cycling, on the phone for driving and transit.
11. **Routing with no connection:** accept that the watch can't plan new routes offline (Google plans only driving offline, Apple every mode), or plan a later phase bringing 21c's street packages and local routing to the watch (walking and cycling only, and large).
12. ~~**Share arrival (31o).**~~ **Decided (2026-12-13): the phone sends it,** through its own location sharing; the watch only asks, and never tracks or shares location for it.
13. **Heading-up map:** north-up with a heading cone (proposed for 31i, as Apple's watch) or a heading-up mode too (as Google's), which rotates the raster labels with the map. *Built for guidance on Wear OS (2026-12-20):* guidance's map page follows heading up by default with north up a tap away, as Google Maps on the watch; the free map (31i) stays north up until this is decided.
14. **Contours everywhere (31n):** global contours from Mapterhorn's DEM cost Barrelman disk and import time (to be measured); start with North America and Europe, or go global at once?

## References

- watchOS: [What's new in watchOS 26](https://developer.apple.com/watchos/whats-new), [WWDC25 What's new in watchOS 26](https://developer.apple.com/videos/play/wwdc2025/334/), [WatchConnectivity](https://developer.apple.com/documentation/watchconnectivity), HIG [Designing for watchOS](https://developer.apple.com/design/human-interface-guidelines/designing-for-watchos), [Complications](https://developer.apple.com/design/human-interface-guidelines/complications), [Live Activities](https://developer.apple.com/design/human-interface-guidelines/live-activities).
- Wear OS: [What's new in Wear OS 6](https://android-developers.googleblog.com/2025/05/whats-new-in-wear-os-6.html), [Material 3 Expressive for Wear OS](https://android-developers.googleblog.com/2025/08/introducing-material-3-expressive-for-wear-os.html), [Wear OS 7 features](https://developer.android.com/training/wearables/versions/7/features), [Authentication on wearables](https://developer.android.com/training/wearables/apps/auth-wear), [Ongoing activities](https://developer.android.com/training/wearables/ongoing-activity), [Live Updates on Wear OS](https://developer.android.com/training/wearables/notifications/live-updates), [Tiles](https://developer.android.com/training/wearables/tiles), [Migrate tiles to widgets](https://developer.android.com/training/wearables/widgets/migration), [64-bit requirement](https://android-developers.googleblog.com/2026/04/get-your-wear-os-apps-ready-for-64-bit-requirement.html).
- MapLibre: [maplibre-native#12, watchOS support (won't fix)](https://github.com/maplibre/maplibre-native/issues/12).
- Apple Maps on Apple Watch: [Get directions](https://support.apple.com/guide/watch/get-directions-apdea7480950/watchos), [Find places](https://support.apple.com/guide/watch/find-places-apd84d3c42db/watchos), [Use offline maps](https://support.apple.com/guide/watch/use-offline-maps-apd0111bf788/watchos), [Waypoints](https://support.apple.com/guide/watch/view-and-add-waypoints-apd4d10b939e/watchos), [Backtrack](https://support.apple.com/guide/watch/use-backtrack-to-retrace-your-steps-apd25bfcec3f/watchos), [Apple Maps hikes and topographic maps (2024)](https://www.apple.com/newsroom/2024/09/apple-maps-introduces-new-ways-to-explore-the-world/), [watchOS 26 feature availability](https://www.apple.com/watchos/feature-availability/), [Creating independent watchOS apps](https://developer.apple.com/documentation/watchos-apps/creating-independent-watchos-apps), TN3135 *Low-level networking on watchOS*.
- Google Maps on Wear OS: [Use Google Maps on your Wear OS device](https://support.google.com/wearos/answer/6056852), [Offline maps on Pixel Watch](https://support.google.com/googlepixelwatch/answer/15395290), [Standalone Wear OS apps](https://developer.android.com/training/wearables/apps/standalone-apps), [Network access on Wear OS](https://developer.android.com/training/wearables/data/network-communication).

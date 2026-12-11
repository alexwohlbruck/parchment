# Native app parity

The iOS (`ios/`) and Android (`android/`) apps ship the same features with the same behaviour and copy. They differ only in platform idiom.

## How a feature is built

1. **One spec, two builds.** Each feature starts as a spec in `features/`, written from the web code. Both platforms build from that same spec at the same time.
2. **The spec lists:**
   - states and behaviour
   - exact copy strings
   - the API calls involved
   - which web files it clones
   - the acceptance checks
   - the screenshots to take, under the same file names on both platforms
3. **Design.** iOS follows Apple's [Human Interface Guidelines](https://developer.apple.com/design/human-interface-guidelines), with Liquid Glass. Android follows [Material 3](https://m3.material.io), including the Expressive updates. Use native components first.
4. **Idiom differences are allowed only when the guidelines call for them.** Each one is recorded in the spec's "Platform differences" section.
   - **Clone behaviour and content, not the web's look.** Present each screen the way the platform's own apps do: Apple Maps and the system apps on iOS, Google Maps and Material 3 on Android. Use system typography (no web display fonts), system buttons, lists and sheets. Don't copy the web's custom chips, tiles and card styles where the platform has an idiom for the same thing.
   - **Strings come only from the web's i18n files** ([00b](features/00b-i18n.md)). Add new strings to `web/src/lib/i18n/*.json`; the platform string files are generated and never edited by hand.
   - **Motion and colour** follow [00c](features/00c-motion-and-color.md): real navigation transitions (no crossfades between screens), predictive back on Android, and every Android colour from the theme so Wallpaper tints everything.
   - **Density follows the web.** The web's lists are compact, and both apps should be too. Use each platform's minimum touch target as the row height for compact lists: 44 pt on iOS and 48 dp on Android. Don't use Material's 56–72 dp `ListItem` defaults unless the web's row is that tall. Icon sizes come from the web's `ItemIcon` size, not the platform default.
5. **Design pass when the feature works.** Screenshot every screen and state (light, dark, loading, empty, error) and compare each with Apple Maps on iOS or Google Maps on Android. Measure spacing, sizes and alignment in the shots, fix what's off, then shoot again. A feature isn't finished until this pass is done.
6. **Parity review before merging.** Compare the two sets of screenshots side by side and run the acceptance checks on both apps. A feature isn't done until both pass.

## Native-only features

A feature may exist only in the apps when the web platform can't do it at all, not because the web hasn't built it yet. Such a feature:

- is marked *(native only)* in its spec's title and in the table below, with the reason the web can't do it
- still ships on iOS and Android together, with the same behaviour and copy. Parity between the two apps applies in full.
- takes every string from the web's i18n files (00b), even though the web doesn't use them
- lists in *Platform differences* what the web shows instead, if anything

| Feature | Spec | Why the web can't |
|---|---|---|
| Location recording | [18d](features/18d-location-recording.md) | Browsers give a page location only while it's open and visible; there is no background location on the web |
| CarPlay and Android Auto | [14h](features/14h-carplay-android-auto.md) | A web page can't run on a car's head unit; CarPlay and Android Auto take only native template apps |
| Platform integrations: 23a predictive back, 23b Live Activities, 23c live notifications, 23d and 23i widgets, 23e shortcuts and intents, 23f opening locations and share targets, 23h more system hooks, 23j deep links (all specced) | [23](features/23-platform-integrations.md) | A page can't post lock-screen activities or notifications, add widgets, register intents, shortcuts or tiles, or receive `geo:` links and share-sheet items; predictive back has no web counterpart |

Native-only *capabilities* inside a shared feature (guidance in the background and the on-device guidance voice, 14e; sharing after the app is closed, 20e) aren't listed here. Their specs record them under *Platform differences*.

## Features

| # | Feature | Spec | iOS | Android |
|---|---|---|---|---|
| 0 | App shell | [00-shell](features/00-shell.md) | done; launch screen built | done; launch screen built |
| 1 | Auth | [01-auth](features/01-auth.md) | done | done |
| 0b | Strings and translation | [00b-i18n](features/00b-i18n.md) | done | done |
| 0c | Motion and dynamic colour | [00c-motion-and-color](features/00c-motion-and-color.md) | done | done |
| 2 | App layout skeleton | [02-layout](features/02-layout.md) | done | done |
| 3 | Basemap, phase A | [03-basemap](features/03-basemap.md) | done | done |
| 4 | Basemap, phase B (engine) | [04-basemap-engine](features/04-basemap-engine.md) | in progress | in progress |
| 5 | Plan view | [05-plan-view](features/05-plan-view.md) | done | done |
| 6 | Terrain and 3D roads | [06-terrain](features/06-terrain.md) | done | done |
| 7 | Engine hookups | [07-engine-hookups](features/07-engine-hookups.md) | done | done |
| 8 | 3D bridges and tunnels | [08-decks](features/08-decks.md) | done | done |
| 7b | Building shading | [07b-shading](features/07b-shading.md) | done | done |
| 7c | Globe and 3D objects | [07c-globe-and-objects](features/07c-globe-and-objects.md) | done, with landmarks | done, with landmarks (engine `…-terrain.22`–`24`) |
| 9a | Item icons | [09a-item-icons](features/09a-item-icons.md) | done | done |
| 9b | Accent colour | [09b-accent-colour](features/09b-accent-colour.md) | done | done |
| 9 | Map style and layers | [09-layers](features/09-layers.md) | done | done |
| 10 | Place detail | [10-place](features/10-place.md) | done | done |
| 10b | Place widgets and reviews | [10b-place-widgets](features/10b-place-widgets.md) | done | done |
| 10c | Place booking and listings | [10c-place-booking](features/10c-place-booking.md) | done | built: booking card, plan chips, hotel prices, Mangrove review writing (signer not run live), listings and picker; design pass shot |
| 10d | Map context menu (long press and right-click) | [10d-map-context-menu](features/10d-map-context-menu.md) | built: Dropped Pin card, pointer menu, VoiceOver action (hidden items wait for their features) | built: sheet, pointer menu, TalkBack action (hidden items wait for their features) |
| 10e | Map tools: Measure, Circle, Travel time | [10e-map-tools](features/10e-map-tools.md) | built: Measure, Circle, Travel time (Clipper2 bands), crosshair and placing button, Measure submenu, Save to canvas and Export | built: Measure, Circle, Travel time (JTS bands), crosshair and placing button, Measure submenu, live drags on an overlay, Save to canvas and Export |
| 11 | Settings | [11-settings](features/11-settings.md) | done | done |
| 11b | Settings sync | [11b-settings-sync](features/11b-settings-sync.md) | done | done |
| 11c | Settings: remaining pages (Connections, Integrations, System integrations, Users & Roles, Developer) and a section check of the built pages | [11c-settings-pages](features/11c-settings-pages.md) | built: every page and editor, debug-only Developer, section fixes (admin writes covered by the fixture and tests only) | built: every page and editor, debug-only Developer, section fixes (admin writes covered by the fixture and tests only) |
| 12 | Search | [12-search](features/12-search.md) | done | done |
| 12b | Search filters | [12b-search-filters](features/12b-search-filters.md) | done | done |
| 13 | Library: identity and encryption | [13-library](features/13-library.md) | done | done |
| 13a | Data layer and realtime | [13a-data-layer](features/13a-data-layer.md) | done | done |
| 13b | Collections | [13b-collections](features/13b-collections.md) | done | done |
| 13c | Saving places | [13c-saving-places](features/13c-saving-places.md) | done | done |
| 13d | Recents | [13d-recents](features/13d-recents.md) | done | done |
| 13e | Routes and trips | [13e-routes-trips](features/13e-routes-trips.md) | done | done |
| 13f | Layers and canvases | [13f-layers-canvases](features/13f-layers-canvases.md) | done | done |
| 13g | Sharing | [13g-sharing](features/13g-sharing.md) | built: share sheet, shared-with-me with sharer avatar, private keys from envelopes, rotation on remove, privacy switch for collections and canvases (server flows covered by tests only) | built: share sheet, friend key pins, shared-with-me with sharer avatar, private keys from envelopes, rotation on remove, privacy switch for collections and canvases (server flows covered by tests only) |
| 13h | Public links | [13h-public-links](features/13h-public-links.md) | built: collection, route and canvas links, public views signed in or out, universal links (owner flows covered by tests only) | built: collection, route and canvas links, signed-out shared views, App Links (owner flows covered by tests only) |
| 13i | Key management | [13i-key-management](features/13i-key-management.md) | built: rotation, device transfer both ways (VisionKit scanner, biometric gate), reset, refresh offer after deleting a passkey (server flows covered by tests only) | built: rotation, device transfer by QR (code scanner, biometric gate), reset, refresh offer after deleting a passkey (server flows covered by tests only) |
| 14 | Directions | [14-directions](features/14-directions.md) | done | done |
| 14b | Trip detail | [14b-trip-detail](features/14b-trip-detail.md) | done | done |
| 14c | Transit trips | [14c-transit-trips](features/14c-transit-trips.md) | done | done |
| 14d | Stops and route preferences | [14d-stops-and-preferences](features/14d-stops-and-preferences.md) | done | done |
| 14e | Guidance | [14e-guidance](features/14e-guidance.md) | built, with its own neural voice (iOS only, see *Platform differences*); live timeline and fixed sheet framing respecced and built; device checks open | done; design pass shot; live timeline and fixed sheet framing respecced and built; device checks open |
| 14f | Guidance extras | [14f-guidance-extras](features/14f-guidance-extras.md) | built (painted lanes on) | built (planner plans and painted lanes) |
| 14g | Transit guidance | [14g-transit-guidance](features/14g-transit-guidance.md) | built, leftovers done; design pass shot on real plans (vehicle question not shot); live timeline is 14e's | built; live timeline is 14e's (was a compact rail list) |
| 14h | CarPlay and Android Auto (native only; phases 14h-a–14h-c) | [14h-carplay-android-auto](features/14h-carplay-android-auto.md) | 14h-a–14h-c built; car app, Dashboard and guidance run in the Simulator's CarPlay window (dark shots); cluster needs the CarPlay Simulator app and the entitlement | 14h-a–14h-c built and unit-tested (cluster session, offers in the car); DHU blocked on emulators (Android Auto is a stub there); Play car review pending |
| 17 | Canvas editor (phases 17b–17f in one spec) | [17-canvas](features/17-canvas.md) | 17b–17d built: canvases on the map, stack, autosave with the offline queue, inspect, legend, export, map appearance; drawing with the tool bar, handles, lift and mark menu, mark page, style popover, keys and undo; Route and Travel time; Add menu, pickers, data sources, file and link import, layer settings, attribute table; `/c/` public links. Private canvas, offline save and style reload not run | 17b–17f built: drawing with the mark page, style options, lift and mark menu and keys; Route and Travel time; Add menu, pickers, data sources, file and link import, layer settings, attribute table; `/c/` links. Offline save, style reload and frame stats checked; private canvas not run |
| 18 | Timeline | [18-timeline](features/18-timeline.md) | built: range, presets, chart, totals, day list, map layers, credentials in memory (signed-in requests covered by tests only) | built: range, presets, chart, totals, day list with sticky day headers, map layers, credentials in memory (signed-in requests covered by tests and a fixture only) |
| 18b | Place visits | [18b-place-visits](features/18b-place-visits.md) | built: Overview row, pushed visits list, opens Timeline on a day (request covered by tests only) | built: Overview row, Visits tab, opens Timeline on a day (request covered by tests and a fixture only) |
| 15 | Transit (phases 15–15g in one spec) | [15-transit](features/15-transit.md) | 15, 15b, 15c, 15d, 15e built and checked; 15f bullets and taps built (deck view stays flat); 15g built: isolation, drawn routes, path and trip-leg stations, board fade, trip line above the network (geometry override open) | 15, 15b, 15c, 15d, 15e built; 15f built (deck view stays flat: Portolan's heights barely clear the terrain); 15g built (ferry lanes unboosted) |
| 16 | Street view | [16-street-view](features/16-street-view.md) | 16 built (pegman drawn as a view under a lifted selected pin; the peek grows into street view and back; light status bar over imagery) | 16 built (map inset square-cornered; the peek grows into street view by a hand-built container transform) |
| 16b | Photorealistic 3D | [16b-photorealistic-3d](features/16b-photorealistic-3d.md) | Mesh drawn by the fork's `mesh-3d` layer over Hybrid and Aerial; editor, gate, credits and Google mark built; checked on a fixture tileset (production's Google key is not configured) | Same as iOS |
| 18c | Undo and redo history | [18c-history](features/18c-history.md) | built: 50-change stack, Redo on the banner, ⌘Z / ⇧⌘Z through the Edit menu, scopes; every library change has a Redo | built: 50-change stack, Redo on the snackbar, Ctrl+Z / Ctrl+Shift+Z / Ctrl+Y and the shortcuts helper, scopes; every library change has a Redo |
| 18d | Location recording (native only) | [18d-location-recording](features/18d-location-recording.md) | built: Always flow with no sheet, visits, significant changes and GPS routes, sealed buffer, uploads straight to Dawarich, Behavior section (device checks open; no `CLMonitor` yet) | built: shared Always flow with Play's disclosure, activity transitions, stay geofence, coarse fixes and a `location` service for routes, sealed buffer (account v2, with v3's friends tables), uploads straight to Dawarich, Behavior section (device checks open) |
| 19 | Ask (phases 19–19e in one spec) | [19-ask](features/19-ask.md) | 19 built: access and locked states, dashboard tile, the search field's Ask row and Return on a question, streamed conversation (trace, answer with mentions, place cards, quotes, sources, More nearby, follow-ups, Stop, Try again), cited places and reach on the map; 19b's Ask about this place. Checked against a stand-in stream citing production places (no live model). 19b built: Find on the web, drafts, a lone web-found place opening, Not on the map yet (text only), the composer raising the sheet, the word-by-word reveal; checked on a stand-in stream. 19c built: proposed trips planned through Directions with the trip card, saved-route card, canvas row and archive sync. 19d built: saved conversations (e2ee blob), Home's grouped list, Ask recents, Settings → Ask with usage. 19e built: Connect OpenRouter through the system web authentication session, hosted server only (not run live) | 19 built: access and locked states, dashboard tile, the search field's Ask row and Enter on a question, streamed conversation (trace, answer with mentions and the word reveal, place cards, More nearby, sources, follow-up chips, Stop, Try again), cited places and reach on the map. 19b built: Ask about this place, Find on the web, drafts, a lone web-found place opening, Not on the map yet (text only). 19c built: proposed trips planned through Directions with the trip card, saved-route card, canvas row and `archived`. 19d built: saved conversations (e2ee blob), Home's grouped list, Ask recents, Settings → Ask with usage. 19e built: Connect OpenRouter through a Custom Tab and the App Link back, the pending verifier kept across process death, hosted server only. Checked on a stand-in stream citing production places (no live model); 19c, review quotes and the OpenRouter round trip not run live |
| 20 | Lookout, friends and vehicles (phases 20–20g in one spec) | [20-lookout](features/20-lookout.md) | built: 20–20g, friends and trackers as annotation views, background sharing on 18d's Always flow (signed-in flows covered by tests and fixtures only) | built: 20–20g, friend and tracker plates as Compose views over the map, sharing in 18d's `location` service (sticky with background location, boot restart), Stop sharing in the notification (signed-in flows covered by tests and fixtures only) |
| 20h | Devices, primary device and on-demand location | [20h-devices-on-demand-location](features/20h-devices-on-demand-location.md) | built: registration, sealed own reports, Devices tab and detail, primary-only broadcaster, requests and live mode, on-request friends, the setting, request answering while running, device plates on the map with the Friends layer and Show on map; Location Push and Notification Service extensions built but off until the entitlement (`PARCHMENT_LOCATION_PUSH`) | built: the same, plus FCM `locate`/`look`/`shares` and the deferred `location` service, off until `google-services.json` exists; device plates on the map with the Friends layer and Show on map |
| 21 | Offline maps (phases 21b–21f in one spec) | [21-offline](features/21-offline.md) | 21b built: Offline maps page and Save an area, engine packs over region styles, background `URLSession` packages, continued-processing task, glyphs saved once per device, expiry, timetable refresh; a 1 km area downloaded through production tiles and drawn with the network gone. 21c–21d built: the offline engine (place index, timetable, stop board, street router, RAPTOR, trips), search, place pages, departures, directions and the reroute fallback, checked on stand-in packages with the API unreachable (no real package fetched). 21e built: bookmark, canvas rename and delete, and route delete writes queue offline, with the status chip, Pending changes sheet and failure banner (sheet not run live). 21f built: tiles along the road ahead preloaded into the ambient cache during guidance, skipped offline and in Low Data Mode (not run live) | 21b built: Offline maps page and Save an area, engine packs, `dataSync` worker, glyphs once per device. 21c–21d built: the offline engine, search, place pages, departures, directions and the reroute fallback from saved areas. 21e built: bookmark, route and canvas writes queue offline, with the status chip, Pending changes sheet and failure toast with Review (sheet not run live). 21f built: tiles along the road ahead preloaded into the ambient cache during guidance, skipped offline and under Data Saver (not run live) |
| 22 | Friends: crypto, revocations, People layer | [22-friends](features/22-friends.md) | built: ECIES v2 and every vector, pins in `friends:pins`, queued revocations, People layer drawn and in the Add menu | built: ECIES v2 byte for byte with the web and every vector, tamper tests, pins in `friends:pins` with statuses, queued revocations, People layer drawn and in the Add menu |
| 23 | Platform integrations (native only; phases 23a–23f, 23h, 23i, 23j) | [23-platform-integrations](features/23-platform-integrations.md) | 23w built: App Group, shared Keychain, `ParchmentKit`, snapshot wiped on sign-out. 23b built: transit Live Activities with bullets, countdowns, stops left and progress, a departure countdown from departure rows, Watch and CarPlay sizes (local only, no push). 23d built: Departures, Trip time and Directions home widgets with pickers. 23e built: App Shortcuts, Control Center buttons, Spotlight entities, a directions donation. 23f built: universal links for every routed path, Apple Maps routing requests, the share extension queueing saves for the app. 23h built: Home Screen quick actions, routes, canvases and recent searches in Spotlight, map files into a new canvas (KMZ too), Handoff, directions to a contact, a Visual Intelligence query (device SDK only), an Icon Composer icon. Activities, widgets, the Shortcuts page and the departures snippet shot on fixtures; StandBy, Watch, CarPlay, Spotlight UI, controls, universal links and the share extension against a server not run; Handoff, Visual Intelligence and signed-in file and contact flows not run. 23i by Leave by, Nearby departures, Line status, Want to go, Friends, Around you (the app's snapshotter maps) and Your week, all fed by the app through the App Group, with line bullets lettered as the stop page does. 23e built: App Shortcuts, Control Center buttons, Spotlight entities, a directions donation. 23f built: universal links for every routed path, Apple Maps routing requests, the share extension queueing saves for the app. Activities, widgets, the Shortcuts page and the departures snippet shot on fixtures; StandBy, Watch, CarPlay, Spotlight UI, controls, universal links and the share extension against a server not run. 23j built: the Maps-style link format (`/dir`, `/search`, `/place`, `/@`) through `LinkFormat` against the shared table, `/dir` and `/@` in the AASA, widget and shortcut directions as `/dir` links, unknown links opening the map with a notice, banners tap to dismiss | 23a built: one `rememberPredictiveBack` for sheets, panels, search, router pages (the route beneath previewed) and dialog roots; no handler at the root or in guidance. 23c built: segments, points, tracker and flag, stops or distance chip, self-ticking countdown chip, a drawn segment bar below API 36, and *Count down on Lock Screen* on departure rows (local only). 23d built: Departures, Trip time and Directions home widgets on one WorkManager job, setup screen, previews. 23e built: Search, Directions and frequents shortcuts, Add to Home screen, Directions home tile. 23f built: App Links for every routed path, `geo:`, Google and Apple Maps links through the new `GET /places/resolve-link`, the Save to Parchment share sheet and Direct Share. 23h built: picture-in-picture guidance with End and Mute, AppSearch system search wiped on sign-out, *Search in Parchment*, map files into a new canvas, directions to a contact, brand adaptive icon with a themed layer. Notifications, chips, widgets, tile, shortcuts and the signed-out share sheet shot on fixtures (API 36 and 35); signed-in flows and in-app back gestures not run live; PiP actions row and signed-in file and contact flows not run |. 23i built: Leave by, Nearby departures, Line status, Want to go, Friends, Around you (snapshotter maps with overlays drawn in) and Your week on the one WorkManager job, replacing 23d's three widgets. 23e built: Search, Directions and frequents shortcuts, Add to Home screen, Directions home tile. 23f built: App Links for every routed path, `geo:`, Google and Apple Maps links through the new `GET /places/resolve-link`, the Save to Parchment share sheet and Direct Share. Notifications, chips, widgets, tile, shortcuts and the signed-out share sheet shot on fixtures (API 36 and 35); signed-in flows and in-app back gestures not run live. 23j built: `parchment://` and the Maps-style link format through `LinkFormat` and `RoutePath` against the shared table, unknown links opening the map with a notice, controls below the *Continue* offer, notices on sign-in |
| 24 | Adaptive layouts, input and accessibility (phases 24a–24f in one spec) | [24-adaptive-input-accessibility](features/24-adaptive-input-accessibility.md) | 24a built: labels and actions, the map as elements with rotors, Dynamic Type to AX5 with caps, Reduce Motion, Reduce Transparency, Increase Contrast tint, guidance and status announcements, Voice Control names, contrast tests, audit UI test passing at default and AX5 (route line, clusters and pin Save not built; data screens not audited). 24b built: Apple Maps' bottom-leading floating card with peek, half and full, map padding following it, top-trailing controls with the zoom capsule and its synced setting, Layers popover, Settings list and detail, every orientation (Split View and Stage Manager not shot). 24c built: the hotkey table as Map and Navigation menus, `/`, Esc chain, ⌘D to the place, hover and tooltips, trackpad pan, wheel zoom and modifier drags on the map (key delivery, overlay, menu bar, hover and gestures not run: the simulator dropped synthetic keys). 24f built: ⌘K palette in its own window with commands, Frequent, contextual place commands, arguments, pages, settings search and the Search command's places, recents and Ask; shot light and dark. 24d n/a; 24e specced. 24e built: the guidance dash on regular width (banner column, floating guidance card with the live timeline, roomy sizes, camera framed beside the column), drive, walk and transit shot in both orientations. 24d n/a | 24a built: pane titles and expand/collapse on sheets, the map as TalkBack elements with zoom, pan and locate actions, move actions on stops, count announcements, muted guidance prompts announced, 200 % text re-flow and caps, 4.5:1 secondary text and the system contrast level, ATF checks passing on phone (1× and 2×) and tablet. 24b built: the floating bottom-start sheet on medium and expanded (no rail), zoom control and setting, large list-detail Settings, freeform resizing without recreation. No live TalkBack walk. 24c built: the shortcut table in Meta+/'s helper (Map and Navigation), Ctrl shortcuts that work while typing, `/` and Esc, focus rings on map controls, tiles and the focused map (arrows pan, Shift+arrows turn and tilt), hover names on icon buttons, right-click and long-press menus on library rows, Ctrl+drag and Shift+drag on the map, wheel scrolls that never resize sheets, the cursor in search at a keyboard launch. 24f built: the Ctrl+K palette with the web's commands the app has, Frequent, place commands, arguments, search suggestions, settings search and Ask, with a Ctrl K keycap in the card; shot on a tablet emulator with fixtures (hover and right-click not shot: adb can't send them). 24d and 24e specced. 24e built: the guidance dash on medium and expanded windows, same as iOS, switching live with the window. 24d specced |
| 24g | Mac and laptops: Mac Catalyst app, Android laptops (Googlebook, Chromebook, desktop windowing) | [24](features/24-adaptive-input-accessibility.md) | built: a Mac Catalyst app ("Optimize Interface for Mac") on the fork's new `maccatalyst` slice, with Metal and the globe drawing. The menu bar has Edit → Find, View, a Go menu and Settings on ⌘,. Settings opens in its own window. There's a unified toolbar (panel, search, Directions, layers, locate), an 800 × 600 minimum, a card you can widen by its edge, and the page and card height restored. Live Activities, Control Center controls, location push, QR scanning, passkey AutoFill and location recording are left out or hidden. Not run: menus, toolbar, trackpad and passkey sign-in by hand (the Mac was locked; shots are the app's own window renders); "Designed for iPad" builds but needs a provisioning profile to launch. One map window only (see 24g *as built*) | built: desktop windows open at 1280 × 800 dp and resize to 280 dp and back keeping state. The cursor starts in search with a keyboard. Ctrl+K and Meta+/ work. The wheel zooms the map and scrolls sheets without resizing them. No picture-in-picture guidance on `FEATURE_PC`. Shot on a desktop-windowing emulator. Not run: right-click, touchpad gestures, a real ChromeOS device |
| 28 | Onboarding and account flows: onboarding, OAuth consent, view unavailable, feedback, data export, library import, audit gaps (phases 28a–28g) | [28-onboarding-and-account-flows](features/28-onboarding-and-account-flows.md) | 28a–28d and 28g built; onboarding shot light and dark (server flows covered by tests only); 28e export and 28f import specced, not built | 28a–28d and 28g built and unit-tested, not run on an emulator; 28e and 28f specced, not built |
| 25 | My location, weather and battery saver | [25-my-location-weather-power](features/25-my-location-weather-power.md) | built: weather chip and sheet, battery saver leaf (Low Power Mode), My location with the free-roam split, dot tap; design pass shot (air quality from a fixture: production sends none) | built: weather chip and sheet, battery saver leaf (Battery Saver), My location with an M3 split button, dot tap; design pass shot (air quality from a fixture) |
| 29 | About | [29-about](features/29-about.md) | built: sheet from the attribution button and account menu, Contributors and Open source pages, map credits from the style's sources, shared credits JSON | built: full-height sheet from the attribution button and account menu, Contributors and Open source pages, map credits parsed from source HTML, shared credits JSON |
| 30 | Dashboard tile status | [30-tile-status](features/30-tile-status.md) | built: offline saving bar, Ask thinking and answer ready, Lookout invitations and sharing, Timeline recording, library pending changes; Ask keeps running after leaving | built: same, with M3's wavy bar |
| P | Map performance: profile build, frame-rate cap, measurements | [perf](features/perf.md) | frame cap and camera trims done; engine blockers open | profile build, frame cap and camera trims done; engine blockers open |

## Parity review (2026-12-08)

The first systematic pass over every spec built on both apps: each spec's *as built* and *Platform differences* notes, a diff of the web i18n keys each app's code uses, the synced settings keys and defaults, and the code wherever those pointed at a gap.

**Fixed on iOS:**

- Guidance shows and speaks **Turn around** (14e banner precedence 3): `TurnAroundWatch` was ported but never run.
- Guidance that ends on its own after the last arrival opens the destination's place page, as End does; at a leg end it returns to the trip page.
- Transit guidance shows the station exit after a ride (`guidance.transit.after.exit`).
- Route preview shows the step count on the overview (`guidance.preview.steps`) and falls back to `guidance.preview.title`.
- The trip page's Share retries a link that failed to build, then says `directions.tripPage.shareFailed`, instead of spinning.
- A failed collection edit says `services.collections.updateError`, not the system error.
- Archive and unarchive of collections, routes, trips, canvases and layers go through the history with Redo; canvas edits (name, icon) are undoable (`history.updated`), as on the web.
- People in the canvas Add menu (22b).
- The locate button's accessibility label is localised (`map.controls.locate`); the custom routing model field has its label and description (`directions.preferences.customModel`).
- The trip timeline leaves off axis labels that would collide, as Android does, instead of clipping the first.

**For the Android agent:**

None left.

**Fixed on Android (2026-12-10):** the origin heading's compass fallback and turn-around's compass accuracy (14); canvas renames in the history (17 / 13f); 10c and 21f built. The 13i refresh offer was already built.

**Spot check on the iPhone 17 Pro simulator** (light and dark; dashboard, settings, library, offline maps, Lookout with fixtures, a place, search, directions, the trip page and a transit line, through a throwaway proxy to production): no regressions beyond the timeline labels above. Guidance wasn't shot, since starting it needs a tap the tooling couldn't make; the Library and Canvases showed the upgrade state because the proxy's cached permissions were empty.


## Parity review (2026-12-11)

The second pass, done mostly by reading code:

- **Strings:** every web i18n key each platform's code uses, worked out from literal keys, templated prefixes and Android's `R.string` names. Of 4,230 keys, the web uses 3,590 and each app 3,248.
- **Settings:** the synced settings and their defaults, side by side.
- **Behaviour:** the web's named thresholds, limits and timeouts, compared with both ports.
- **Spec drift:** the feature table's "missing on one platform" notes, checked against the code.

**What matched:** every default in `navigation` (routing slices, speech, guidance), `app.map`, `app.theme` and `app.general` is the same on all three. So are the sampled behaviour constants: plan cache TTLs, the 10 s reroute gap, friend location staleness (30 min), live sharing (45 s, 5 min), the departure board's 30 min past window, the 120 s better-itinerary check and the 15 s request timeout.

**Fixed on iOS:**

- The guidance menu has the web's **Speed** choice (`guidance.speed.displaysShort.*`) for driving and cycling.
- Devices shows a spinner while loading and `friends.devices.empty` when the list is empty, instead of an empty section.
- The voice picker has its description (`guidance.settings.voice.pickerDescription`).
- The canvas data sources page has its description (`canvases.sources.description`).

**Fixed on Android:**

- The canvas tool bar has the **Select** tool (`canvases.toolbar.select`, MousePointer2). Before this, the only ways to disarm a tool were tapping it again or going back.
- The canvas data sources list names each source and describes it from `canvases.sources.catalogue.*`, as the web and iOS do. It used to show only the provider. Layers added from the list are named in the user's language; the catalogue's hard-coded English names are gone.
- The guidance menu has the web's **Speed** choice, as on iOS.
- Identity settings show `friends.identity.configuredDescription` under the section.
- Sign-in's email placeholder comes from `auth.signIn.emailPlaceholder`; the hand-written `signin_email_placeholder` resource is deleted.
- Accessibility labels on the canvas stack's new-group button (`canvases.groups.add`) and the collections ownership filter (`library.collections.filter.label`).
- Devices shows `friends.devices.empty` when the list is empty.

**Spec drift fixed:** the table said iOS canvas delete had no Redo and Android read lanes only from planner plans. Both are built: `CanvasActions.delete` records a Redo, and `RoadGlyphs.kt` with `LaneGuidance.kt` reads painted arrows. The table and 18c now say so.

**Open gaps, by priority:**

1. **Web features with no spec, missing on both apps.** Each needs a spec before agents build it. The apps' placeholder files are listed after each.
   - ~~My location page~~: specced and built in [25](features/25-my-location-weather-power.md).
   - ~~Weather control and details~~: specced and built in 25.
   - ~~Battery saver indicator~~: built in 25, following the system saver; the in-app levels (11's Behavior row) are still open.
   - OSM notes (`notes.*`, `views/notes/`): `CreateNoteView.swift`, `NoteDetailView.swift`, `CreateNote.kt`, `NoteDetail.kt`.
   - Quick edit (`quickEdit.*`, `services/quick-edit.service.ts`): `QuickEdit*View.swift`, `QuickEdit*.kt`.
   - Route builder: draw, import and edit routes (`library.routeBuilder.*`, `library.routeImport.*`). `RouteBuilderView.swift`, `RouteBuilder.kt`; 13e waits for it.
   - Layer editor (`layers.editor.*`, `LayerEditor.vue`): `LayerEditorView.swift`, `LayerEditor.kt`.
   - Library import from Google and Apple (`libraryImport.*`) and data export (`dataExport.*`): specced in [28](features/28-onboarding-and-account-flows.md) (28e, 28f), not built. Onboarding, feedback, OAuth consent and the view unavailable page are built (28a–28d).
2. **Voice picker filters (both). Fixed in 28g.** The web filters voices by region and gender and says when nothing matches (`components/speech/VoicePicker.vue`; `guidance.settings.voice.allRegions`, `.anyGender`, `.noMatches`). `ios/Parchment/components/speech/VoicePage.swift` and `android/.../components/speech/VoicePickerSheet.kt` list every voice with no filter.
3. **Which device shares your location, in the friend list (both).** The web's `FriendList.vue` puts `friends.devices.usingOther` / `friends.devices.noPrimary` under the encryption notice (`composables/devices/usePrimaryNotice.ts`). The apps say this only on the Devices page.
4. **Offline creatable lists (both). Fixed in 28g** for canvases. The web's empty Canvases list offline says creations will sync (`offline.emptyState.descriptionCreatable`, `views/library/canvas/Canvases.vue` with `offline-actions`). Neither app uses that copy. Check what each app's canvases list shows offline, and match it.
5. **Network and timeout errors (both). Fixed in 28g.** The web adds a description to its network and timeout errors (`messages.error.network.description`, `messages.error.timeout.description`, `lib/api.ts`). The apps show only the title.
6. **Android guidance panel titles.** The web titles the menu `guidance.menu.title` and the routes panel `guidance.alternatives.title` (`components/guidance/panels/GuidancePanel.vue`). Android shows no menu title and titles routes `guidance.menu.routes` (`components/guidance/GuidanceControls.kt`, `RoutesPanel.kt`). iOS uses `guidance.menu.title`.
7. **Transit transfer estimate (both).** The web marks an estimated station transfer with `directions.station.estimated` (`components/transit/trip/TransferChip.vue`). Neither app says so.
8. **Owned by other agents; recorded only.** The attribution button's label `map.controls.mapInfo`, used on Android and the web, isn't on iOS (`AttributionControl`). The two apps' widget keys (`platform.widget.*`) differ because their widget sets differ.

**Not gaps:**

- iOS shows walking to the stop as a chip, not the web's "in 4m, 9m, 14m" header (`guidance.transit.inDuration`). 14g records this.
- Navigation-stack back buttons stand in for `guidance.menu.back` and `layers.store.back`, and swipe actions use `general.remove` in place of `recents.remove`. These are platform idiom.
- iOS uses `palette.commands.goto.pages.*` for the library tiles on the dashboard. The text matches the web's capitalised `library.entities.*.title.plural`.

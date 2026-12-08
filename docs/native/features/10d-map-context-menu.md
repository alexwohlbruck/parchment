# 10d · Map context menu

Pressing and holding anywhere on the map (or right-clicking with a pointer) drops a pin there and offers what can be done with that spot: open what's there, get directions to or from it, copy its location in several formats, or look at it in another map. It's the web's right-click and long-press menu, `ContextMenu.vue`, which 10, 14, 17, 19, 20 and 24c defer here.

This feature clones:

- `web/src/components/map/ContextMenu.vue` (all of it; the items whose features aren't built natively are hidden, see *Items*)
- how it opens: the map's `contextmenu` event in `services/map/strategies/maplibre-strategy.ts` (`bindMapEvents`), the touch long press in `mapbox-strategy.ts` `setupLongPressHandler` (500 ms, cancelled past 10 px), and `map-strategy.ts` `emitContextMenu` (a medium haptic, then `mapEventBus.emit('contextmenu', { lngLat, point })`)
- how it presents: `components/responsive/ResponsiveDropdown.vue` and `MenuSheetRow.vue` (an anchored dropdown on wide screens, a bottom sheet with nested submenu sheets on phones; snap points `450px` and `0.7`)
- `lib/map/interaction/external-map-links.ts` with `external-map-links.test.ts` (`externalMapUrl`, `mapEditorUrl`)
- `services/search/geocoding.service.ts` `reverseGeocode`
- `services/directions/directions.service.ts`: `directionsTo`, `directionsFrom`, `fillWaypoint` and `setWaypointWithGeocoding`
- `lib/place/place-route.ts` `getPlaceRouteFromExternalIds`, `lib/place/place-details.ts` `formatAddress`, `components/place/card/PlaceCategoryIcon.vue` (all ported by 10)
- `@server/lib/whatfreewords` (ported by 10b) and `pluscodes` `encode` (ported by 10)
- `lib/ask/ask-access.ts` `isAskOffered` (for when Ask lands)

## Scope

**In this feature:**

1. The long press and the secondary click on the map, with haptics, and how they share the map with its own gestures and the stop drag.
2. The dropped pin.
3. Reverse geocoding the spot, and the place and coordinate rows that open it.
4. The menu: Directions here / Plan route from here / Add stop, Copy location, View in, and Edit map's OpenStreetMap editors.
5. Presentation: a dropped-pin card on touch, a menu at the pointer on secondary click.
6. Accessibility: an equivalent action for VoiceOver and TalkBack.

**Hidden until their feature lands.** Each item is left out of the menu, not shown disabled, so nothing in it does nothing. The feature that builds the destination also adds the row; the behaviour is fully specified here so that feature only flips it on.

| Item | Web condition | Waits for | Native today |
|---|---|---|---|
| **Ask about this spot** | `isAskOffered(askStore.access)` | Ask, 19b ([19-ask](19-ask.md)) | `AskView.swift`, `Ask.kt` are placeholders |
| **Add note** | always | Notes (not specced) | `CreateNoteView.swift`, `CreateNote.kt` are placeholders |
| **Set vehicle location here** | the user has at least one vehicle | Lookout, 20f ([20-lookout](20-lookout.md)) | no vehicles store on either platform |
| **Measure** submenu: Distance / Add measurement, Circle, Travel time | always | Map tools, 10e ([10e-map-tools](10e-map-tools.md)) | no measure, radius or isochrone code on either platform |
| **Edit map → Add a place** (and the separator under it) | always | Quick edit (not specced) | `QuickEditNewView.swift`, `QuickEditNew.kt` are placeholders |

**Not planned:**

| What | Why |
|---|---|
| Edit map → **JOSM** on phones | JOSM's remote control listens on `127.0.0.1:8111` of the machine running JOSM. On a phone or tablet that's the device itself, where JOSM can't run, so the link always fails. See *Platform differences*. |

## What the apps have today

| | iOS | Android |
|---|---|---|
| Map long press | `MapCanvas.swift` `addStopDragRecognizer`: a `UILongPressGestureRecognizer` (0.3 s) that begins **only on a trip stop** (`gestureRecognizerShouldBegin` → `trips.stopIndex(at:)`), with a medium impact | `TripLayer.kt` `StopDrag`: an `OnMapLongClickListener` that returns `false` unless the press hits a stop (`stopAt`), registered only while `onStopDragged` is set |
| Map tap | `handleTap`, after the double tap fails: `onMapTap` (directions), vehicles, search results, saved, recents, stations, POIs | `addOnMapClickListener`: `onMapTap`, then the same order |
| Secondary click | none | none |
| Reverse geocoding | `DirectionsService.reverseGeocode(_:)` (`GET /geocoding/reverse?limit=1`) | `DirectionsService.reverseGeocode(point)` |
| Waypoints from a point | `DirectionsStore.fillFromMap` (fills the first empty stop, **appends one** when all are filled), `directionsTo(_:at:)`, `directionsFrom(_:at:)` take a `Place` | `fillFromMap` (fills the first empty stop, **appends one** when all are filled, since 10d), `directionsTo`, `directionsFrom` take a `Place` or a bare point |
| Place routes | `AppRoute.placeCoords`, `placeLocation`, `PlaceRoute.route(externalIds:)` | `Route.PlaceCoords`, `PlaceLocation`, `getPlaceRouteFromExternalIds` |
| Plus code, what3words | `lib/place/OpenLocationCode.swift`, `lib/whatfreewords/WhatFreeWords.swift` + `WhatFreeWordsService` | `lib/place/PlusCode.kt` (`com.google.openlocationcode`), `lib/place/WhatFreeWords.kt` + `WhatFreeWordsService` |
| Copy with confirmation | `DetailsList.swift` `copyActions` (success haptic + banner) | `DetailsList.kt` `RowActions` (snackbar; system preview on 13+) |
| Place icon | `PlaceCategoryIcon.swift` | `components/place/card/` |
| Selected-place pin sprite | `selected-poi` in every sprite (10) | same |
| Immersive routes | `Router.immersive` (`container == .immersive`: guidance, route preview) | `AppRouterView` immersive container |

**New in both apps:** the long-press and secondary-click recognisers, the dropped pin layer and its drop animation, the context-menu store, the dropped-pin card, the pointer menu, the port of `external-map-links.ts` with its tests, point-only `directionsTo` / `directionsFrom` on the directions store, and the map's accessibility action. **Android fix:** `fillFromMap` appends a stop when every stop is filled, as the web's `fillWaypoint` and iOS already do.

## Opening

### Triggers

| Trigger | Web | Apps |
|---|---|---|
| Touch long press | MapLibre's `contextmenu` (the browser's long press) or the 500 ms timer, cancelled once the finger moves more than 10 px or a second finger lands | One finger held 0.5 s, moving less than 10 pt / 10 dp. A second finger, a pan, a pinch or a rotate cancels it |
| Secondary click | `contextmenu` on right-click | Secondary button on a mouse or trackpad (two-finger click), iPad and Android with a pointer. Ties to 24c |

Both triggers report the pressed point in map-view coordinates and its coordinate (`lngLat`). Long press and secondary click on the same point open the same items.

### What happens

In this order, as `emitContextMenu` and `openContextMenu`:

1. **Immersive routes ignore it.** On guidance and route preview (`route.meta.immersive` on the web, the immersive container in the apps) nothing happens: no haptic, no pin. If the app moves to an immersive route while the menu is open, the menu closes and the pin goes.
2. **Haptic:** a medium impact (`hapticImpact('medium')`). iOS `UIImpactFeedbackGenerator(style: .medium)`, prepared when the press begins so it fires on time; Android `HapticFeedbackType.LongPress`. Secondary click has no haptic.
3. **Pin** drops at the point (see *The dropped pin*).
4. **State reset:** the previous spot's name, address, place, route and what3words are cleared, and geocoding starts (see *Reverse geocoding*). A long press while the menu is open moves the pin and replaces the menu's spot.
5. **Present** the card (touch) or the pointer menu (secondary click), see *Native design*.

**What's under the finger doesn't matter.** A long press on a POI, a search result badge, a saved place or a station opens the menu for that spot, as on the web; it doesn't open the thing under it. The single tap still opens those.

**Except a trip stop.** While the directions view is open, a long press that lands on a stop's marker drags the stop (14's stop drag, a native-only gesture), and the menu doesn't open. Anywhere else on the directions map, the menu opens.

### Gesture arbitration

- **iOS.** One new `UILongPressGestureRecognizer` on the map view: `minimumPressDuration` 0.5, `allowableMovement` 10, `numberOfTouchesRequired` 1, `numberOfTapsRequired` 0, `allowedTouchTypes` direct only (so a pointer's press-and-hold doesn't trigger it; the secondary click does). The coordinator's `gestureRecognizerShouldBegin` already partitions long presses: the stop drag begins only on a stop, and this one only off a stop. It mustn't run simultaneously with the map's pan, pinch or rotate recognisers (no `shouldRecognizeSimultaneouslyWith` for them), and mustn't fire during MapLibre's one-finger quick zoom (double tap then drag), which is itself a long-press recogniser with `numberOfTapsRequired` 1: check the second half of a double tap never opens the menu.
- **Android.** A single `OnMapLongClickListener` registered by `MapCanvas` (not by a view), which returns `false` straight away when the press hits a stop (`stopAt`, shared with `TripLayer`) so the stop drag keeps it, regardless of listener order. MapLibre only reports a long click when the press hasn't moved past touch slop and no scale or rotate is in progress, which covers the pan, pinch and rotate cases. Check a double-tap-and-drag zoom never opens the menu.
- **Taps while the card is open.** The first tap on the map closes the card and removes the pin, and does nothing else (the web's dropdown swallows the outside click the same way). It doesn't open a POI or fill a directions stop. Panning, zooming and rotating the map leave the card open and the pin in place, as Apple Maps and Google Maps do.

## The dropped pin

The web shows no pin; the menu floats at the pointer. The apps drop one, as both platforms' maps apps do, so the spot the card describes is visible while the menu is a sheet (see *Platform differences*).

- **Look:** the `selected-poi` sprite from 10 (the 27 × 41 pt teardrop in `SELECTED_MARKER_COLOR`), anchored at the bottom with 10's 6.2 pt offset, so a dropped pin and an opened place look the same and opening the place doesn't swap the marker's shape.
- **Layer:** its own GeoJSON source `context-menu-pin` and symbol layer `context-menu-pin`, above every other layer, `icon-allow-overlap` and `icon-ignore-placement` on. One pin at a time.
- **Drop:** `icon-translate` animates from `[0, -24]` to `[0, 0]` over 300 ms with a slight overshoot (a spring, damping ≈ 0.6), and `icon-opacity` from 0 to 1 over the first 100 ms. Driven by `CADisplayLink` on iOS and a `ValueAnimator` on Android, setting the layer property per frame. With Reduce Motion (iOS) or animations off (Android), it appears in place with no drop.
- **Removed** when the card or menu closes for any reason: dismissed, an action chosen, a tap on the map, an immersive route, or a style reload (re-add it on reload while open).
- **Opening the place** from the card replaces it: the pin goes and the place view's own `selected-poi` pin appears at the place's centre.

## Reverse geocoding

As the `watch([showContextMenu, clickedLngLat])` in `ContextMenu.vue`:

- `GET /geocoding/reverse?lat=<lat>&lng=<lng>&limit=1`, through the existing `DirectionsService.reverseGeocode`. Move it to `PlaceService` / `services/place/` as part of this feature: it's geocoding, not directions, and now has two callers.
- From the first result: **name** = `name.value`; **address** = `formatAddress(place)`; **route** = `getPlaceRouteFromExternalIds(place.externalIds)`; **place** kept for its icon.
- **Loading:** while the request runs the place row is a skeleton (see *Items*).
- **Superseded:** a new long press cancels the previous request. A response for an old spot is dropped.
- **Failure, no result or offline:** the place row is left out; everything else stays. No error toast, as on the web.
- **what3words** starts at the same time, on the device (`WhatFreeWordsService`, which needs no network once its word list is bundled). Its row appears when it resolves for the current spot, and is left out if it fails.
- **Ask access** (`askService.loadAccess()`) is also requested on the web at this point. The apps skip it until the Ask row is shown.

## Items

In order, top to bottom. Sections are separated where the web puts a separator.

### 1. The spot

| Row | Shown when | Label | Icon | Action |
|---|---|---|---|---|
| **Place** (`open-place`) | geocoding returned a name or an address | name, else address | `PlaceCategoryIcon` for the place, else `map-pin` | open the place (below) |
| **Loading** (`geocoding-loader`) | geocoding in flight and no label yet | a text-height skeleton | `map-pin`, muted | none; not focusable |
| **Coordinates** (`open-coords`) | always | `<lat>, <lng>` to 5 decimals, `35.22710, -80.84310` | `crosshair` | `/place/coords/<lat>/<lng>` |

**Opening the place** (`openPlaceAtLocation`), first that applies:

1. The geocoded place's route (`getPlaceRouteFromExternalIds`), e.g. `/place/node/123` or `/place/provider/pelias/…`.
2. A name but no route: `/place/location/<name>/<lat>/<lng>`.
3. Otherwise: `/place/coords/<lat>/<lng>`.

The lat and lng in the routes are the pressed point at full precision (`toString()`), not rounded. All of these routes exist in both apps (10).

### 2. Act on it

| Row | Shown when | Label | Icon | Action |
|---|---|---|---|---|
| **Plan route from here** (`directions-from`) | not multistop | `directions.planRouteFromHere` | `arrow-up-from-dot` | open Directions; stop 0 = the point |
| **Directions here** (`directions-to`) | not multistop | `directions.directionsHere` | `arrow-down-to-dot` | open Directions; if stop 0 is empty, it becomes Current location (when there's a fix); stop 1 = the point |
| **Add stop** (`add-stop`) | multistop | `directions.addStop` | `plus` | open Directions; the first empty stop = the point, or a new last stop when all are filled |
| **Ask about this spot** (`ask`) | *hidden until 19b.* Then: `isAskOffered(access)`, i.e. Ask is allowed, or refused with `not-permitted` or `quota-exceeded` (shown so the user meets the upsell) | `ask.aboutPoint` | `message-circle-question` | `/ask?place=osm/<osm>&name=<name>` when the geocoded place has an OSM id, else `/ask?lat=&lng=&name=`; `name` is the name, else the address, else omitted |
| **Add note** (`add-note`) | *hidden until Notes.* Then always | `notes.addNote` | `message-square-plus` | `/note/create?lat=&lng=`. That view asks for an OpenStreetMap connection first when there's none (`ConnectPrompt`) |
| **Set {name} location here** / **Set vehicle location here** (`set-vehicle-location`) | *hidden until 20f.* Then: one vehicle → the direct item; several → a submenu of `vehicleDisplayName`s | 20f's new keys | `car-front` | `updateVehicleLocation(id, point, 'manual')`, specified in 20f |
| **Measure** (`measure`) submenu | *hidden until 10e.* Then always | `map.contextMenu.measure` | `ruler` | see below |

**Multistop** (`useMultistopDirections`): more than 2 stops, or at least 2 stops filled. It depends only on the directions store, not on whether the directions view is open: a planned trip left behind on another screen still counts. The web reads the shared waypoints; the apps read `DirectionsStore.waypoints`.

**Each directions item** opens `/directions` (a no-op when it's already the current route) and sets the stop with the bare point and no place, so the stop shows the coordinates at once and its name once its own reverse geocode answers (`setWaypointWithGeocoding`). Add point-only overloads to both stores, `directionsTo(point)` and `directionsFrom(point)`, built on the existing `placeStop`; `fillFromMap(point, place: nil)` covers Add stop.

**Measure submenu**, built by [10e](10e-map-tools.md) (which also specifies each tool):

| Row | Label | Icon | Action |
|---|---|---|---|
| `measure-distance` | `measure.addMeasurement` while the measure tool is active, else `measure.distance` | `ruler` | Inactive: activate measure with the point as its first point. Active: `nextMeasurePoints` (insert into a segment, close the loop, or append; a closed path ignores it) |
| `measure-circle` | `measure.circle` | `circle-dot` | activate the radius tool centred on the point |
| `measure-isochrone` | `isochrone.title` | `radar` | activate the isochrone tool, *then* set its origin (activating clears the isochrone store) |

### 3. Use it elsewhere

**Copy location** (`copy-location`, `map.contextMenu.copyLocation`, `copy`). A submenu whose rows are the values themselves, readable ones first:

| Row | Shown when | Label = what's copied | Confirmation |
|---|---|---|---|
| `copy-place-name` | a geocoded name | the name | `messages.placeNameCopied` |
| `copy-address` | a geocoded address that differs from the name | the address | `messages.addressCopied` |
| `copy-coords` | always | label `35.22710, -80.84310` (5 decimals); copies `<lat>, <lng>` at **full precision** | `messages.coordinatesCopied` |
| `copy-pluscode` | always | the 10-digit plus code (`encode`, as 10's Details row) | `messages.plusCodeCopied` |
| `copy-what3words` | the words resolved | `///word.word.word` (copied with the slashes) | `messages.what3wordsCopied` |

The confirmation follows 10's copy rule: iOS a success haptic and the transient banner; Android a snackbar, or nothing on Android 13+ where the system previews the clipboard; Android 12 a toast when the sheet hides a snackbar.

**View in** (`view-in`, `map.contextMenu.viewIn`, `external-link`). A submenu; each opens `externalMapUrl(service, point, zoom)` with the map's current zoom:

| Row | Label | Icon | URL |
|---|---|---|---|
| `view-osm` | OpenStreetMap | Simple Icons `openstreetmap` | `https://www.openstreetmap.org/#map=<ceil zoom>/<lat>/<lng>` |
| `view-google` | Google Maps | Simple Icons `googlemaps` | `https://www.google.com/maps/@<lat>,<lng>,<zoom>z` |
| `view-apple` | Apple Maps | Simple Icons `apple`, in the label colour | see *Platform differences* |
| `view-yandex` | Yandex Maps | `map` | `https://yandex.com/maps/?ll=<lng>%2C<lat>&z=<ceil zoom>` |
| `view-2gis` | 2GIS | `map` | `https://2gis.ae/?m=<lng>%2C<lat>%2F<zoom>&immersive=on` |

Brand names are proper nouns, not translated, as on the web. Links open with the system URL handler (`openURL` / `ACTION_VIEW`), so a universal or app link opens the installed Google Maps, Yandex or 2GIS app, and the browser otherwise.

**Edit map** (`edit`, `map.contextMenu.edit`, `pencil`). A submenu:

| Row | Label | Shown | Action |
|---|---|---|---|
| `edit-quick-add` | `quickEdit.addPlace`, `map-pin-plus` | *hidden until Quick edit* | `/edit/new?lat=&lng=` |
| separator | | only with `edit-quick-add` | |
| `edit-id` | OpenStreetMap iD | always | `mapEditorUrl('id')`: `https://www.openstreetmap.org/edit?editor=id#map=18/<lat>/<lng>` |
| `edit-rapid` | Rapid | always | `mapEditorUrl('rapid')` |
| `edit-josm` | JOSM | not on phones and tablets (see *Not planned*) | `mapEditorUrl('josm')` |

The editors open in the in-app browser (`SFSafariViewController` / Custom Tab), as 10's source links do: they're web apps, not apps to hand off to.

### Conditions summary

| Condition | Effect |
|---|---|
| Signed out | The map subtree requires sign-in on the web (`meta.auth` on `/`), so the menu is reached signed out only on public links (`/c/`, `/r/`, `/shared/`), where its items that open signed-in routes redirect to sign-in. The apps show the map only signed in until 13h; when 13h lands, the menu opens on public links too, unchanged |
| Premium / plan | No item is gated by plan. Ask's row follows `isAskOffered`, which shows it to plans without Ask so the upsell can explain |
| Immersive route | Doesn't open; closes if one opens |
| Offline | The place row is left out (geocoding fails), what3words still resolves on the device, everything else is shown. Directions open and plan once back online; View in and Edit map open the browser's own offline page |
| Directions open or not | Doesn't change the items. Multistop (from the store) swaps the two directions rows for Add stop. A long press on a stop's marker drags it instead |

## Native design

The web's own `ResponsiveDropdown` already splits this in two: a sheet on phones, a dropdown at the pointer on wide screens with a pointer. The apps keep that split, and present each half the way the platform's own maps app does.

### iOS: Apple Maps' Dropped Pin card

Long press in Apple Maps drops a pin with a haptic and opens a *Dropped Pin* place card over the map, with large action buttons and the location below. The apps do the same:

- **Card:** a sheet presented over the content sheet (which keeps its detent underneath), detents `.height(measured)` and `.medium`, `presentationBackgroundInteraction(.enabled)` so the map stays usable, the system drag indicator, and the app's glass close button at the trailing end of the title, as 10's place card. No Cancel button: the card swipes away and has a close button.
- **Title:** the place row's label in `.title2` bold, with `PlaceCategoryIcon` leading and a chevron trailing; the whole title is one button that opens the place. While geocoding, a redacted placeholder line with the same height. With no name or address, the title is the coordinates and isn't a button (the coordinates row below opens them).
- **Actions:** a row of large buttons under the title, as Maps' card: **Directions here** prominent (`.borderedProminent`, `arrow.turn.up.right`) and **Plan route from here** (`.bordered`, `arrow.turn.up.left`), or **Add stop** alone (`.borderedProminent`, `plus`) when multistop. Each takes equal width, 50 pt tall, label under the symbol, as Maps.
- **List:** an inset-grouped list below. The Coordinates row (`location` symbol, 44 pt, value in monospaced digits) when the title is a place. Then Copy location, View in and Edit map as rows that are `Menu`s: tapping one pops its submenu from the row, with the values as the items (Copy location) and the brand glyphs (View in). Hidden items land in this list in web order when their features ship.
- **Menu at the pointer (secondary click):** a `UITapGestureRecognizer` with `buttonMaskRequired = .secondary` on the map view, which drops the pin (no drop animation; it appears) and presents a `UIEditMenuInteraction` at the click point (`UIEditMenuConfiguration(identifier:sourcePoint:)`) whose `UIMenu` holds every visible item in web order, with the submenus as child `UIMenu`s and separators as `.displayInline` groups. The place row starts as a disabled "Loading address…" item and is replaced (`replaceMenu`) when geocoding answers. On iPad with a pointer this presents as a context menu, as right-click does in Maps on iPad and Mac. HIG: [Context menus](https://developer.apple.com/design/human-interface-guidelines/context-menus), [Pointing devices](https://developer.apple.com/design/human-interface-guidelines/pointing-devices).
- Why a card and not `.contextMenu` for touch: a context menu needs a view to lift, has no live-updating header, and dismisses on any pan. A map spot has no view, and Apple Maps answers this gesture with a card, not a menu. HIG: [Sheets](https://developer.apple.com/design/human-interface-guidelines/sheets).

### Android: Google Maps' Dropped pin sheet

Long press in Google Maps drops a red pin with a haptic and raises a *Dropped pin* bottom sheet: the location as the title, a row of action chips, then the details. The apps do the same:

- **Sheet:** a second instance of the app's `BottomSheet` (not `ModalBottomSheet`: no scrim, the map stays usable), above the content sheet, peeking at the header and actions and expandable to 0.7 of the height (the web's snap points). Drag handle; swipe down, back (predictive) or a map tap closes it. No close button, as Google Maps. M3: [Bottom sheets](https://m3.material.io/components/bottom-sheets/overview).
- **Title:** the place row's label in `titleLarge`, with `PlaceCategoryIcon` leading; tapping the header opens the place. Skeleton line while geocoding. With no name or address, the title is the coordinates and isn't clickable.
- **Actions:** a horizontally scrolling row of chips, as Google Maps' Directions / Start / Save row: **Directions here** as a filled `Button` with `directions`, **Plan route from here** as a `FilledTonalButton` with `trip_origin`; or **Add stop** alone (filled, `add_location_alt`) when multistop. M3: [Buttons](https://m3.material.io/components/buttons/overview).
- **List:** 48 dp rows (parity step 4) with leading Material symbols: Coordinates (`my_location`) when the title is a place; Copy location (`content_copy`), View in (`open_in_new`), Edit map (`edit`). A submenu row opens an M3 `DropdownMenu` anchored to that row, as 10's detail rows do. M3: [Menus](https://m3.material.io/components/menus/overview).
- **Menu at the pointer (secondary click):** the map's `pointerInput` sees `PointerEvent.buttons.isSecondaryPressed` (24c's `contextClick` detection), drops the pin (no animation), and opens a `DropdownMenu` anchored at the click offset in a zero-size `Box`, with every visible item in web order and `HorizontalDivider`s for separators. A submenu item replaces the menu's content with its children under a leading back row (`arrow_back` + the submenu's label); Compose's `DropdownMenu` has no cascading submenus. Esc or a click outside closes it.
- Why a sheet and not a `DropdownMenu` for touch: a dropdown anchored at a fingertip sits under the finger, can't show a live header, and isn't how Google Maps answers a long press.

### Both

- **One store** per platform, `MapContextMenuStore` (`stores/map/`): the spot (point, screen point), the presentation (card or pointer menu), the geocoded name, address, place and route, the loading flag and what3words, plus `open(point:screenPoint:presentation:)` and `close()`. The menu's item list is a pure function in `lib/map/ContextMenuItems.swift` / `ContextMenuItems.kt` from that state, the multistop flag and the set of built features, tested on its own; the card and the pointer menu both render it.
- **External links:** port `external-map-links.ts` to `lib/map/ExternalMapLinks.swift` / `ExternalMapLinks.kt` with the web's test cases as fixtures.
- **Dark mode, Dynamic Type and font scale** follow the system, as the other sheets.

## Accessibility

- **The gesture's equivalent.** The map element gets a custom accessibility action, `map.contextMenu.dropPin`: it drops the pin at the centre of the map's visible area (above the content sheet) and opens the card, focused on its title. VoiceOver: `accessibilityCustomActions` on the map view. TalkBack: `semantics { customActions = listOf(CustomAccessibilityAction(label) { … }) }` on the map composable. Both list it in the actions rotor / menu. VoiceOver's double-tap-and-hold, which passes a long press through, also works.
- **The pin** is an accessibility element while shown, labelled with the card's title (the place, else the coordinates), so the user can find it on the map.
- **Card:** the title is a button (VoiceOver trait `.button` / TalkBack `Role.Button`) labelled with the place and hinted with its opening; the loading placeholder reads `map.contextMenu.loadingAddress` and is announced when it changes to the name. Action buttons and rows use their visible labels. Coordinates read as numbers, not digits.
- **Focus:** opening the card moves focus to its title; closing it returns focus to the map.
- **Copy confirmations** are announced (`UIAccessibility.post(.announcement)` / the snackbar's live region).
- **Pointer menu:** keyboard navigable (arrows, Return, Esc) on both platforms.

## Data

### Endpoints

| Call | When |
|---|---|
| `GET /geocoding/reverse?lat&lng&limit=1` → `ReverseGeocodeResponse` (`results: Place[]`) | every open |
| Directions' own requests | after a directions item, as 14 |

No new server work.

### Types

The existing `Place`, `Coordinates` and `ReverseGeocodeResponse` on both platforms. No stored state: the menu's spot lives only while it's open.

## Copy

All from the web's i18n files. Existing keys, present in `en-US.json` and `es-ES.json`:

| Key | English |
|---|---|
| `directions.planRouteFromHere` | Plan route from here |
| `directions.directionsHere` | Directions here |
| `directions.addStop` | Add stop |
| `map.contextMenu.copyLocation` | Copy location |
| `map.contextMenu.viewIn` | View in |
| `map.contextMenu.edit` | Edit map |
| `map.contextMenu.loadingAddress` | Loading address... (accessibility label of the placeholder, and the pointer menu's loading item) |
| `messages.placeNameCopied` | Place name copied to clipboard |
| `messages.addressCopied` | Address copied to clipboard |
| `messages.coordinatesCopied` | Coordinates copied to clipboard |
| `messages.plusCodeCopied` | Plus Code copied to clipboard |
| `messages.what3wordsCopied` | what3words address copied to clipboard |
| `general.close` | Close (iOS close button) |

For the hidden items, when their features land (all present in both locales): `ask.aboutPoint`, `notes.addNote`, `map.contextMenu.measure`, `measure.distance`, `measure.addMeasurement`, `measure.circle`, `isochrone.title`, `quickEdit.addPlace`. The vehicle item's two strings are hard-coded English on the web; 20f adds their keys.

**New, added to both web locales by this feature:**

| Key | en-US | es-ES |
|---|---|---|
| `map.contextMenu.dropPin` | Drop a pin | Colocar un marcador |

Proper nouns (OpenStreetMap, Google Maps, Apple Maps, Yandex Maps, 2GIS, OpenStreetMap iD, Rapid, JOSM) aren't keys, as on the web.

## Components

### iOS

| File | What |
|---|---|
| `stores/map/MapContextMenuStore.swift` | the spot, geocoding, what3words, open/close |
| `lib/map/ContextMenuItems.swift` | the pure item list |
| `lib/map/ExternalMapLinks.swift` | `externalMapUrl`, `mapEditorUrl` |
| `components/map/ContextMenuPin.swift` | the pin source, layer and drop animation |
| `components/map/DroppedPinCard.swift` | the card |
| `components/map/MapCanvas.swift` | the long-press and secondary-click recognisers, the edit-menu interaction, the accessibility action |
| `services/place/PlaceService.swift` | `reverseGeocode`, moved from `DirectionsService` |
| `stores/directions/DirectionsStore.swift` | point-only `directionsTo` / `directionsFrom` |

### Android

| File | What |
|---|---|
| `stores/map/MapContextMenuStore.kt` | as iOS |
| `lib/map/ContextMenuItems.kt` | the pure item list |
| `lib/map/ExternalMapLinks.kt` | `externalMapUrl`, `mapEditorUrl` |
| `components/map/ContextMenuPin.kt` | the pin source, layer and drop animation |
| `components/map/contextmenu/DroppedPinSheet.kt` | the sheet |
| `components/map/contextmenu/PointerMenu.kt` | the pointer `DropdownMenu` |
| `components/map/contextmenu/MapContextMenuHost.kt` | wires the store to the map and the two presentations; the accessibility action and the pin's TalkBack element |
| `components/map/MapInputView.kt` | the `MapView` subclass that records the tool type that started each gesture and takes a mouse's secondary click |
| `components/map/MapCanvas.kt` | the long-click listener (stop-aware, ignores the hold of a double tap) and the dismissing first tap |
| `services/place/PlaceService.kt` | `reverseGeocode`, moved from `DirectionsService` |
| `stores/directions/DirectionsStore.kt` | point-only `directionsTo` / `directionsFrom`; `fillFromMap` appends when full |

## Dependencies (outside the apps)

1. **Web i18n:** add `map.contextMenu.dropPin` to `en-US.json` and `es-ES.json`, then regenerate the platform strings (00b).
2. **Brand glyphs:** the Simple Icons `openstreetmap`, `googlemaps` and `apple` paths as template images in both apps (export them with the icon pipeline from 09a, or as vector assets). `apple` follows the label colour, the others keep their brand colours, as on the web.
3. **10, 10b:** the place routes, `PlaceCategoryIcon`, `formatAddress`, `getPlaceRouteFromExternalIds`, plus code and what3words, all done.
4. **14:** `DirectionsStore` and its stop drag, done.
5. **24c:** secondary-click detection on Android (`contextClick`) and the pointer behaviour on iPad. This feature can ship before 24c with its own secondary-click handling on the map; 24c then reuses it.

## Acceptance checks

1. **Long press.** On the map at uptown Charlotte z16, holding a finger still on an empty street for 0.5 s gives a medium haptic, drops the pin with its bounce, and opens the card. The title shows a placeholder, then the address within a second.
2. **Pan cancels.** Pressing and dragging pans the map and opens nothing. A pinch, a rotate, a two-finger tilt and a double-tap-and-drag zoom open nothing.
3. **POI under the finger.** Long-pressing a café's icon opens the card for that spot (titled with the café when the geocoder returns it), not the café's place. A single tap on the same icon still opens the place.
4. **Open place.** Tapping the title opens the geocoded place's page; the dropped pin is replaced by the place pin. Tapping the coordinates row opens `/place/coords/<lat>/<lng>` titled with the coordinates.
5. **Directions here.** With directions empty and a location fix, Directions here opens Directions with From = Current location and To = the coordinates, which turn into the address. Plan route from here sets From and leaves To empty.
6. **Add stop.** With two filled stops, the card shows Add stop instead of the two directions buttons; it adds a third stop at the point. With three stops of which one is empty, it fills the empty one.
7. **Stop drag still works.** On the directions map, a long press on a stop's marker picks it up (no card); a long press beside it opens the card.
8. **Copy.** Copy location lists name, address (when different), coordinates, plus code and `///words`. Each copies its value (coordinates at full precision) and shows its confirmation.
9. **View in.** Each of the five services opens at the same spot and roughly the same zoom; Google Maps opens the app when installed.
10. **Edit map.** iD and Rapid open in the in-app browser at z18 on the spot. JOSM isn't listed.
11. **Hidden items.** Ask, Add note, Set vehicle location, Measure and Add a place aren't in the card or the pointer menu.
12. **Offline.** With the network off, the card opens with no place row and no placeholder left behind; what3words still appears; copy works.
13. **Dismiss.** Swiping the card away, Close (iOS), back (Android), and a tap on the map each close it and remove the pin; that tap doesn't open anything. Panning leaves the card and the pin.
14. **Replace.** A second long press elsewhere while the card is open moves the pin and refreshes the card for the new spot, with no flash of the old address.
15. **Immersive.** During guidance a long press does nothing. Starting guidance with the card open closes it.
16. **Secondary click.** On an iPad with a trackpad and an Android device or emulator with a mouse, right-clicking the map drops the pin and opens the menu at the pointer with the same items; submenus open; Esc closes it.
17. **Accessibility.** With VoiceOver and TalkBack, the map's actions include Drop a pin; it opens the card for the centre of the visible map, focused on the title.
18. **Unit tests:** `ExternalMapLinks` with the web's `external-map-links.test.ts` cases; `ContextMenuItems` for: geocoding / named / address-only / nothing, address equal to name, multistop by count and by filled stops, what3words present or not, each hidden feature off and on; Android `fillFromMap` appending when full.

## Screenshots

Phone portrait unless noted, at uptown Charlotte (`35.2271, -80.8431`, z16) with the same account. Web references at 390 × 844 (sheet) and 1440 × 900 (dropdown), same spot. Open the map with `--url /`, and the card with `--context-menu <lat>,<lng>` (a debug launch argument that opens it at a coordinate, added by this feature), since a long press can't be scripted reliably.

| Name | State |
|---|---|
| `light-context-menu-card` | card at its peek, address resolved |
| `dark-context-menu-card` | as above, dark |
| `light-context-menu-card-loading` | geocoding stalled: placeholder title |
| `light-context-menu-card-coords` | no geocode result (offline): coordinates as title |
| `light-context-menu-card-multistop` | two stops filled: Add stop |
| `light-context-menu-copy` | Copy location submenu open |
| `light-context-menu-view-in` | View in submenu open |
| `light-context-menu-pointer` | tablet, pointer menu at a right-click |

Save each with its web reference under `/tmp/parchment-native/web/`.

## Platform differences

- **Dropped pin (both):** the web shows no pin; its dropdown floats where the pointer was. The apps drop `selected-poi` with an animation, as Apple Maps and Google Maps do, because the card sits below the spot rather than beside it.
- **Card instead of a menu on touch (both):** the web's phone layout is a menu sheet of rows with nested submenu sheets. The apps present a dropped-pin card (iOS) or sheet (Android) with the directions items as large buttons and submenus as menus from their rows, as each platform's maps app answers a long press. The items, their order and their conditions are the web's.
- **Taps while open (both):** panning and zooming keep the card open, as both maps apps do; the web's dropdown closes on any outside pointer-down.
- **Apple Maps link (both):** the web opens `maps.apple.com/frame?center=…&span=…`, an embed page that opens in a browser, not Maps. The apps open `https://maps.apple.com/?ll=<lat>,<lng>&z=<zoom>`, which opens the Maps app on iOS and Apple Maps on the web elsewhere.
- **No JOSM on phones and tablets (both):** its remote-control link targets the device itself.
- **Editors in the in-app browser (both):** the web opens a new tab.
- **Secondary click has no haptic (both).**
- **Ask access isn't prefetched (both)** until the Ask row is built.
- **iOS: the pointer menu is an edit menu interaction**, which iPadOS draws as a context menu at the pointer; UIKit has no way to present a `UIContextMenuInteraction` at an arbitrary point on a view without a long press.
- **Android: pointer submenus replace the menu's content** with a back row, since Compose's `DropdownMenu` has no cascading submenus.

## Android build notes

- **Input rule (10e):** the tool type of the `ACTION_DOWN` that started the gesture decides: `TOOL_TYPE_MOUSE` gets the pointer menu (a secondary click, or a primary press held 0.5 s), a finger or stylus gets the sheet with a haptic. Checked: long press, map-tap dismiss, stop drag beside the menu, Directions here, Add stop appending a third stop, Copy (full-precision coordinates on the clipboard), View in. Not checked on a device with a mouse (`adb input` can't send a secondary button); the pointer menu was shot through `--es context-menu <lat>,<lng>,pointer`.
- **Hidden items aren't modelled.** `ContextMenuItems.kt` holds only the items with a native destination; the feature that ships Ask, Notes, vehicles, Measure or Quick edit adds its item and test there.
- **Pin sheet height:** `BottomSheet(fullRatio = 0.7)`; the map controls ride above it and fade once it passes half the screen, as under the content sheet.
- **View in** builds its URL when tapped, at the zoom the map has then.

## iOS as built

- **Store and items:** `MapContextMenuStore` holds the spot and runs reverse geocoding (moved to `PlaceService.reverseGeocode`) alongside what3words; a later press supersedes it. `ContextMenuItems` builds the item list as a pure function, tested with `ExternalMapLinks` (`MapContextMenuTests`). The rows for features that aren't built aren't in the item enum at all; each of those features adds its own case.
- **Gestures:** `ContextMenuGestures` owns the long press (0.5 s, 10 pt, direct touches only), the secondary click with a `UIEditMenuInteraction` at the pointer, and the map's "Drop a pin" custom action.
  - The coordinator's `gestureRecognizerShouldBegin` lets the long press begin only off a trip stop, and the stop drag only on one.
  - While a card or menu is open, the first tap on the map only closes it.
  - Guidance and route preview ignore the press, and switching to one closes the card.
- **Pin:** `ContextMenuPin` draws `selected-poi` in its own source and layer above everything. The drop is a `CADisplayLink` spring on `icon-translate` (24 pt, about 2 pt of overshoot) with a 100 ms fade-in; Reduce Motion and the pointer menu skip it.
- **Card:** `DroppedPinCard` is presented over whichever sheet is on top, as the layer selector is.
  - Detents: its measured height and `.medium`, with background interaction and the glass close button.
  - Actions: Directions here (prominent) comes before Plan route from here, as Maps leads with Directions; the pointer menu keeps the web's order.
  - Below them, Copy location, View in and Edit map are row menus with a fixed order.
  - Editors open in the in-app browser from the card, and in the system browser from the pointer menu, which has no SwiftUI host.
- **Debug:** `-context-menu <lat>,<lng>` opens the card after launch.
- **Fixed on the way:** `WaypointInput` read `texts[index]` before the caller had synced `texts` to a stop added from outside the list, so Add stop (and a map tap that appends a stop) crashed. It now reads and binds the text safely.
- **Seen** in `/tmp/ios-main/shots/10d/`, with a real long press through XCUITest (`DroppedPinScreenshots`):
  - `light-context-menu-card` and `dark-context-menu-card` (Stoke, uptown Charlotte).
  - `light-context-menu-copy` and `light-context-menu-view-in`.
  - `light-context-menu-card-loading` and `light-context-menu-card-coords` (proxy delaying and failing the geocode).
  - `light-context-menu-card-multistop`, then `multistop-added` (a third stop).
  - `dismissed` and `replaced`: a map tap closes the card, and a second press moves it.
  - `directions-here`: From is Current location, To is Stoke.
  - `open-place`: the title opens Stoke.
- **Not checked:**
  - The pointer menu: XCUITest has no right-click on iOS, and no iPad with a trackpad was used.
  - VoiceOver's Drop a pin running on a device.
  - The stop-drag partition on a real stop marker.
  - Pan, pinch and quick-zoom cancelling the press.
- **Not built:** the pin isn't its own accessibility element yet; the card's title, which focus moves to, carries the spot.

## Known gaps

- **Measure, Circle, Travel time** need Map tools, specced in [10e](10e-map-tools.md).
- **Notes and Quick edit** have no spec yet; their menu rows wait for them.

## Open questions

1. **Map tools need their own spec.** Resolved: [10e](10e-map-tools.md) specifies Measure, Circle and Travel time and turns on the Measure row; 14's and 17's deferred tables point there.
2. **Vehicle strings are hard-coded English** on the web ("Set {name} location here", "Set vehicle location here"). 20f adds the keys; the web should use them too.
3. **Should the web drop a pin** on long press and right-click, as the apps do? On the phone layout the menu sheet covers the spot it describes.
4. **The web's Apple Maps link** opens an embed page in the browser. Should it switch to `maps.apple.com/?ll=&z=`?
5. **JOSM on mobile web** has the same dead link; the web could hide it on touch devices.
6. **The dropdown's position** on the web has a fixed `+52 / −4` offset with a TODO about the sidebar width; it drifts from the pointer when the sidebar is collapsed.

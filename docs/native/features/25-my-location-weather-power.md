# 25 · My location, weather and battery saver

Three small web features the apps only had placeholders for:

- **My location:** the page that opens when the user taps their own location dot. It names where they are, how precise the fix is, and offers free roam (14f's split button) and Directions from here.
- **Weather:** a chip in the map's top-left corner with the temperature and air quality at the map's centre, which opens the current conditions.
- **Battery saver indicator:** a leaf in the same corner while battery saver is on.

Needs [02](02-layout.md) (the top-left slot), [10](10-place.md) (the place panel), [14f](14f-guidance-extras.md) (free roam) and [11](11-settings.md) (Map controls). It clones:

- `web/src/views/my-location/MyLocation.vue`, its slots in `components/place/PlacePanel.vue`, and `services/layers/markers/user-location-layer.ts` (tapping the dot opens it)
- `web/src/components/weather/WeatherControl.vue` and `WeatherDetailsDialog.vue`
- `web/src/services/weather.service.ts`, `web/src/lib/weather/weather-units.ts` and `lib/weather/aqi.ts`
- `server/src/controllers/environment/weather.controller.ts` (`GET /weather`) and `WeatherData` in `server/src/types/integration/weather.types.ts`
- `web/src/components/power/BatterySaverControl.vue`, `stores/power.store.ts` and `lib/power/power-saver.ts`
- `web/src/views/Map.vue`, which places `WeatherControl`, `BatterySaverControl` and `ScaleControl` top-left

## Scope

**In this phase:**

1. The top-left corner: the weather chip, then the battery saver leaf.
2. The weather details sheet.
3. The Weather row in Settings › Appearance › Map controls.
4. The My location page and opening it from the location dot.

**Deferred:**

- **The scale bar.** Neither app has a scale control yet; the corner leaves room for it after the leaf.
- **Extreme's roads-only map** (16b). The levels themselves are built (see *Battery saver levels*).

## Top-left corner (`views/Map.vue`)

A column at the top leading corner, under the safe area, on the same top line as the compass: the weather chip, then the leaf, 8 pt / 8 dp apart. Both fade in and out (the web's `TransitionFade`). On the wide layout the corner sits beside the floating card, as the web's desktop map does.

## Weather

### When it shows

All of:

- the Map controls setting **Weather** is Always (`controlSettings.weather`, default Always; stored per device as `map-control-weather`, not synced, as on the web)
- the map is at zoom 9 or closer (`MIN_ZOOM_LEVEL`)
- the last request for this area succeeded

While a request is in flight the chip hides (the web's `!loading`), then shows the new reading. A failure hides it silently: no toast, no error. A server without a weather integration answers 503, so the chip stays hidden there. The web also checks `integrationsStore.isWeatherActive`; the apps don't (see *Platform differences*).

### When it refreshes (`weather.service.ts`)

On every camera change, debounced by 500 ms. Below zoom 9 the reading clears at once. Otherwise it fetches when any of these holds:

- there's no cached reading
- the cached one is older than 10 minutes
- the map's centre has moved more than 25 km from where it was taken (haversine)

Otherwise the cached reading stays.

### Request

`GET /weather?lat=<centre lat>&lng=<centre lng>&lang=<app language's base code, e.g. en, es>`. Public; signed-in sessions get the higher rate limit. The answer is `WeatherData`:

```
locationName?, temperature, temperatureFeelsLike, temperatureMin?, temperatureMax?, humidity?, pressure?,
windSpeed? (m/s), windDirection? (deg), cloudiness? (%), visibility? (m), condition, conditionDescription,
conditionIcon, airQuality? { standard, index, severity 1–6, dominant, source?, stationName? }, timestamp,
sunrise?, sunset? (ISO 8601)
```

All temperatures are Celsius; the apps convert.

### Units (`weather-units.ts`)

- **Temperature:** whole degrees; Fahrenheit is `round(c × 9 / 5 + 32)` in imperial, else `round(c)`. A missing or NaN reading shows `–`.
- **Wind:** `round(m/s × 2.237)` mph, or `× 3.6` km/h. Direction as one of 16 compass points: `N NNE NE ENE E ESE SE SSE S SSW SW WSW W WNW NW NNW`, index `round(deg / 22.5) mod 16`.
- **Visibility:** miles (÷ 1609.34) or km (÷ 1000); whole from 10 up, one decimal below.
- Unit labels: `guidance.units.{mph,kmh,mi,km}`; `°F` / `°C`, `%` and `hPa` are symbols, not copy.

### Condition icon

From `condition`, `conditionDescription` (both lowercased) and whether `conditionIcon` ends in `n` (night), first match wins — `WeatherControl.vue`'s order, which both the chip and the sheet use:

| Match | Icon |
|---|---|
| condition has `thunder` or `storm` | cloud with lightning |
| `drizzle`: description `light` by day | sun behind rain cloud; else drizzle |
| `rain`: description `freezing` or `sleet` | hail / sleet |
| `rain`: `light` or `shower` by day | sun behind rain cloud |
| `rain`: `heavy`, `extreme` or `ragged` | heavy rain |
| `rain` | rain |
| `snow`: description `sleet` or `rain` | sleet; `heavy` → snowflake; else snow cloud |
| `mist`, `fog`, `haze`, `dust`, `sand`, `ash`, `smoke` | fog |
| `squall`, `tornado` | wind |
| `cloud`: description `few` or `scattered` | sun (moon at night) behind cloud; else cloud |
| `clear`, or nothing matched | sun, or moon at night |

### Chip

- The condition icon and the temperature with a degree sign (`8°`), the temperature in bold.
- Under it, when the reading has air quality: the severity word `weather.aqi.levels.<severity>` in small bold type, then a 6 pt dot in the severity colour.
- Accessibility label: `conditionDescription, 8°F` and, with air quality, ` • weather.airQuality: <word>` (the web's `title`).
- Tapping it opens the details sheet.

**Severity colours** (1–6): green, yellow, orange, red, purple, maroon (the web's forest, amber, compass, coral, violet, compass-900). They're a data scale, like transit line colours, so they don't follow the theme or Wallpaper colours.

### Details sheet (`WeatherDetailsDialog.vue`)

- **Title:** `locationName`, or `weather.title`. **Subtitle:** `weather.subtitle`.
- **Now:** the condition icon, the temperature large (`8°`), `conditionDescription` capitalised, and when both are present `H: 9°  L: 6°`.
- **Air quality**, when present: `weather.airQuality` as the label; the category word from the reading's own standard, `weather.aqi.categories.<standard>.<severity>`, falling back to `weather.aqi.levels.<severity>`; a line `<index> · weather.aqi.standards.<standard> · weather.aqi.dominant: weather.aqi.pollutants.<dominant>`; then `OpenAQ · <stationName>` or `OpenAQ` (required by OpenAQ's terms). The severity dot trails.
- **Readings**, each only when present: Feels like (`weather.feelsLike`, `5°F`), Humidity (`weather.humidity`, `78%`), Wind (`weather.wind`, `15 mph NNW`), Visibility (`weather.visibility`, `6.2 mi`), Pressure (`weather.pressure`, `1005 hPa`), Cloudiness (`weather.cloudiness`, `100%`). Feels like, humidity, wind speed, visibility and pressure hide at 0, as the web's truthiness checks do; cloudiness shows at 0.
- **Sun:** Sunrise (`weather.sunrise`) and Sunset (`weather.sunset`) in the device's short time format.
- The sheet shows the reading it opened with; it doesn't refresh while open.

## Battery saver levels (`power.store.ts`, `lib/power/power-saver.ts`)

- **Level** = the strongest of the choice (`power-saver`: off, normal, extreme), the battery's level (`power-saver-auto`: off unless enabled and unplugged; extreme at or under `extremeAt`, normal at or under `normalAt`) and the system saver, which counts as normal. Both keys are device-only, as on the web.
- **Normal:** 3D terrain, buildings, objects and shadows off; vehicle polls ×3; coarse fixes for location requests; nav power budget normal.
- **Extreme:** as normal, polls ×6, the app held dark, and animations off (iOS: root transaction without animations and `UIView.setAnimationsEnabled(false)`; Android: `rememberReduceMotion()` is true).
- **Settings › Behavior › Battery saver:** the level menu (description swaps to `lowBattery` while the battery holds it higher), then, when the device reports a battery, the auto switch and the two threshold menus (50/30/20/15 %, 15/10/5 %). Also in the palette as `batterySaver` and in Settings search.

## Battery saver indicator (`BatterySaverControl.vue`)

- **Shows** while battery saver is on, at any level or from the system saver, followed live.
- **Look:** a map control with the leaf glyph, the size of the compass. Label `powerSaver.indicator` ("Battery saver is on") for accessibility and the pointer tooltip.
- **Tap:** opens Settings › Behavior › Battery saver, as the web does. When only the system saver has it on, it shows `powerSaver.indicator` with `powerSaver.system` under it instead, anchored to the leaf.
- **The low-battery toast** (`powerSaver.autoOn.*`) shows as a banner (iOS) or snackbar (Android) when the battery steps the level above the choice.

## My location (`MyLocation.vue`)

**Opens** at `/location` (`AppRoute.myLocation`), by tapping the user's location dot on the map, or by a link. While open, the map stays where it is; nothing else is selected.

**Locating:** the page reads the app's location service. With no fix yet it shows the header's waiting line and disables the free-roam button.

**The place:** on the first fix, and only once per opening, it asks for the place there: `GET /places/details?lat=<lat>&lng=<lng>` (the web's `fetchPlaceDetailsByCoordinates`). Until it answers, and if it fails, the page is built from a place with just that point, so the panel still shows the coordinates. While it loads, the panel's loading placeholder shows under the header.

**Header** (replaces the place header):

- Title `myLocation.title` ("My location").
- Second line: `<label> · <accuracy>`, or `guidance.waitingForLocation` with no fix.
  - **Label:** the resolved place's name, else its formatted address (`formatAddress`), else the coordinates to 5 decimals: `35.22712, -80.84313`.
  - **Accuracy:** `myLocation.accuracy` with `{distance}` = the fix's horizontal accuracy through `bannerDistance` (14e) and `guidance.units.<unit>`: "Within 10 m", "Within 30 ft". Left out when the fix has no accuracy.

**Actions** (replace the place's action row):

- **Free roam split button** (14f): the main part reads `guidance.free.start.<mode>` ("Drive") with the mode's icon, for the remembered mode (`free-roam-mode`, default driving); the other part (`guidance.free.otherModes`, "Other ways to go") lists the two other modes the same way. Either starts free roam through guidance's permission flow (14e) and opens guidance. Disabled without a fix.
- **Directions** (`directions.directions`): From becomes Current location (the place's Directions rule, 14), and Directions opens.
- **Share** (`general.share`): the apps' share sheet with a link to the point, `/place/coords/<lat>/<lng>` (see *Platform differences*). Disabled without a fix.

**Below:** the place panel's body for the resolved place, as on any place page: at a glance, Details (address, coordinates, what3words and so on), widgets and sources. The title that stays pinned as the card scrolls reads `myLocation.title`.

## Strings

New: `powerSaver.system` ("Your phone's battery saver is on, so the map uses less power"), read only by the apps until the in-app levels ship. The rest exist: `myLocation.{title, accuracy}`, `guidance.waitingForLocation`, `guidance.units.*`, `guidance.free.start.*`, `guidance.free.otherModes`, `directions.directions`, `general.share`, `weather.*`, `powerSaver.indicator`, `settings.mapSettings.controls.{weather, visibility.always, visibility.never}`.

## Acceptance checks

1. At zoom 12 over New York the chip shows the temperature in the unit system's unit; changing Units flips it without a new request.
2. Zooming out past 9 hides the chip at once; zooming back in shows the cached reading without a request (within 10 minutes and 25 km).
3. Panning 30 km fetches again (one request, 500 ms after the camera settles).
4. With air quality in the answer, the chip shows the severity word and dot; the sheet shows the regional category (US: "Unhealthy for Sensitive Groups" at severity 3) and the OpenAQ line.
5. A failed or 503 answer hides the chip and shows nothing else.
6. Map controls › Weather › Never hides it; Always brings it back.
7. Low Power Mode / Battery Saver on shows the leaf within a second; off hides it. Tapping it explains battery saver.
8. Tapping the location dot opens My location: "My location", then the address and "Within 10 m" once the fix and place arrive.
9. Without a fix the second line reads "Waiting for your location…" and Drive is disabled.
10. Drive starts free roam; the other part lists Ride and Walk; after riding once, the button reads Ride.
11. Directions opens with From set to Current location.
12. Spanish: "Mi ubicación", "Precisión de 10 m", the weather sheet's labels.
13. VoiceOver / TalkBack read the chip as "overcast clouds, 8°F", the leaf as "Battery saver is on".

## Screenshots

Light and dark of each, under `/tmp/parchment-native/25/` (the repo keeps none), named `<platform>-<light|dark>-<name>.png`:

| Name | State |
|---|---|
| `map-weather` | the map at zoom 12 with the chip top-left |
| `map-weather-aqi` | the chip with an air-quality reading |
| `map-power` | the chip and the leaf, Low Power Mode / Battery Saver on |
| `weather-sheet` | the details sheet, with air quality |
| `my-location` | the page with an address and accuracy |
| `my-location-waiting` | no fix yet |
| `my-location-modes` | the split button's other modes open |

## Platform differences

- **The scale bar** isn't in the corner yet: the apps have no scale control.
- **The system saver** joins the levels as normal; the web can't see it. With only the system saver on, the leaf explains it in place, since the settings row wouldn't show why.
- **Weather isn't gated on the integrations list.** The apps load the configured integrations only for a signed-in user's own sealed configs (18), so they can't see the server's system-level OpenWeatherMap record; a server without one answers 503 and the chip stays hidden, which is the same outcome.
- **Share on My location** isn't on the web page: Apple Maps and Google Maps both offer sharing your location from its card, so the apps do. It shares the point's link, which opens the same place on the web and in the apps.
- **The sheet's icon mapping** is the chip's. The web's dialog has its own slightly different copy of the mapping; the apps use one.

## As built

- **iOS:**
  - **Corner:** `MapControls` holds a column under the status bar at the top leading side: `WeatherControl`, then `BatterySaverControl`. The clock holds the status bar's leading side, so the column starts at the map's top safe-area inset while the compass stays beside the battery. On the wide layout it sits at the map's top leading corner. The column carries `.refreshesWeather()`, which asks `WeatherStore` 500 ms after each camera rest (`MapStore.restCount`), and waits for the engine on the first run, since the launch camera never rests through a gesture.
  - **Chip:** a glass capsule (`.glass`, large) with the condition's SF Symbol (hierarchical, label colour), the temperature in bold rounded digits, and the severity word and dot under it. Symbols: `sun.max`, `moon.stars`, `cloud`, `cloud.sun`, `cloud.moon`, `cloud.rain`, `cloud.sun.rain`, `cloud.heavyrain`, `cloud.drizzle`, `cloud.sleet`, `cloud.snow`, `snowflake`, `cloud.fog`, `wind`, `cloud.bolt.rain` (all `.fill`).
  - **Sheet:** a grouped `List` at medium and large detents, titled with the location and `weather.subtitle` as the navigation subtitle: a Now row (44 pt symbol, large rounded temperature, description, H/L), an air-quality row, the readings as `LabeledContent` rows with symbols, and Sunrise / Sunset in the short time style.
  - **Leaf:** a `MapControlButton` with `leaf.fill` in green. `PowerStore` follows `NSProcessInfoPowerStateDidChange` and `UIDevice`'s battery notifications; `PowerSaver` in `lib/power` holds the level logic.
  - **My location:** `PlacePanel` takes `PlacePanelSlots` (title, header, actions). The actions are Maps' action tiles: a prominent free-roam tile (`Menu` with `primaryAction`; a long press lists the other two modes), then Directions and Share. Without a fix the panel shows the waiting line and the disabled tiles over the loading placeholder. A tap within 30 pt of the location dot opens it, except while guidance has decluttered the map.
  - **Settings:** Appearance › Map controls › Weather (Always, Never), found by Settings search.
  - **Debug launch options:** `-low-power-mode YES` shows the leaf, since the Simulator can't switch Low Power Mode, and `-power-saver normal|extreme` picks a level; `-weather-details YES` opens the sheet on the first reading.
- **Android:**
  - **Corner:** `MapScreen`'s top-start column, faded with the rest of the map chrome and level with the compass under the status bar: `WeatherControl`, then `BatterySaverControl`, 8 dp apart. `WeatherControl` asks `WeatherStore` 500 ms after each `cameraIdles`.
  - **Chip:** a 12 dp rounded `surfaceContainer` tile at the small FAB's 3 dp elevation, matching the map buttons: an 18 dp Material Symbol and the temperature in bold `labelLarge`, with the severity word in 10 sp and a 6 dp dot under it. Symbols: `sunny`, `clear_night`, `cloud`, `partly_cloudy_day`/`_night`, `rainy`, `rainy_light`, `rainy_heavy`, `weather_mix`, `weather_snowy`, `ac_unit`, `foggy`, `air`, `thunderstorm`.
  - **Sheet:** a `ModalBottomSheet` titled `titleLarge` with the subtitle, a Now block (48 dp symbol in the primary colour, `displaySmall` temperature), the air-quality row (`airwave`), then 48 dp reading rows with trailing values, and Sunrise (`wb_twilight`) / Sunset (`nights_stay`) in the system time format.
  - **Leaf:** a `MapControlButton` with `ic_eco`; the system-only case shows a persistent `RichTooltip`. `PowerStore` (in `AppContainer`) follows `ACTION_BATTERY_CHANGED` and `ACTION_POWER_SAVE_MODE_CHANGED`; the level logic is `core`'s `lib/power/PowerSaver.kt`. Battery Saver also switches the system to dark theme, so the leaf is usually seen on the dark map.
  - **My location:** `PlacePanel` takes `PlacePanelSlots` (header, actions). The actions are an M3 Expressive `SplitButtonLayout` (leading: the mode's icon and `guidance.free.start.<mode>`; trailing: a chevron opening a `DropdownMenu` of the other two modes), then tonal Directions and Share. The mode is `free-roam-mode`, now exposed as `AppContainer.freeRoamMode`. The fix comes from `rememberLiveLocation()`, which listens to every enabled provider while the page is open. A tap within 30 dp of the location dot opens the page, except in guidance. The route owns its header controls (`SheetMeta.headerControls`), so the sheet shows one close button.
  - **Settings:** Appearance › Map controls › Weather (Always, Never), found by Settings search.
- **Not run live:** the long press on iOS's Drive tile (the other modes) isn't scriptable in the Simulator, so `ios-*-my-location-modes` wasn't shot. On Android the waiting state wasn't shot: the read-only emulator, after location permission was revoked, came back without the screenshot session and didn't open the link; it's the same panel path as iOS's, which was shot. Both apps got air quality only from a screenshot proxy's fixture (Delhi, India AQI 168), because production returns none now. Low Power Mode was forced on iOS by `-low-power-mode`; Battery Saver was really switched on in the Android emulator.

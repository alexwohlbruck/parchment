# Pending native release notes

Changelog bullets for the iPhone and Android apps, held back from `CHANGELOG.md` while the apps are unreleased. When the native apps ship, move these under `## [Unreleased]` in `CHANGELOG.md` (same headings) and delete this file.

### Added

* See your phones and tablets on the map with your friends, and tap one to open it.
* See your signed-in phones and tablets under Devices in Lookout, with their last location and battery, and ask any of them for a fresh location.
* Opening a friend's page asks their phone for a fresh location and keeps it current while you watch.
* New setting: Let me know when friends check my location. Friends won't see you on their map, and you get a notification when they open your page.

* iPad and Android tablets: guidance keeps the next turn and your trip in a column beside the map, with larger turn and speed signs.
* iPhone: transit guidance on the Lock Screen and in the Dynamic Island shows the line, a countdown to your ride and the stops left.
* iPhone: count down to a departure on the Lock Screen from any departure row.
* iPhone: ask Siri or Shortcuts for directions to a saved place, directions home or the next departures at a saved stop.
* iPhone: saved places show up in Spotlight, and Control Center gets Directions home and Search buttons.
* iPhone: Parchment links open in the app, and Apple Maps can hand directions to Parchment.
* iPhone: share a Google or Apple Maps place to Parchment to save it to a collection.
* Long-press Parchment's app icon for Search, Directions and directions to your Home and Work.
* Find your saved places, routes, canvases and recent searches from your phone's system search.
* Android: guidance shrinks to a picture-in-picture window with the next turn when you leave the app.
* Android: select text in any app and choose Search in Parchment.
* Open GPX, KML, KMZ and GeoJSON files from other apps as a new canvas.
* Get directions to a contact's address from the directions field.
* iPhone: continue a place, directions or canvas on your Mac or iPad with Handoff.
* iPhone: Visual Intelligence finds your saved places in what the camera or a screenshot shows.
* New app icon, with dark and tinted versions on iPhone and a themed icon on Android.
* iPhone and Android: pull up the guidance card to see your whole trip, every turn and stop, with where you are on it.
* Leave by widget: when to leave for where you're likely headed next, counting down on its own.
* Nearby departures widget: what's leaving from the stations closest to you, by line, with alerts marked.
* Line status widget: stays quiet until a line you ride has delays or changes.
* Want to go widget: places from your list of places to try that are open now and close by.
* Friends widget: where friends sharing with you are, how far away, and how recently.
* Around you widget: a map of your surroundings with friends and saved places on it.
* Your week widget: how far you moved this week, new places, and how you got around each day.
* iPhone and Android: Google Maps-style links for directions, search, a place or a map view open in the app.
* CarPlay and Android Auto: your map, places, search and turn-by-turn directions on the car's screen, with the next turn in the instrument cluster.
* CarPlay: Home and Work on the Dashboard open their route in one tap.
* Phones on their side keep the map in view, with the search card at the side instead of a sheet over the map.
* Foldables: the card stays clear of the hinge when half open, tabletop shows the map above the fold, and a flip phone's cover screen shows the map with a search button.
* iPhone and Android: switch the speed display from the guidance menu while driving or cycling.
* Android: canvases get a Select tool, and data sources show their names and descriptions.
* iPhone and Android: new accounts get a short setup after signing in, for your name and username, look and units, recovery words and a passkey, and OpenStreetMap.
* iPhone and Android: approve apps that ask to use your Parchment account.
* iPhone and Android: send feedback with screenshots from the account menu.
* iPhone and Android: filter guidance voices by region and gender.
* iPhone and Android: pick Ask's model from a searchable list, and choose how much it thinks, in the OpenRouter integration.

### Changed

* New iPhone and Android apps replace the old mobile apps.
* Android Auto: a fresh driving look, with a green turn card, a blue route that clears behind you and a heading arrow on a tilted map.
* Android Auto: places show Home, Work and recent icons with drive times, and route options show how much slower each is and which road it takes.
* Android Auto: a map button shows the rest of your trip while you drive, and Done closes guidance when you arrive.
* Android: turning on location history no longer asks for physical activity access.

### Fixed

* Android Auto: the car map looks like the phone's, with 3D terrain, trees, landmarks, bridges and building shadows, and follows your map settings.
* Android Auto: the Start button shows on every car screen.
* Android: Library and Navigation tiles on the home sheet have their colored icons back.
* Android: Settings pages have their colored icons back.
* Android Auto: moving or zooming the map no longer closes Parchment.
* Android Auto: the map no longer turns black once you start navigating.
* Android Auto: the car map opens where you are, or near Home until your location arrives, instead of on open ocean.
* Android Auto: after you arrive, the map goes back to your location instead of staying in driving view.
* Android Auto: with location on, the car waits for your position instead of asking you to allow location.
* Android Auto: directions are named after the place you chose, so the turn card shows its name.
* Android Auto: long place names show from the start, shortened at the end only when they don't fit.
* Android Auto: when you arrive, tap Done to end directions and go back to the map.
* Android Auto: the car map opens zoomed in on your location, with your dot in the middle.
* Navigation starts turn-by-turn right away from your current location instead of waiting several seconds for a new GPS fix.
* iPhone and Android: connection and timeout errors now say what went wrong, and an empty canvas list offline says new canvases sync later.
* Android: pulling up the guidance card no longer shifts the map while you navigate.
* iPhone: a map note you report or whose author you block leaves the map right away, and a wrong code when deleting your account says so.
* Android: the compass and map info buttons match the other map buttons in light and dark.
* iPhone and Android: a link to a page the app doesn't have opens the map with a short notice instead of an error page.
* Android: the compass and map buttons move below the Continue guidance banner instead of hiding behind it.
* Opening a map file while signed out now says you need to sign in.
* Route lines over sloping bridges have smooth edges.
* Android: buttons and lists in the guidance card and other sheets respond to every tap again, the steps list scrolls, and turning the phone while navigating no longer closes the app.
* Location history: deleting a single point waiting to upload now says "1 point" instead of "1 points".

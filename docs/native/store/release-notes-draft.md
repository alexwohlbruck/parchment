# First native release: "What's new" draft

Draft for Alex to review. Nothing here has been sent to a store. The text inside each fenced block is exactly what
would be pasted; the counts are measured on that text (Unicode characters, plus UTF-8 bytes because
`scripts/changelog.sh` cuts by bytes).

Sources: `CHANGELOG.md` `[Unreleased]`, [`release-notes-pending.md`](../release-notes-pending.md), the specs in
[`features/`](../features/) and [`parity.md`](../parity.md).

**Left out on purpose:**

- CarPlay (entitlement not granted) and Android Auto (see *Android Auto* below).
- Anything that needs push on iOS (`PARCHMENT_PUSH: "NO"` in `ios/project.yml`): "Let me know when friends check
  my location", asking a device or a friend's phone for a fresh location, and Share arrival (friends hear about it
  by notification).
- Web-only and self-hosting items (`GOOGLE_MAPS_API_KEY`, "Web: …" fixes), and fixes to bugs users of a first
  release never saw (timeline naming, Mac glass glitches, Wear OS overflow and so on).
- Mac: the release workflow (as being changed in this branch) uploads a Mac Catalyst build too, so App Store
  Connect will want a separate macOS "What's New". It is below.

## Release title (pick one)

1. **Native mobile apps** (recommended: names exactly what shipped)
2. **Native iPhone and Android**
3. **Phone and watch apps**

## App Store: What's New (iOS, iPadOS, watchOS)

Characters: **2,115** of 4,000 (UTF-8 bytes: 2,165).

```text appstore
Parchment is now a native app for iPhone, iPad and Apple Watch, built from the ground up to replace the old app.

Maps and places
• Detailed maps with 3D terrain, buildings and landmarks, in light and dark
• Satellite imagery and street-level photos
• Search for a place or a category, then see its hours, reviews, photos and how to book
• Save map areas for when you have no connection
• Add notes and fix places on OpenStreetMap

Getting there
• Directions for driving, walking, cycling and transit, with turn-by-turn voice guidance
• Live departures from the stops near you
• Transit guidance on the Lock Screen and in the Dynamic Island, with a countdown to your ride and the stops left
• Pull up the guidance card to see your whole trip, every turn and stop
• On iPad, the next turn and your trip stay in a column beside the map

Your places and friends
• Collections, routes and canvases, encrypted end to end and shared with the friends you choose
• See friends who share their location with you, and share yours for as long as you like
• Record where you go and look back on it in Timeline
• Ask questions about places and getting around, and see the answers on the map
• Bring your saved places from Google Takeout or an Apple Maps guide

Apple Watch
• A live map, search, nearby departures and turn-by-turn directions on your wrist, even with your iPhone at home
• Bus and train trips guided on the watch, with a tap when it's time to get off
• Complications and Smart Stack widgets for when to leave, the way home and the next departures
• Record the path you walk and retrace it back, even with no signal
• Save map areas to the watch for when you're out of range

Around your iPhone
• Widgets for when to leave, nearby departures, line delays, friends, places to try and your week
• Ask Siri or Shortcuts for directions home, to a saved place, or the next departures
• Saved places in Spotlight, and Directions home and Search in Control Center
• Open Parchment links, GPX, KML and GeoJSON files, and places shared from Google or Apple Maps
• Pick up a place or a route on your iPad or Mac with Handoff
```

### macOS (Mac Catalyst build)

Characters: **381** of 4,000.

```text macos
Parchment is now a native Mac app.

• Looks like Maps on macOS, with a glass sidebar and places and directions in floating cards
• Choose how your mouse and trackpad move the map, like Apple Maps or like the web
• Detailed 3D maps, directions for every way you travel, and live departures nearby
• Your collections, routes and canvases, encrypted end to end and shared with friends
```

## Google Play: What's new (phone, tablet, Wear OS)

Characters: **413** of 500 (UTF-8 bytes: 425). Most notable first.

```text play
Parchment is now a native Android app, rebuilt from scratch.
• Driving, walking, cycling and transit directions with voice guidance
• Live departures nearby, and widgets for when to leave
• Detailed 3D maps, satellite and offline areas
• Places shared with friends, encrypted end to end
• See friends who share their location with you
• Wear OS: map, search and turn-by-turn on your watch, even without your phone
```

The same text goes to the Wear OS track (`whatsNewDirectory` is shared), so the watch line reads fine there too.

## What CI would send as-is

`native-release.yml` writes the notes with `scripts/changelog.sh latest --plain 4000` (TestFlight "What to Test", for the iPhone and the Mac builds)
and `latest --plain 500` (Play `whatsnew-en-US`, used for the phone and the Wear OS tracks). `latest` is the newest released section, so for this release it
is today's `[Unreleased]` after `deploy.sh` retitles it. `--plain` drops heading markers, turns `* ` into `• ` and
keeps whole lines within the byte limit. Run against today's `[Unreleased]`, it gives:

- **Play (500 bytes):** the word `Added` and the first three bullets: mouse and trackpad map handling on Mac, iPad
  and Android, then two Apple Watch and Wear OS bullets (departures, search). Nothing says the apps are new.
- **TestFlight (4000 bytes):** about the first 30 bullets of `### Added`, all watch features. The section is 13,488
  bytes, so every `### Changed` and `### Fixed` line is cut, along with everything in `release-notes-pending.md`.

Two other gaps:

- **App Store "What's New" isn't set by CI.** `testflight-notes.ts` fills TestFlight's "What to Test" only. The
  App Store version's notes are typed into App Store Connect when the version is submitted. This draft is for that.
- **The 500-byte cut counts bytes,** so each `•` (3 bytes) costs 3 of Play's 500 characters. It errs short, never
  over.

### What to move into `[Unreleased]` for CI to send something sensible

[`release-notes-pending.md`](../release-notes-pending.md) says to move its bullets under `[Unreleased]` in the
release that first turns on `NATIVE_RELEASE`. When you do:

1. **Put the replacement line first.** Move `* New iPhone and Android apps replace the old mobile apps.` to the
   top of `### Added` (it sits under `### Changed` in the pending file). Play's 500 bytes take only the first few
   lines, so the top three bullets are effectively the Play notes.
2. **Move the bullets that ship:** all of the pending `### Added` except the two CarPlay lines and the three
   push-only friend/device lines (fresh location on a friend's page, devices on demand, "Let me know when friends
   check my location") while iOS push is off; the pending `### Changed` and `### Fixed`.
3. **Hold back** `CarPlay and Android Auto: …` and `CarPlay: Home and Work on the Dashboard …` until the
   entitlement and the Play car review are through. Keep them in `release-notes-pending.md`.
4. **Expect the TestFlight cut to stay a watch list** unless the phone bullets go above the watch bullets in
   `### Added`. CHANGELOG order is the only lever the script has.

Even with that, CI sends a changelog, not a first-release pitch. For the first release, paste the App Store text
above into App Store Connect, and either paste the Play text into the Play Console release or, as a one-off, write
it to `play-release-notes/whatsnew-en-US` instead of the script's output.

## Android Auto

Not usable on Play without review. From [14h](../features/14h-carplay-android-auto.md) *Decisions for the user* 2:
the app must be opted into Android Auto in the Play Console (Advanced settings → Form factors), accept its terms,
and pass the car app quality review (`NF-1`–`NF-9`, `MR-1`, `VC-1`, `DD-1`, `ST-1`). Until then Android Auto
doesn't list the app for users; it shows only with Android Auto's "Unknown sources" developer setting.

**Flag:** the phone bundle already declares the car app (`ParchmentCarAppService` with the `NAVIGATION` category
and `com.google.android.gms.car.application` in `android/app/src/main/AndroidManifest.xml`). Play checks bundles
that declare Android Auto support against the opt-in, which may hold back or reject the phone release. Choose one
before the first upload:

- opt in and accept that car review can delay the phone release (14h notes this), or
- leave the car service out of release builds for this version.

Either way, don't mention Android Auto in these notes.

## Wear OS

The workflow in this branch builds `:wear:bundleRelease` and uploads it to Play's `wear:` track. Play still
needs the Wear OS form factor turned on in the Play Console, Wear screenshots and its own Wear quality review
before the watch app reaches users. See [`listing.md`](listing.md) (*Wear OS listing notes*). If the Wear review
hasn't passed when the phone release goes out, the Wear OS line in the Play notes promises something users can't
get yet: drop it.

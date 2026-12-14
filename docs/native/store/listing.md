# Store listing draft

Draft metadata for the first native release of `app.parchment` on the App Store (iOS, iPadOS, watchOS) and Google
Play (phone, tablet, Wear OS). Nothing here has been entered in App Store Connect or the Play Console. The text in
each fenced block is exactly what would be pasted, and its count was measured on that text
(see *Measuring* at the end). Limits are in Unicode characters.

Companion: [`release-notes-draft.md`](release-notes-draft.md).

## Blockers

URLs checked read-only on 2026-12-13 (`curl -sI` / `curl -s -o /dev/null -w '%{http_code}'`):

| URL | Status | Note |
|---|---|---|
| `https://parchment.app` | 200 | Landing page. Use as marketing URL / website |
| `https://www.parchment.app` | 301 → `parchment.app` | |
| `https://parchment.app/privacy`, `/terms`, `/support` | **404** | |
| `https://map.parchment.app` | 200 | The web app |
| `https://map.parchment.app/privacy`, `/terms` | 200, **but not a page** | `_redirects` sends every path to `index.html`; the body is byte-identical to a made-up path. The web router has no `/privacy` or `/terms` route |
| `https://docs.parchment.app` | 307 → `/introduction` (200) | Docs. No privacy page (`/privacy` 404); the docs repo has none either |
| `https://github.com/alexwohlbruck/parchment/issues` | 200 | Usable as a support URL today |

1. **No privacy policy exists anywhere.** Both stores require a privacy policy URL, Apple for every app and Play for
   any app that handles personal or sensitive data (location, contacts, account data). The sign-in screen on all
   three apps already says "By continuing, you agree to Parchment's Terms of Service and Privacy Policy"
   (`auth.signIn.termsAndPrivacy`), with no link and no page behind it. Publish a policy (suggested:
   `https://parchment.app/privacy`) covering background location, location sharing with friends, Timeline, contacts
   lookup, photos for feedback, Ask (questions sent to an AI model via OpenRouter), third-party providers, end-to-end
   encryption, retention and deletion. Then link it from the sign-in line.
2. **No terms of service page,** though sign-in says the user agrees to them. Same fix (`/terms`).
3. **No support page or contact email.** Apple requires a support URL that leads to contact information. Options:
   a `parchment.app/support` page with an email, or GitHub Issues for now (works, but asks users for a GitHub
   account). Play requires a contact email; no public `@parchment.app` address appears anywhere in the repo.
   **Contact for now:** `alexwohlbruck@gmail.com`, as the policy drafts give it.
4. **Users can't delete their own account.** Apple 5.1.1(v) requires in-app account deletion for apps that create
   accounts, and Play requires an in-app path plus a web URL for deletion requests (Data safety form). The server's
   `DELETE /users/:id` refuses the caller's own id (`errors.user.cannotDeleteSelf`), and no app or web screen offers
   it. Needs a "Delete account" flow on all three apps and a web page or form Play can link to.
   **Done:** Delete account ships on every app and the web; Play's URL is `https://map.parchment.app/delete-account`.
5. **Paid tiers bought outside the app (Apple).** Library, Lookout and others show "Upgrade to Basic / This feature
   requires a Basic subscription" (`LibraryView.swift`, `LookoutView.swift`) when the account's role lacks access, and
   subscriptions are sold on the web through Polar. App Store 3.1.1 / 3.1.3(b) let an app unlock what was bought
   elsewhere only if it is also offered by in-app purchase, and the app must not point users to buy outside. The
   upgrade banner names a tier but has no button, which helps; if billing is on in production, expect review to
   question it. Either add StoreKit subscriptions, or make sure the reviewer account and the default plan don't hit
   the banner and that no screen mentions buying. Play allows access to content bought elsewhere, but not
   steering to an outside payment link.
6. **Moderation for user content.** Apple 1.2 requires a way to report offensive content and block abusive users
   when the app shows user-generated content (Mangrove reviews, OpenStreetMap notes and comments, friends' names
   and photos, shared collections). Removing a friend covers blocking for friends; reviews and notes have no report
   action in the apps. Play's generative-AI policy similarly expects users to be able to flag offensive Ask answers
   in the app. The in-app feedback form (28d) is a partial answer; a "Report" action on reviews, notes and Ask
   answers would close it.
7. **App Review sign-in.** Sign-in is by email code or passkey, so App Review and Play's app access section need a
   demo account that can sign in without a mailbox (or a fixed code). The account should have a sample library,
   friends and Timeline so the reviewer sees the features described below.
8. **Android Auto opt-in.** The phone manifest declares the Android Auto car service (`NAVIGATION` category), and
   nothing strips it from release builds the way `strip-carplay.sh` does for CarPlay. Opt in and pass the car
   review, or leave the service out of this release. See `release-notes-draft.md` (*Android Auto*).

## App Store Connect

### Name and subtitle

| Field | Text | Chars | Limit |
|---|---|---|---|
| Name | `Parchment Maps` (existing record name) | 14 | 30 |
| Subtitle | `Private maps and directions` | 27 | 30 |

Alternative subtitles: `Maps, transit and directions` (28), `Maps mapped by locals` (21).

The home-screen name stays `Parchment` (`CFBundleDisplayName`).

The Mac Catalyst build is a macOS platform version of the same app record, with its own promotional text,
description, keywords and screenshots. Reuse the texts below, swapping "iPhone, iPad and Apple Watch" for "Mac" in the
promotional text and leaving out *On your wrist* and *Around your iPhone* in the description.

### Promotional text

```text promo
Directions for every way you travel, live departures nearby, and saved places kept private and shared only with friends you choose. Now on iPhone, iPad and Apple Watch.
```

### Description

```text as-description
Parchment is a map that keeps what you save to yourself. Your places, routes and friends are encrypted end to end, and you choose who sees them.

Get there
Directions for driving, walking, cycling and transit, with turn-by-turn voice guidance, lane guidance and faster routes offered along the way. Transit trips show live departures, a countdown to your ride on the Lock Screen and in the Dynamic Island, and a tap when it's time to get off.

Find places
Search for a place or a category like coffee or groceries. Each place shows whether it's open, its hours, reviews, photos and how to book. Ask questions like "quiet coffee shops to work from" and see the answers on the map.

See the world
Detailed maps with 3D terrain, buildings and landmarks, satellite imagery, photorealistic 3D and street-level photos, in light and dark. Save map areas for when you have no connection.

Keep your places
Save places to collections, plan routes, and draw your own maps with canvases. Bring your saved places from Google Takeout or an Apple Maps guide. Share a collection with friends, or with anyone by link.

Friends
See friends who share their location with you, and share yours for an hour, a day or until you stop. Only the friends you pick can read it.

Timeline
Record where you go and look back on each day: where you stayed, how you got around and how far you moved.

On your wrist
On Apple Watch, a live map, search, nearby departures and turn-by-turn directions, even with your iPhone left at home. Complications and Smart Stack widgets show when to leave and the next departures. Record the path you walk and retrace it, even with no signal.

Around your iPhone
• Widgets for when to leave, nearby departures, line delays, friends, places to try and your week
• Ask Siri or Shortcuts for directions home, to a saved place, or the next departures
• Saved places in Spotlight, and Directions home and Search in Control Center
• Open GPX, KML and GeoJSON files, and places shared from Google or Apple Maps
• Pick up a place or a route on your iPad or Mac with Handoff

Mapped by locals
Parchment is built on OpenStreetMap, the map made by millions of people. Add notes and fix places right from the app.

Parchment is open source. You can use parchment.app or run your own server.
```

### Keywords

Apple already indexes the name, so "parchment" and "maps" are left out. No spaces after commas.

```text keywords
directions,transit,gps,navigation,offline,openstreetmap,osm,bus,train,subway,private,friends,hiking
```

### Categories, URLs and copyright

| Field | Value |
|---|---|
| Primary category | Navigation (matches `LSApplicationCategoryType` `public.app-category.navigation`) |
| Secondary category | Travel |
| Support URL | **Blocker 3.** Proposed `https://parchment.app/support` (404 today). Stopgap: `https://github.com/alexwohlbruck/parchment/issues` (200) |
| Marketing URL | `https://parchment.app` (200) |
| Privacy policy URL | **Blocker 1.** Proposed `https://parchment.app/privacy` (404 today) |
| Copyright | `2026 Alex Wohlbruck` (Apple asks for the year then the owner, without ©). If a company holds the rights, use its legal name. The landing page footer says "© 2026 Parchment", which isn't a legal entity unless one is registered |

### Age rating (Apple's 2025 questionnaire)

Answers based on what the apps do today:

| Question | Answer | Why |
|---|---|---|
| Parental controls | No | None in the app |
| Age assurance | No | No age check at sign-up |
| Unrestricted web access | No | Links open the place's own website, a review source or a project page in Safari View; there is no address bar or general browsing. Ask reads web pages on the server and cites them; it doesn't browse for the user |
| User-generated content | **Yes** | Mangrove reviews (read and write), OpenStreetMap notes and comments, friends' display names and photos, shared collections and canvases, public links |
| Messaging and chat | No | No user-to-user messages. Friends exchange locations and shared items only. Note comments are public on OpenStreetMap, covered by UGC |
| Advertising | No | No ads |
| Profanity or crude humour | None | Possible only inside UGC, answered above |
| Horror or fear themes | None | |
| Alcohol, tobacco or drug use or references | None | Search lists bars and shops by category, which Apple doesn't count as references to use |
| Medical or treatment information | None | Hospitals and pharmacies appear only as places |
| Health or wellness topics | None | Climb and distance totals aren't health content |
| Sexual content or nudity | None | |
| Violence (cartoon, realistic, graphic) | None | |
| Simulated gambling, gambling, contests, loot boxes | None | |

**Expected rating: 4+**, unless App Store Connect's calculator raises apps with user-generated content. If it
offers a higher rating because of the UGC answer, accept it rather than changing the answer. Location sharing with
friends has no question of its own in Apple's form; it belongs in the App Privacy section (Precise Location,
linked to the user, used for app functionality) and in the review notes.

AI ("Ask"): Apple's questionnaire has no separate AI question. Ask's answers count as content the app shows, so
review applies guideline 1.2's moderation expectations to it too (blocker 6).

### Content rights

**Does your app contain, show, or access third-party content?** Yes.
**Do you have all necessary rights?** Yes, under these licences and terms, with credits in the map's "i" (About,
29) and on place pages:

| Content | Source | Terms | Where credited |
|---|---|---|---|
| Base map, places, addresses, trails | OpenStreetMap | ODbL 1.0, attribution required | About → Powered by, map credits |
| Transit schedules and live data | Transitland and agency feeds | Each feed's licence (mixed) | About → Open source (open data) |
| Addresses | OpenAddresses | Mixed per source | About |
| Place facts | Wikidata | CC0 | About |
| Photos and summaries | Wikimedia Commons, Wikipedia | CC BY-SA 4.0 (per file) | Place photo credit |
| Street-level photos | Mapillary | CC BY-SA 4.0 | Street view |
| Terrain | Mapterhorn | Its attribution terms | Map credits |
| Tiles and satellite | MapTiler, Esri, USGS / USDA NAIP, Natural Earth, RESOLVE Ecoregions (CC BY 4.0) | Provider terms | Map credits |
| Photorealistic 3D, place details and photos (optional) | Google Maps Platform | Google Maps Platform terms; the map credits list Google's data providers while 3D is shown | Map credits, place page |
| Place details | Foursquare | Foursquare Places terms | Place page |
| Reviews | Mangrove | Open licence of mangrove.reviews | Reviews tab |
| Weather and air quality | OpenWeatherMap, OpenAQ, Copernicus CAMS | Provider terms | Weather sheet |
| 3D landmarks | Open Landmarks | Licence unknown (About shows none) | About |

**Check before answering Yes:** the licences of Open Landmarks and Transitland's feeds are listed as unknown or
mixed in `web/src/lib/about/credits/open-source.json`. Confirm both allow redistribution in a commercial app, and
confirm the Google Maps Platform, Foursquare and Esri accounts used in production allow mobile app use.

## Google Play

### Main store listing

| Field | Text | Chars | Limit |
|---|---|---|---|
| App name | `Parchment Maps` | 14 | 30 |

Short description:

```text play-short
Directions, live transit and 3D maps, with your places private and encrypted
```

Full description (Play shows plain text; same structure as the App Store's, with Android's own features):

```text play-full
Parchment is a map that keeps what you save to yourself. Your places, routes and friends are encrypted end to end, and you choose who sees them.

Get there
Directions for driving, walking, cycling and transit, with turn-by-turn voice guidance, lane guidance and faster routes offered along the way. Guidance keeps going in a picture-in-picture window when you switch apps, and transit trips count down to your ride with the stops left.

Find places
Search for a place or a category like coffee or groceries. Each place shows whether it's open, its hours, reviews, photos and how to book. Ask questions like "quiet coffee shops to work from" and see the answers on the map.

See the world
Detailed maps with 3D terrain, buildings and landmarks, satellite imagery, photorealistic 3D and street-level photos, in light and dark. Save map areas for when you have no connection.

Keep your places
Save places to collections, plan routes, and draw your own maps with canvases. Bring your saved places from Google Takeout or an Apple Maps guide. Share a collection with friends, or with anyone by link.

Friends
See friends who share their location with you, and share yours for an hour, a day or until you stop. Only the friends you pick can read it.

Timeline
Record where you go and look back on each day: where you stayed, how you got around and how far you moved.

On your wrist
On Wear OS, a live map, search, nearby departures and turn-by-turn directions, even with your phone left at home. Tiles and complications show when to leave and the next departures. Record the path you walk and retrace it, even with no signal.

Around your phone
• Widgets for when to leave, nearby departures, line delays, friends, places to try and your week
• Long-press the app icon for Search, Directions, Home and Work
• Select text in any app and choose Search in Parchment
• Open GPX, KML, KMZ and GeoJSON files and Google Maps links
• Made for tablets, foldables and laptops, with a mouse and keyboard

Mapped by locals
Parchment is built on OpenStreetMap, the map made by millions of people. Add notes and fix places right from the app.

Parchment is open source. You can use parchment.app or run your own server.
```

If the Wear OS app doesn't ship with this release, drop the *On your wrist* paragraph.

### Category and contact details

| Field | Value |
|---|---|
| App or game | App |
| Category | Maps & Navigation |
| Tags (up to 5) | Navigation, Public transit, Maps, Travel, Hiking (pick from Play's list) |
| Email | **Blocker 3.** Required; no public address exists yet |
| Website | `https://parchment.app` (200) |
| Phone | Optional, leave empty |
| Privacy policy | **Blocker 1.** `https://parchment.app/privacy` once published |
| Account deletion URL (Data safety) | `https://map.parchment.app/delete-account` (public; links to the in-app and web paths) |

### Wear OS listing notes

- **Same listing, same package.** `:wear` uses `applicationId` `app.parchment`, so Wear OS shares this listing. Turn
  on the Wear OS form factor in Play Console (Test and release → Advanced settings → Form factors), accept the Wear
  OS terms, and upload at least one Wear OS screenshot (1:1, at least 384 × 384, no device frame or
  transparency). Play reviews Wear OS apps against its Wear quality guidelines separately; a failed Wear review
  doesn't block the phone app.
- **Release.** The workflow in this branch builds `:wear:bundleRelease` and uploads it to the `wear:` track with
  its own version code (the phone's plus 10,000,000), so only the form factor opt-in and screenshots are manual.
- **Standalone.** The manifest sets `com.google.android.wearable.standalone = true`, and the watch signs in by code
  without the phone (31j), which Play's standalone label needs.
- **Description.** Play shows the main description on watches. The *On your wrist* paragraph covers it; Wear-only
  copy isn't supported.
- **Minimum.** Wear OS 5 (API 34); Wear OS 7 adds widgets and the status chip (31). Galaxy Watch 4+ and Pixel Watch
  run it.

### Content rating (IARC questionnaire)

Category: **All Other App Types** (not a game, not social or communication as its main purpose).

| Question | Answer | Why |
|---|---|---|
| Violence, fear, sexuality, language, controlled substances, crude humour | No | None in the app's own content |
| Gambling or simulated gambling | No | |
| Does the app allow users to interact or exchange content with other users? | **Yes** | Friends, shared collections, public links, reviews, OSM notes |
| Can users communicate with each other, such as chat or messages? | No | No user-to-user messaging |
| Does the app share the user's current physical location with other users? | **Yes** | Friends' live location, sharing arrival |
| Does the app allow users to purchase digital goods? | No | No purchases in the Android app |
| Does the app contain unrestricted internet access? | No | Links open specific pages in a Custom Tab |
| Is the app a web browser or search engine? | No | It searches places, not the web |

**Expected rating:** ESRB Everyone, PEGI 3, USK 0, ClassInd L, ACB G, with the interactive elements **Users
Interact** and **Shares Location**. IARC sets ratings by content, so interaction raises no age band; it adds the
notices.

Related Play declarations to fill in at the same time:

- **Data safety:** precise and approximate location (collected, shared with friends the user picks, encrypted in
  transit and end to end), contacts (read on device to find an address, not collected), photos (feedback
  screenshots), user IDs, app activity (searches, Ask questions). Data deletion: blocker 4.
- **Location permissions:** background location for Timeline recording and sharing with friends after the app is
  closed, with the in-app disclosure (18d) and a video of it for review.
- **Foreground service types** (navigation and location for guidance and sharing).
- **Generative AI:** Ask produces AI-generated text; Play expects a way to report offensive output (blocker 6).
- **Target audience:** 13 and over (not designed for children), so the Families policy doesn't apply.

## Measuring

Counts come from `bun` over the exact text: each ```` ```text <name> ```` block's body for the long fields, and the
string itself for the table rows. Characters are Unicode code points (`[...text].length`).

| Field | Chars | Limit |
|---|---|---|
| App Store name | 14 | 30 |
| App Store subtitle | 27 | 30 |
| Promotional text | 168 | 170 |
| App Store description | 2,281 | 4,000 |
| Keywords | 99 | 100 |
| Play app name | 14 | 30 |
| Play short description | 76 | 80 |
| Play full description | 2,199 | 4,000 |

# Store screenshots: requirements, inventory and gaps

Audit of `~/Documents/parchment-shots/` (1,149 images, `street-view/tools/` app bundles excluded) against App Store Connect and Google Play listing requirements, December 2026. Specs come from Apple's [Screenshot specifications](https://developer.apple.com/help/app-store-connect/reference/app-information/screenshot-specifications) and Google's [Add preview assets](https://support.google.com/googleplay/android-developer/answer/9866151) pages, both fetched for this audit. All paths below are relative to `~/Documents/parchment-shots/` unless they start with `ios/`, `android/` or `web/`.

## 1. What each store takes

### App Store Connect

Every slot takes 1–10 screenshots per localization, as `.png`, `.jpg` or `.jpeg`. **Alpha channels are rejected**, even when every pixel is opaque. Apple scales the largest required size down to the smaller sizes in the same family.

| Slot | Accepted sizes (portrait / landscape) | Status for Parchment |
|---|---|---|
| iPhone 6.9" (Dynamic Island, large) | 1320×2868, 1290×2796, 1260×2736 / transposed | Optional. Falls back to 6.5", which is "required if 6.9" isn't provided" (the page contradicts itself here) |
| iPhone 6.5" (Face ID, large) | 1284×2778, 1242×2688 / transposed | Only if 6.9" is missing |
| **iPhone 6.3" (Dynamic Island, medium)** | 1206×2622, 1179×2556 / transposed | **Required**. Apple's "required sizes" list names this one |
| iPhone 6.1" and smaller | 1170×2532, 1125×2436, 1080×2340, 1242×2208, 750×1334, … | Optional, scaled down |
| iPhone Duo (new) | outer 1398×2034 / 2034×1398, inner 2007×2853 / 2853×2007 | "Starting in April 2027, required for any app built with the iOS 27.1 SDK or later" |
| **iPad 13"** | 2064×2752, 2048×2732 / 2752×2064, 2732×2048 | **Required** (the app runs on iPad) |
| iPad 12.9", 11", 10.5", 9.7" | 2048×2732; 1640×2360, 1668×2388, 1668×2420, 1488×2266, 1512×2316; … | Optional, scaled from 13" |
| **Mac** (Catalyst, `TARGETED_DEVICE_FAMILY 1,2,6`) | 1280×800, 1440×900, 2560×1600, 2880×1800 (16:10 only) | **Required** for the Mac App Store listing |
| **Apple Watch** | Ultra 4/3 422×514 · Ultra 2/1 410×502 · Series 12/11/10 416×496 · Series 9/8/7 396×484 · Series 6–4/SE 368×448 · Series 3 312×390 | **Required**: one size, the same size in every localization. 374×446 (42 mm Series 10/11) is **not** on the list |
| App icon | Comes from the build | The Xcode 26+ `AppIcon.icon` bundle produces the 1024 marketing icon. No separate upload |

### Google Play

| Asset | Requirement |
|---|---|
| App icon | 512×512, 32-bit PNG (alpha allowed), ≤1024 KB, full-bleed square (Play applies the mask) |
| Feature graphic | **1024×500**, JPEG or 24-bit PNG (no alpha). Required to publish |
| Phone screenshots | 2–8; JPEG or 24-bit PNG (no alpha), ≤8 MB; each side 320–3840 px; long side ≤2.3× short side. **Promotion eligibility: ≥4 shots, ≥1080 px** (portrait ≥1080×1920) |
| 7" and 10" tablet (large screens) | Up to 8 each; sides 1080–7680 px; 9:16 or 16:9. ≥4 for large-screen featuring. Avoid text near the edges, which may be cropped |
| Chromebook | Same rules as tablets, 16:9 |
| Wear OS | ≥1 (up to 8); **1:1, min 384×384**; only the app UI; **no device frame, no added text or background, no transparency or masking**. Include a Tile shot if the app has Tiles |

## 2. Inventory by slot (exact-fit files)

`RGBA` means the PNG has an alpha channel. Every `gallery-*`, `w31o-final`, `wrm` and `wear31j-shots` file is RGBA but fully opaque, so flattening it (re-export as RGB PNG or JPEG) is lossless and required by both stores. `pm31lo-shots` and `pm-31j-final` are already RGB.

### App Store: iPhone 6.3" (1206×2622), from `gallery-apple/`: 13 scenes, light and dark (26 files)

| Scene | Files | Notes |
|---|---|---|
| Collection | `iphone-collection-{light,dark}.png` | Sheet has no title. The "Charlotte" map label is cut by a pin ("Cha◻tte"), and this happens in 5 shots |
| Directions: driving | `iphone-directions-driving-{light,dark}.png` | Good |
| Directions: transit | `iphone-directions-transit-{light,dark}.png` | Good, shows the 501 route bullet |
| Directions: walking | `iphone-directions-walking-{light,dark}.png` | Near-duplicate of driving; skip one |
| Friends (Lookout) | `iphone-friends-{light,dark}.png` | Shows `maya@parchment.test`-style emails |
| Guidance | `iphone-guidance-{light,dark}.png` | Strong hero (3D, speed limit). Dark has a stray pink dot top-left |
| Library | `iphone-library-{light,dark}.png` | Good |
| 3D map (NYC) | `iphone-map3d-{light,dark}.png` | Good hero |
| Nearby widget | `iphone-nearby-{light,dark}.png` | Home-screen widgets, not the app |
| Place | `iphone-place-{light,dark}.png` | Good |
| Search | `iphone-search-{light,dark}.png` | Good, real coffee shops |
| Settings | `iphone-settings-{light,dark}.png` | Low value for a listing |
| Timeline | `iphone-timeline-{light,dark}.png` | Good |

Status bars are clean (9:41, full battery), and the data looks real (Charlotte and NYC places, plausible times). Other 1206×2622 files (`pc2-shots/ios-after-island-*`, `phonecheck-shots/ios-2-nearby-widget.png`, `ios-4-lockscreen-fixed.png`, `pm31kf-shots/31k-phone-guidance.png`) show Live Activities, the Dynamic Island and the Lock Screen. They are before/after QA captures, but the Lock Screen and Island shots could fill a "Live Activities" slot. `street-view/ios/landscape-{light,dark}.png` (2622×1206) is the only landscape iPhone set.

### App Store: iPad 13"

| Size | Files | Notes |
|---|---|---|
| 2752×2064 (landscape) | `gallery-apple/ipad-{directions,place,settings}-{light,dark}.png` (6) | Clean 9:41 status bar. Only 3 scenes, and one of them is Settings |
| 2064×2752 (portrait) | `duo-audit/after-ipad/{collection-detail,directions-drive,lookout,map-home,place-overview,search-empty,settings}.png` (7) | Audit captures, not curated. `sp/after/ipad-guidance.png` is one more |
| 1640×2360 (11", optional) | `street-view/ipad/*.png` | Street View QA only |

### App Store: Mac (16:10)

**Nothing at 1280×800, 1440×900, 2560×1600 or 2880×1800.** All Mac captures are 2048×1536 (4:3) window grabs with transparent rounded corners and shadow:

| Files | Notes |
|---|---|
| `apple-checks/mac-{main,search,place,directions,collection,timeline,settings-window,settings-mapwindow}-{light,dark}.png` (16) | Best set. Settings shows **Server: localhost**. Directions times read 2:58–3:12 AM |
| `mac-card-toolbar/after/{collection,collections,place,routes,search,trips,timeline,offline-maps}-*.png` (13) | Newer toolbar. Some themes are missing (only `timeline-light`, only `offline-maps-dark`) |
| `macboxes-shots/after-*.png` | Older layout. `after-search-dark.png` is a broken 4608×60 strip |

### App Store: Apple Watch

There are no Ultra (422×514 / 410×502) captures. Series 10/11 46 mm (416×496) is the usable size.

| Use | Files (416×496) | Notes |
|---|---|---|
| Home | `pm31lo-shots/31o-home-46mm.png`, `pm-31j-final/31j-home-recents-46mm.png` | Good |
| Place | `pm31lo-shots/31o-place-cafe-46mm.png`, `31o-hours-46mm.png` | Good |
| Route choice | `pm31lo-shots/31o-route-choices-46mm.png`, `31o-route-choices-transit-46mm.png`, `31o-route-choices-drive-46mm.png` | Good |
| Search | `pm31lo-shots/31o-search-categories-46mm.png`, `31o-results-46mm.png`, `pm-31j-final/31j-results-46mm.png` | Good |
| Collections | `pm31lo-shots/31o-collections-46mm.png`, `31o-collection-shared-46mm.png` | Good |
| Guidance | `pm-31k-final/31k-turn-on-watch-46mm.png`, `31k-trip-46mm.png` | Red "phone disconnected" glyph by the clock |
| Transit guidance | `pm31kf-shots/31k-transit-riding-46mm.png`, `31k-transit-get-off-next-46mm.png`, `31k-transit-waiting-live-46mm.png` | Good; odd clock times (6:55, 8:14) |
| Friends / share arrival | `watch-31m/ios-31m-friends-phone-off.png`, `ios-31o-share-arrival-trip.png` | Clock reads 1:49 / 2:26 |
| Map | `pm-render/shots/watchos-real-tiles.png` | Only clean map. **Every other watch map shot shows the debug tile grid** ("z16", tile coordinates, "Test tiles"): `pm31lo-shots/31l-map-*`, `wp-polish-after/watch-map-46mm.png`, `layout-batch/watch46-*` |
| Avoid | `31j-nearby-46mm.png` ("No stops nearby"), `31j-signed-out/email/code-*`, `watch-31m/ios-31m-signout-*` | Empty states and sign-in |

`*-42mm.png` (374×446) files in `pm-31j-final`, `pm31kf-shots`, `pm-31k-final`, `pm31lo-shots` and `layout-batch` fit no App Store slot. There are no complication or Smart Stack captures on a watch face.

### Google Play: phone (1080×2424, 20:9 ratio 2.24 ≤ 2.3, ≥1080 px), from `gallery-android/`: 19 scenes, light and dark (38 files)

| Scene | Files | Notes |
|---|---|---|
| Home 3D / satellite | `pixel-home-3d-*`, `pixel-home-satellite-*` | Good heroes |
| Directions | `pixel-directions-{driving,transit,walking,map}-*` | Good |
| Route detail | `pixel-route-detail-*` | Good |
| Guidance | `pixel-guidance-*` | Good |
| Guidance notification | `pixel-guidance-notification-*` | **Reject**: the shade shows "Serial console is enabled" and "Identity Check" system notifications |
| Place / search / nearby | `pixel-place-*`, `pixel-search-*`, `pixel-nearby-*` | Good |
| Library / collection / timeline | `pixel-library-*`, `pixel-collection-*`, `pixel-timeline-*` | Good |
| Friends | `pixel-friends-*` | A third friend is the lowercase placeholder "priya" |
| My location / settings | `pixel-my-location-*`, `pixel-settings-*` | Low value |
| Fold cover screen | `fold-folded-home-*` | Also fits the phone slot |

Status bar clocks vary (8:34–9:20) because demo mode was off. Acceptable, but inconsistent next to the iOS 9:41 set. Extra 1080×2400 files in `gallery-polish-shots/`, `pc2-shots/` and `marker-sync/` are QA before/afters.

### Google Play: tablet and Chromebook

| Size | Files | Fits |
|---|---|---|
| 2560×1600 (16:10) | `gallery-android/tablet-{directions,place}-{light,dark}.png`, `gallery-polish-shots/tablet-directions-after.png` | 10" tablet within the size bounds, but Play asks for 16:9. Uploads within the 2.3× ratio rule, but may be cropped or lose large-screen featuring. Only 2 scenes |
| 2076×2152 (≈1:1) | `gallery-android/fold-unfolded-place-{light,dark}.png` | Inside the size bounds, not 16:9. Better left out |
| 1920×1080 (16:9) | `gallery-android/desktop-{home,directions,place}-{light,dark}.png` | Chromebook slot as-is; also valid for 10" tablet |
| 7" tablet | none | No 7" captures; the 10" set can be reused |

### Google Play: Wear OS (all square, so the ratio rule is met)

454×454 (large round) and 384×384 (small round) captures. The area outside the round display is **opaque black**, not transparent: this is what the emulator produces and it isn't a device frame, but Play's "no masking" rule makes it a small review risk.

| Use | Files (454×454 unless noted) | Notes |
|---|---|---|
| Home | `wrm/shots/after/large-home.png`, `wear31j-shots/final/large-18-home-recents.png` | Good |
| Search | `wrm/shots/after/large-search-results.png`, `w31o-final/large-search-coffee.png`, `w31o-final/large-search-categories-2.png` | Good |
| Place | `w31o-final/large-place.png`, `w31o-final/large-hours.png`, `wrm/shots/after/large-place.png` | Good |
| Route choice | `wrm/shots/after/large-route-choices.png`, `w31o-final/large-route-choices-2.png` | Good |
| Collections | `w31o-final/large-collections.png`, `w31o-final/large-collection.png` | Good |
| Guidance | `wear31k/shots/turn-large.png`, `wear31k/shots/trip-large.png`, `w31kf/shots/transit-riding-large.png`, `w31kf/shots/transit-get-off-next-large.png` | Good |
| Tile (recommended by Play) | `w7v/shots/w7-carousel-2.png` (Home / Work / Search tile), `w7v/shots/w7-carousel-departures-tile.png` | Good |
| Map | `pm-render/shots/wearos-real-tiles.png` | Only clean map. Avoid `wp-polish-after/wear-large-map.png`, `wear31j-shots/large-07-map.png`, `31l-shots/31l-map-*`, `layout-batch/wear-*` (debug tile grid) |
| Avoid | `wear31j-shots/final/large-10-friends-away.png`, `wrm/shots/after/large-offline.png` (empty states), `w7v/shots/w7-face*.png` (system face), sign-in screens | |

Small-round (384×384) equivalents of most of these sit beside them in `wrm/shots/after/small-*`, `w31o-final/small-*` and `w7v/shots/small-*`.

### Store icons and feature graphic

| Asset | Found | Status |
|---|---|---|
| App Store 1024 icon | `ios/Parchment/AppIcon.icon`, `ios/ParchmentWatch/AppIcon.icon` (Icon Composer, `strips.svg`) | Covered by the build |
| Play 512 icon | `web/scripts/assets/app-icon.png`, `web/public/icons/pwa-512.png` (512×512, opaque, full-bleed, 24–28 KB) | Usable as-is. Confirm it matches the Android adaptive icon (`android/app/src/main/res/drawable/ic_launcher_foreground.xml`) |
| Play feature graphic 1024×500 | **None** in `android/`, `web/public`, `docs/` or `parchment-shots` (`macboxes-tools/crop-place2.png` is a 1040×500 debug crop) | **Missing, required to publish** |
| Fastlane or Play listing metadata | None in `android/` | Not set up |

## 3. Gaps

| Slot | Need | Usable now | Gap |
|---|---|---|---|
| iPhone 6.3" | 1 (up to 10) | 26 files / 13 scenes | **Met**. Flatten alpha; pick 10; consider fixing the occluded "Charlotte" label and the pink dot on dark guidance |
| iPhone 6.9" | optional | 0 | No 1320×2868 set. Without one, Apple relies on the 6.5" / 6.3" fallback, and the page is ambiguous about whether 6.9" or 6.5" is required. Capturing 6.9" closes it |
| iPhone Duo | from Apr 2027 (iOS 27.1 SDK) | `duo-audit/closed-after/*` (1398×2034), `duo-audit/open/*` (2853×2007): audit captures, not 9:41 | Needs a curated set before the first 27.1-SDK build after April 2027 |
| iPad 13" | 1 (up to 10) | 6 landscape (3 scenes) + 7 portrait audit captures | **Met**, but thin. Add search, guidance, library, timeline and collection in one orientation |
| Mac | 1 (up to 10) | **0** | **Blocking.** All captures are 4:3 2048×1536 with transparency, and one shows "localhost". Needs 2880×1800 (or 2560×1600) captures, or the window placed on an opaque 16:10 canvas |
| Apple Watch | 1 (up to 10), one size | ~15 good 416×496 shots | **Met** for Series 11. No Ultra 422×514 (optional). Pick around 8, avoid debug-grid maps and empty states. No complication or face shots |
| Play phone | 2–8; ≥4 at ≥1080 px for promotion | 36 good files (18 scenes) | **Met**. Flatten alpha, drop the notification shot; status bar clocks are inconsistent |
| Play 10" tablet | ≥4 for featuring, up to 8 | 4 (2 scenes, 16:10) + 6 desktop 16:9 (3 scenes) | Only 2 tablet scenes, and those are 16:10. Use the 1920×1080 desktop set or recapture at 16:9 |
| Play 7" tablet | optional | 0 | Reuse the 10" set or skip |
| Chromebook | optional | 6 (`desktop-*`, 1920×1080) | Met |
| Wear OS | ≥1, up to 8, 1:1 ≥384 | ~20 good 454×454 | **Met**, including a Tile shot. Black outside the circle is a small "no masking" risk. Flatten alpha |
| Play feature graphic | 1 × 1024×500 | **0** | **Blocking**: has to be designed |
| Play 512 icon | 1 | 2 candidates | Met |
| App Store icon | from build | `AppIcon.icon` | Met |

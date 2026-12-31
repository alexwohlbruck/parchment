# 29 · About

The web's About dialog on both apps, opened from the map's attribution ("i") button and the account menu. It credits the map, its contributors and the open source it's built on, and links to the project.

## Clones

- `web/src/components/about/AboutDialog.vue` and `AboutDisclosure.vue`
- `web/src/components/map/controls/AttributionControl.vue` (the "i" opens it) and `components/shell/nav/AccountDropdown.vue` (the info button beside the version)
- `web/src/lib/about/` (contributors, open-source groups, links) and `web/src/assets/{parchment.svg,img/parchment-map.png}`

## Shared data

The credits live once, in `web/src/lib/about/credits/`, and all three apps read them:

- `contributors.json`: name and an i18n key for what each person did.
- `open-source.json`: groups of projects with a name, URL and SPDX licence. A group with `platforms` lists only on those apps. The web shows the groups without one, so its count stays 55. iOS adds *Parchment for iOS*, and Android adds *Parchment for Android*, each listing the app's own libraries. The licences of Transitland, OpenAddresses and Open Landmarks are mixed or unknown, so those rows show none.
- `links.json`: Powered by, Contribute, the social links and the author.

The bundles take the folder as it is. iOS uses `project.yml`, a folder reference copied to `credits/`. Android uses `build.gradle.kts`, a static asset directory, so the files land at the asset root.

## Layout (both)

1. **Header:** the ship mark (`ParchmentLogo` / `parchment_logo`) in the label colour, *Parchment Maps* in the system serif (iOS New York, Android `FontFamily.Serif`), and `v` plus the bundle version (`CFBundleShortVersionString` / `versionName`). Behind it is the antique world map, fading into the sheet's background.
2. **Powered by:** MapLibre and OpenStreetMap.
3. **Map data:** every credit the loaded style's sources carry, once each, leaving out providers already under Powered by. On the default map these are Mapterhorn, MapTiler and Natural Earth/RESOLVE. Hidden when the map has none.
4. **Contributors** (the names) and **Open source** (the project count). Each pushes a page:
   - **Contributors:** name and what they did.
   - **Open source:** one group per product, Open data last. Each row shows the project, its licence, and opens its page.
   - **Flag artwork credits:** who drew the flags on the map's flagpoles whose licence asks for a credit, with the licence, both linked. The list comes from the server (`/proxy/barrelman/objects/flags/credits`), so it changes with the flags and not with a release. The row is hidden without it, as offline or on an older server.
5. **Contribute** with the OpenStreetMap mark, opening *How to contribute*.
6. **GitHub, Twitter, Threads, Instagram:** four equal buttons, each with its brand mark and name.
7. **Made with ❤️ by Alex Wohlbruck**, linking to the author's site.

## As built

- **iOS:**
  - **Presentation:** a sheet in a `NavigationStack` with an inline *About* title and a close button. Page sheet on iPhone, form sheet on iPad. Rows are `insetGrouped` list rows; Contributors and Open source are `NavigationLink`s.
  - **Links:** a link row is a `Link` in the label colour, with an `arrow.up.forward` glyph. Opening one hands the link to the system, so the social links open their apps.
  - **Who opens it:** `AboutStore.shared.isOpen`, presented through `aboutSheet(when:)` from the same places as `syncQueueSheet`: the dashboard, the content sheet, Settings, the wide layout's card, and the root while the sheets are hidden.
  - **Attribution button:** MapLibre's `attributionButton` loses its targets and opens About. Its look and position are untouched.
  - **Account menu:** an About section above Sign out, with the version as its subtitle.
- **Android:**
  - **Presentation:** a `ModalBottomSheet` with `skipPartiallyExpanded`, so it opens full height (M3 caps its width on tablets). Inside, a `NavDisplay` holds the three pages, using shared axis X and predictive back, as Settings does.
  - **Layout:** rows are `CompactListRow`s on `surfaceContainerHigh` groups. Contribute and the social links are `OutlinedButton`s. Links open in a Custom Tab, and social links go to the system so their apps can claim them.
  - **Who opens it:** `AboutStore.open`.
  - **Attribution button:** `AttributionControl` no longer creates MapLibre's `AttributionDialogManager`. A tap opens About, and the control supplies the map's credits to the store. Its drawing is untouched.
  - **Account menu:** an About group between Settings and Sign out, with the version as supporting text.
- **Backdrop:** `web/src/assets/img/parchment-map.png` turned into an alpha mask (paper luminance becomes transparent, ink becomes opaque), quantised to 16 levels. It ships as `AboutWorldMap` (PNG, 346 KB) on iOS and `about_world_map.webp` (195 KB) on Android. Each app tints it with the label colour, so it reads as the web's light parchment and its inverted dark version without two images.
  - Placement: 140 % of the sheet's width, anchored to the top.
  - Opacity on iOS: 0.22 light and 0.35 dark.
  - Opacity on Android: 0.35.
  - It fades out down the header.
- **Brand icons:** GitHub, X, Threads and Instagram come from simple-icons (the web's source). They're template SVGs on iOS and vector drawables on Android, tinted with the label colour like the web's `use-theme-color`.
- **Map credits:**
  - **iOS:** reads `MLNTileSource.attributionInfos`, dropping feedback links. MapLibre trims punctuation from both ends of each credit, so `Credits.mapData` adds back a closing `)` it removed. Sources come back as a set, so the credits are sorted by title.
  - **Android:** parses each source's attribution HTML itself (`Credits.parseAttributionHtml`) into linked and plain credits. MapLibre's `AttributionParser` keeps only links, so it would drop "Natural Earth, RESOLVE Ecoregions 2017 (CC BY 4.0)". Credits are sorted by title, ignoring a leading ©, as on iOS. If the map is recreated under the open sheet (a theme change), the sheet re-reads its credits for up to 5 s while the new style loads.
- **Launch options** (debug): iOS `-about home|end|contributors|open-source|flags`, Android `--es about home|contributors|open-source|flags`. `end` scrolls to the bottom, for screenshots.
- **Tests:** `CreditsTests` (iOS) and `CreditsTest` (Android) cover the platform filter, the shared-project count, Map data's de-duplication, the restored parenthesis (iOS) and the attribution HTML parser (Android). The web's `open-source.test.ts` checks the web leaves the apps' groups out.

## Platform differences

- **No Mapbox branch.** The web swaps MapLibre for Mapbox and adds *Improve this map* when the Mapbox engine is on. The apps only run MapLibre.
- **Rows instead of chips and disclosures.** Powered by is a list of link rows rather than chips. Contributors and Open source push pages rather than expanding in place. This follows the platforms' list idioms, and the pages have room for licences.
- **Map data is native-only.** The web's MapLibre control still lists source credits on the map. The apps' "i" opens About instead of MapLibre's own list, so About carries them.
- **Version:** the app bundle's, not the web package's.

## Screenshots

`/tmp/parchment-native/about/`:

- iOS phone, light and dark: `ios-phone-{light,dark}-{home,end,contributors,open-source}.png`.
- iPad: `ios-tablet-{light,dark}-{home,end,open-source}.png`.
- Android phone: `android-phone-{light,dark}-{home,end,contributors,open-source}.png`.
- Android tablet: `android-tablet-{light,dark}-home.png` and `android-tablet-account-menu.png`.
- Against the web: `compare-web-ios-android.png`.

## Acceptance checks

1. The "i" on the map opens About on both apps. MapLibre's attribution dialog never shows.
2. The account menu's About opens the same sheet.
3. Every credit the map's sources carry appears under Map data, including plain-text ones.
4. The version matches the bundle's.
5. Light and dark, phone and tablet, read like the web's dialog: mark, serif title, faint world map.

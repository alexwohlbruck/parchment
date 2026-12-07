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
5. **Parity review before merging.** Compare the two sets of screenshots side by side and run the acceptance checks on both apps. A feature isn't done until both pass.

## Features

| # | Feature | Spec | iOS | Android |
|---|---|---|---|---|
| 0 | App shell | [00-shell](features/00-shell.md) | done | done |
| 1 | Auth | [01-auth](features/01-auth.md) | done | done |
| 0b | Strings and translation | [00b-i18n](features/00b-i18n.md) | done | next |
| 0c | Motion and dynamic colour | [00c-motion-and-color](features/00c-motion-and-color.md) | next | next |
| 2 | App layout skeleton | [02-layout](features/02-layout.md) | done | done |
| 3 | Basemap, phase A | [03-basemap](features/03-basemap.md) | done | done |
| 4 | Basemap, phase B (engine) | [04-basemap-engine](features/04-basemap-engine.md) | in progress | in progress |
| 5 | Plan view | [05-plan-view](features/05-plan-view.md) | done | done |
| 6 | Terrain and 3D roads | [06-terrain](features/06-terrain.md) | done | done |
| 7 | Engine hookups | [07-engine-hookups](features/07-engine-hookups.md) | done | done |
| 8 | 3D bridges and tunnels | [08-decks](features/08-decks.md) | done | done |
| 7b | Building shading | [07b-shading](features/07b-shading.md) | done | done |
| 7c | Globe and 3D objects | [07c-globe-and-objects](features/07c-globe-and-objects.md) | done | done; landmarks wait on an engine fix |
| 9a | Item icons | [09a-item-icons](features/09a-item-icons.md) | done | done |
| 9b | Accent colour | [09b-accent-colour](features/09b-accent-colour.md) | done | done |
| 9 | Map style and layers | [09-layers](features/09-layers.md) | done | done |
| 10 | Place detail | [10-place](features/10-place.md) | done | done |
| 10b | Place widgets and reviews | [10b-place-widgets](features/10b-place-widgets.md) | done | done |
| 10c | Place booking and listings | [10c-place-booking](features/10c-place-booking.md) | | |
| 11 | Settings | [11-settings](features/11-settings.md) | done | done |
| 11b | Settings sync | [11b-settings-sync](features/11b-settings-sync.md) | done | done |
| 12 | Search | [12-search](features/12-search.md) | in progress | in progress |
| 12b | Search filters | [12b-search-filters](features/12b-search-filters.md) | in progress | in progress |
| 13 | Library: identity and encryption | [13-library](features/13-library.md) | built, merging | built, merging |
| 13a | Data layer and realtime | [13a-data-layer](features/13a-data-layer.md) | built, merging | built, merging |
| 13b | Collections | [13b-collections](features/13b-collections.md) | in progress | in progress |
| 13c | Saving places | [13c-saving-places](features/13c-saving-places.md) | in progress | in progress |
| 13d | Recents | [13d-recents](features/13d-recents.md) | in progress | in progress |
| 13e | Routes and trips | [13e-routes-trips](features/13e-routes-trips.md) | done | |
| 13f | Layers and canvases | [13f-layers-canvases](features/13f-layers-canvases.md) | done | |
| 13g | Sharing | [13g-sharing](features/13g-sharing.md) | | |
| 13h | Public links | [13h-public-links](features/13h-public-links.md) | | |
| 13i | Key management | [13i-key-management](features/13i-key-management.md) | | |
| 14 | Directions | [14-directions](features/14-directions.md) | built | built |
| 14b | Trip detail | [14b-trip-detail](features/14b-trip-detail.md) | done | built |
| 14c | Transit trips | [14c-transit-trips](features/14c-transit-trips.md) | | |
| 14d | Stops and route preferences | [14d-stops-and-preferences](features/14d-stops-and-preferences.md) | | |
| 14e | Guidance | [14e-guidance](features/14e-guidance.md) | | |
| 14f | Guidance extras | [14f-guidance-extras](features/14f-guidance-extras.md) | | |
| 14g | Transit guidance | [14g-transit-guidance](features/14g-transit-guidance.md) | | |
| 17 | Canvas editor (phases 17b–17f in one spec) | [17-canvas](features/17-canvas.md) | | |
| 18 | Timeline | [18-timeline](features/18-timeline.md) | | |
| 18b | Place visits | [18b-place-visits](features/18b-place-visits.md) | | |
| 15 | Transit (phases 15–15g in one spec) | [15-transit](features/15-transit.md) | | |
| 16 | Street view | [16-street-view](features/16-street-view.md) | | |
| 16b | Photorealistic 3D | [16b-photorealistic-3d](features/16b-photorealistic-3d.md) | | |
| 18c | Undo and redo history | [18c-history](features/18c-history.md) | | |
| 19 | Ask (phases 19–19e in one spec) | [19-ask](features/19-ask.md) | | |
| 20 | Lookout, friends and vehicles (phases 20–20g in one spec) | [20-lookout](features/20-lookout.md) | | |
| 21 | Offline maps (phases 21b–21f in one spec) | [21-offline](features/21-offline.md) | | |
| 22 | Friends: crypto, revocations, People layer | [22-friends](features/22-friends.md) | | |

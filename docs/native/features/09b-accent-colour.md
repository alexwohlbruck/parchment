# 09b · Accent colour

On the web, Settings → Appearance → App theme → **Color** picks one of 18 accents (`web/src/views/settings/pages/AppearancePage.vue`, `stores/theme.store.ts`). Each accent recolours the primary colour and tints every surface toward its hue (`web/src/styles/themes.css`). Both apps get the same choice. Android also offers **Wallpaper**: Material You colours from the phone's wallpaper.

## Data

- **Accents:** `ACCENT_COLORS` (`web/src/lib/theme/themes.ts`), in that order, with `parchment` as the default.
- **Tokens:** `bun scripts/export-native-assets.ts` generates them from `themes.css`, so don't edit them by hand.
  - iOS: `AccentColor` with `light` and `dark` `AccentTokens` in `ios/Parchment/lib/theme/AccentThemes.swift`.
  - Android: `AccentColor` in `styles/AccentThemes.kt`.
  - Each token set holds background, foreground, muted, popover, card, border, input, primary, secondary, accent, destructive and ring, each with its foreground where there is one.
- **Stored** per device under `app.theme.accentColor`, the web's sync key. Account sync comes later with the rest of settings sync.
  - On Android the value `wallpaper` means Material You.
  - An unknown value falls back to `parchment`.

## Behaviour

- **The picker** sits under Settings → Appearance → App theme, titled `settings.appearance.appTheme.color.title`.
  - Each option is a dot in the accent's shade-500 palette colour (`PaletteHue`) followed by its name, `settings.appearance.appTheme.color.values.<accent>`.
  - The current choice is checked.
  - Choosing one applies it at once, with no restart.
- **Android, Wallpaper:** the first option, named "Wallpaper" (Android-only string `settings_appearance_app_theme_color_wallpaper`, es-ES "Fondo de pantalla").
  - Its dot shows the dynamic scheme's primary.
  - The app then uses `dynamicLightColorScheme` / `dynamicDarkColorScheme`.
- **iOS:** the accent sets the app's tint, which is the accent's `primary`, light or dark, through `Theme.primary` and every `.tint`.
  - Surfaces stay on system materials and Liquid Glass, as now ([Color](https://developer.apple.com/design/human-interface-guidelines/color), [Materials](https://developer.apple.com/design/human-interface-guidelines/materials)).
  - `Theme.swift` reads the stored accent instead of hard-coding Parchment's primary.
- **Android:** build the Material colour scheme from the accent's tokens, replacing the hand-written `ParchmentLightColors` and `ParchmentDarkColors`. The mapping must give the default `parchment` the same colours the app has now:
  - `primary` / `onPrimary`: primary / primaryForeground
  - `background` / `onBackground`: background / foreground
  - `surface` / `onSurface`: background / foreground
  - `surfaceVariant` / `onSurfaceVariant`: muted / mutedForeground
  - `secondaryContainer` / `onSecondaryContainer`: secondary / secondaryForeground
  - `outline` / `outlineVariant`: border
  - `error` / `onError`: destructive / destructiveForeground
  - Keep the current `surfaceContainer*` ramp where it matches a token. Otherwise derive it, and say how under Platform differences.
- **Item icons:** the `primary` theme colour (09a) follows the accent, including Wallpaper on Android.
- **Not in scope:**
  - The web's **Style** (Modern or Parchment UI theme), **Radius** and **Interface size** settings.
  - Re-tinting map overlays that the export already painted with the default accent, such as street imagery. Note that as a known gap.

## Acceptance checks

1. Choosing Cobalt recolours buttons, switches, the selection tint and `primary` item icons at once. On Android the backgrounds and cards also pick up Cobalt's blue tint.
2. Parchment, the default, looks the same as before the change on both platforms.
3. The choice survives relaunch.
4. Android: Wallpaper follows the system's wallpaper colours. Changing the wallpaper while the app runs recolours it.
5. Dark mode uses each accent's dark tokens.
6. Unit tests cover parsing the stored value (unknown → parchment, `wallpaper` only on Android) and, on Android, that Parchment's scheme matches the previous hand-written colours.

## Screenshots

- `accent-picker-light` and `accent-picker-dark`: the picker open
- `settings-cobalt-light`: Settings with Cobalt chosen
- `layers-cobalt-light`: the layers sheet with Cobalt chosen
- Android only: `settings-wallpaper-light`

## Platform differences

- **Wallpaper is Android-only.** iOS has no system accent from the wallpaper, so it doesn't get this option.
- **iOS: the picker is a navigation-link list.** The web's dropdown becomes a `Picker` with `.navigationLink` style in the App theme section: the row shows the current dot and name, and the list it opens checks the current choice ([Pickers](https://developer.apple.com/design/human-interface-guidelines/pickers), [Lists and tables](https://developer.apple.com/design/human-interface-guidelines/lists-and-tables)).

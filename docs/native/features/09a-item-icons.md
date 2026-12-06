# 09a · Item icons

The web draws every user-content and category icon through one component, `ItemIcon` (`web/src/components/ui/item-icon/`): layers, collections, bookmarks, canvases, place categories and settings rows. The layers sheet (09) and every later feature need it, so both apps get the same component first.

App chrome keeps using SF Symbols and Material Symbols. `ItemIcon` is for icons whose **name comes from data** (a stored Lucide name like `TrainFront`, or a Maki name like `bus`).

## Assets

`bun scripts/export-native-assets.ts` (repo root) generates everything below from the web's own packages. Never edit the outputs by hand; rerun the script.

| Output | iOS | Android |
|---|---|---|
| Lucide font | `ios/Parchment/Resources/Fonts/lucide.ttf` | `android/app/src/main/res/font/lucide.ttf` |
| Lucide name → codepoint | `ios/Parchment/Resources/Fonts/lucide-names.json` | `android/app/src/main/assets/lucide-names.json` |
| Maki (215, 15×15 vectors, template) | `ios/Parchment/Icons.xcassets/maki/<name>` | `res/drawable/maki_<name_with_underscores>.xml` |
| Colour ramps (`web/src/lib/color/palette.ts`) | `ios/Parchment/lib/theme/Palette.swift` | `lib/color/Palette.kt` |

- **Lucide names.** The table holds every name `resolveLucideIcon` (`web/src/lib/icons/lucide-icon.ts`) accepts, with `Icon` and `Lucide` affixes removed: `TrainFront`, `TrainFrontIcon` and `LucideTrainFront` all resolve to the same glyph. Resolve a stored name by stripping a trailing `Icon` and a leading `Lucide` and looking it up. A name not in the table draws `Folder`, as on the web.
- **Maki names.** A missing Maki name draws `marker`, as `MakiIcon.vue` does.
- The Lucide glyph is a stroked outline drawn as text in the Lucide font, sized so the glyph box is the glyph size below.

## Component

`ItemIcon(icon, iconPack = lucide, color = cobalt, size = md, variant = solid, plain = false, customColor = nil, shape = square, imageURL = nil)` in `components/ui/` on both platforms. Behaviour, from `ItemIcon.vue`:

| Size | Tile | Glyph |
|---|---|---|
| `2xs` | 16 | 10 |
| `xs` | 20 | 12 |
| `sm` | 32 | 16 |
| `md` | 40 | 20 |
| `lg` | 48 | 24 |

- **Shape.** `square` has 6-point corners (continuous on iOS); `circle` is fully round.
- **Theme colours** (`ThemeColor`, `web/src/lib/color/theme-color.ts`): `parchment, ink, compass, coral, amber, peach, citrine, olive, forest, moss, teal, sky, cobalt, periwinkle, indigo, violet, iris, magenta, primary`, parsed from the stored string. An unknown value falls back to `cobalt`.
  - **Solid:** background shade 200 and glyph shade 800 in light mode; background 800 and glyph 200 in dark mode.
  - **Ghost:** background shade 500 at 10 % opacity (20 % in dark), glyph shade 700 (300 in dark).
  - **`primary`:** the app's accent at 10 % (20 % dark) behind an accent glyph, in both variants.
- **Custom colour.** When `customColor` is set and `plain` is false, it overrides the theme colour using `getCustomColorTint` (`web/src/lib/color/color-tint.ts`), ported exactly to `lib/color/` with its constants:
  - **Solid:** opaque tinted background and foreground.
  - **Ghost:** the colour itself at 10 % (20 % dark) behind the tinted foreground.
  - **Unparseable colour:** paint the raw colour as the background with a white glyph.
- **Plain** draws the glyph in the current foreground colour with no tile.
- **Image.** With `imageURL`, draw the image fitted inside the tile with 2 points of inset, on the background colour, with a hairline border, instead of a glyph.
- **Dark mode** follows the app's appearance, not only the system's.

## Platform notes

- **iOS.** Register the font with `UIAppFonts` in `project.yml`, and draw the glyph as `Text` in `Font.custom("lucide", fixedSize:)`. Maki is `Image("maki/<name>")` with template rendering. Follow [SF Symbols guidance on mixing custom symbols](https://developer.apple.com/design/human-interface-guidelines/sf-symbols#Custom-symbols): the glyph sits optically centred and is sized to the glyph box.
- **Android.** Use `FontFamily(Font(R.font.lucide))` for Lucide. Maki goes through `painterResource`, looked up by name through `Resources.getIdentifier` once per name and cached. See [Material 3 icons](https://m3.material.io/styles/icons/overview).
- **Replace the existing partial versions.** iOS `ThemeColor.swift` (11 hues, used by dashboard tiles) and Android `ThemeColor.kt` and `components/ui/ItemIcon.kt` (drawable-only, 11 hues). Build them on the generated `PaletteHue`. Existing callers keep their look: the dashboard and settings tiles are ghost tiles.

## Tests

- **Tint port:** replicate every case in `web/src/lib/color/color-tint.test.ts` against the native tint function.
- **Name resolution:** `TrainFront`, `TrainFrontIcon` and `LucideTrainFront` resolve to the same codepoint. `Filter` resolves (the font calls it `funnel`). An unknown name falls back to `Folder`, and an unknown Maki name to `marker`.
- **Theme colours:** every stored string parses, and an unknown one falls back to `cobalt`.

## Screenshots

A debug-only gallery route `item-icons` (launch with `--route item-icons`) shows these rows, in light and dark:
- every theme colour as a solid `md` Lucide `Bookmark`, then the same as ghost
- the five sizes
- Maki `bus`, `restaurant`, `park`, `marker`
- a custom colour `#2a9d8f` solid and ghost
- a circle, a plain icon, and an unknown name

Compare with the web components by eye: there's no web page for this, so check the colours against `theme-color.ts`.

## Platform differences

- **iOS: `2xs` is `.xxs`**, since a Swift case can't start with a digit.
- **iOS: chrome tiles.** The dashboard and settings rows draw SF Symbols, so `ItemIcon` has a second initializer, `ItemIcon(systemImage:color:size = .sm, variant = .ghost)`, that puts an SF Symbol (semibold, glyph-box sized) in the same tile. The settings rows were 30-point solid tiles with a white glyph; they're now `sm` ghost tiles like the dashboard's.
- **iOS: unparseable custom colour.** The raw colour is parsed with the app's CSS parser (hex, `rgb()`, `hsl()`). CSS colour names like `rebeccapurple` don't parse, so the tile has no background and only the white glyph shows. On the web the browser paints the named colour.
- **Android: `2xs` is `Xxs`**, since a Kotlin enum entry can't start with a digit.
- **Android: chrome tiles.** A second overload, `ItemIcon(icon: Painter, color, size, variant, shape)`, puts a Material Symbol in the same tile for the dashboard and settings rows. The settings rows were solid 500 tiles with a white glyph; they're now `Sm` ghost tiles like the dashboard's.
- **Android: unparseable custom colour.** Same as iOS: CSS colour names don't parse, so only the white glyph shows.
- **Android: Maki drawables are lowercase.** Resource names can't hold capitals, so the export writes `maki_<name>` lowercased (`bank-JP` → `maki_bank_jp`) and the lookup lowercases the stored name to match.

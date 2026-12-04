import { parseColorToHsl, hslToHex } from '@/lib/color/color-tint'
import { rgbToHex, cssColorToHex, themeHslToHex } from '@/lib/color/color-convert'

// Theme colors usable for collection / bookmark icons. Distinct from the
// shadcn accent color set in `theme.store.ts` (those drive global UI
// chrome). The neutrals are intentionally trimmed: zinc, stone, and gray
// have been dropped because they look too similar in the picker grid;
// `slate` and `neutral` cover the cool / warm-neutral cases. Default is
// `blue`.
export type ThemeColor =
  | 'parchment'
  | 'ink'
  | 'compass'
  | 'coral'
  | 'amber'
  | 'peach'
  | 'citrine'
  | 'olive'
  | 'forest'
  | 'moss'
  | 'teal'
  | 'sky'
  | 'cobalt'
  | 'periwinkle'
  | 'indigo'
  | 'violet'
  | 'iris'
  | 'magenta'
  | 'primary'

/**
 * The colours offered wherever something in the app can be recoloured.
 *
 * One list, ordered around the wheel, so a pin, a collection, a layer and a
 * canvas mark all draw from the same set — picking a colour should mean the
 * same thing everywhere. `primary` is deliberately absent: it is an accent
 * token that moves with the theme, not a colour anyone chooses.
 */
export const THEME_COLORS: readonly Exclude<ThemeColor, 'primary'>[] = [
  'compass',
  'coral',
  'amber',
  'peach',
  'citrine',
  'olive',
  'forest',
  'moss',
  'teal',
  'sky',
  'cobalt',
  'periwinkle',
  'indigo',
  'violet',
  'iris',
  'magenta',
  'ink',
  'parchment',
] as const

/**
 * Get CSS classes for a theme color that adapt to light/dark mode
 * @param color Theme color name
 * @returns Tailwind CSS classes for that color
 */
export function getThemeColorClasses(color: ThemeColor): string {
  // Light theme: tinted background with dark text. Dark theme: tinted
  // background with light text. Tailwind needs the literal class names
  // present in source for its scanner to pick them up — that's why this
  // is a static map rather than a string template. Unknown values fall
  // back to blue so historical rows that stored a removed color (zinc,
  // stone, gray) still render rather than blanking out.
  const colorClasses: Record<ThemeColor, string> = {
    parchment: 'bg-parchment-200 text-parchment-800 dark:bg-parchment-800 dark:text-parchment-200',
    ink: 'bg-ink-200 text-ink-800 dark:bg-ink-800 dark:text-ink-200',
    compass: 'bg-compass-200 text-compass-800 dark:bg-compass-800 dark:text-compass-200',
    coral: 'bg-coral-200 text-coral-800 dark:bg-coral-800 dark:text-coral-200',
    amber: 'bg-amber-200 text-amber-800 dark:bg-amber-800 dark:text-amber-200',
    peach: 'bg-peach-200 text-peach-800 dark:bg-peach-800 dark:text-peach-200',
    citrine: 'bg-citrine-200 text-citrine-800 dark:bg-citrine-800 dark:text-citrine-200',
    olive: 'bg-olive-200 text-olive-800 dark:bg-olive-800 dark:text-olive-200',
    forest: 'bg-forest-200 text-forest-800 dark:bg-forest-800 dark:text-forest-200',
    moss: 'bg-moss-200 text-moss-800 dark:bg-moss-800 dark:text-moss-200',
    teal: 'bg-teal-200 text-teal-800 dark:bg-teal-800 dark:text-teal-200',
    sky: 'bg-sky-200 text-sky-800 dark:bg-sky-800 dark:text-sky-200',
    cobalt: 'bg-cobalt-200 text-cobalt-800 dark:bg-cobalt-800 dark:text-cobalt-200',
    periwinkle: 'bg-periwinkle-200 text-periwinkle-800 dark:bg-periwinkle-800 dark:text-periwinkle-200',
    indigo: 'bg-indigo-200 text-indigo-800 dark:bg-indigo-800 dark:text-indigo-200',
    violet: 'bg-violet-200 text-violet-800 dark:bg-violet-800 dark:text-violet-200',
    iris: 'bg-iris-200 text-iris-800 dark:bg-iris-800 dark:text-iris-200',
    magenta: 'bg-magenta-200 text-magenta-800 dark:bg-magenta-800 dark:text-magenta-200',
    primary: 'bg-primary/10 text-primary dark:bg-primary/20 dark:text-primary',
  }

  return colorClasses[color] ?? colorClasses.cobalt
}

/**
 * Ghost (soft-tinted) variant of getThemeColorClasses — lower-contrast
 * background and saturated foreground, with light/dark variants. Use for
 * icon tiles where the colour is decorative rather than primary content
 * (settings nav, place categories, etc.). Static map so Tailwind's
 * scanner picks up every variant.
 */
export function getThemeColorGhostClasses(color: ThemeColor): string {
  const colorClasses: Record<ThemeColor, string> = {
    parchment: 'bg-parchment-500/10 text-parchment-700 dark:bg-parchment-500/20 dark:text-parchment-300',
    ink: 'bg-ink-500/10 text-ink-700 dark:bg-ink-500/20 dark:text-ink-300',
    compass: 'bg-compass-500/10 text-compass-700 dark:bg-compass-500/20 dark:text-compass-300',
    coral: 'bg-coral-500/10 text-coral-700 dark:bg-coral-500/20 dark:text-coral-300',
    amber: 'bg-amber-500/10 text-amber-700 dark:bg-amber-500/20 dark:text-amber-300',
    peach: 'bg-peach-500/10 text-peach-700 dark:bg-peach-500/20 dark:text-peach-300',
    citrine: 'bg-citrine-500/10 text-citrine-700 dark:bg-citrine-500/20 dark:text-citrine-300',
    olive: 'bg-olive-500/10 text-olive-700 dark:bg-olive-500/20 dark:text-olive-300',
    forest: 'bg-forest-500/10 text-forest-700 dark:bg-forest-500/20 dark:text-forest-300',
    moss: 'bg-moss-500/10 text-moss-700 dark:bg-moss-500/20 dark:text-moss-300',
    teal: 'bg-teal-500/10 text-teal-700 dark:bg-teal-500/20 dark:text-teal-300',
    sky: 'bg-sky-500/10 text-sky-700 dark:bg-sky-500/20 dark:text-sky-300',
    cobalt: 'bg-cobalt-500/10 text-cobalt-700 dark:bg-cobalt-500/20 dark:text-cobalt-300',
    periwinkle: 'bg-periwinkle-500/10 text-periwinkle-700 dark:bg-periwinkle-500/20 dark:text-periwinkle-300',
    indigo: 'bg-indigo-500/10 text-indigo-700 dark:bg-indigo-500/20 dark:text-indigo-300',
    violet: 'bg-violet-500/10 text-violet-700 dark:bg-violet-500/20 dark:text-violet-300',
    iris: 'bg-iris-500/10 text-iris-700 dark:bg-iris-500/20 dark:text-iris-300',
    magenta: 'bg-magenta-500/10 text-magenta-700 dark:bg-magenta-500/20 dark:text-magenta-300',
    primary: 'bg-primary/10 text-primary dark:bg-primary/20 dark:text-primary',
  }

  return colorClasses[color] ?? colorClasses.cobalt
}

/**
 * Reference hue (HSL, 0-360) for each ThemeColor that has one. The
 * neutrals (`slate`, `neutral`, `primary`) are intentionally null —
 * they're matched by saturation, not hue, in `closestThemeColor`.
 *
 * Hues are pulled from Tailwind's `*-500` shade so they correspond to
 * the same accent the picker swatches render with. Don't sweat exact
 * matching; we just need enough resolution for "this place is reddish"
 * to land on the rose/red/pink end of the wheel rather than green.
 */
const themeColorHues: Record<Exclude<ThemeColor, 'primary'>, number | null> = {
  compass: 31,
  coral: 40,
  amber: 60,
  peach: 75,
  citrine: 95,
  olive: 120,
  forest: 135,
  moss: 150,
  teal: 195,
  sky: 220,
  cobalt: 240,
  periwinkle: 260,
  indigo: 275,
  violet: 285,
  iris: 320,
  magenta: 340,
  parchment: null,
  ink: null,
}

/**
 * Snap an arbitrary CSS color string (hex, hsl, hsla) to the closest
 * `ThemeColor` we offer in the picker. Used when saving a bookmark to
 * convert the place's category color (which the server emits as a hex
 * or hsl string) into one of the discrete theme tokens collections /
 * bookmarks store. Returns `'blue'` when the input is unparseable.
 *
 * Matching rules:
 *   - Saturation < 8% → `neutral` (achromatic).
 *   - 8% ≤ saturation < 20% → `slate` (cool dim).
 *   - Otherwise → the entry in `themeColorHues` whose hue is closest on
 *     the color wheel (treating it as circular).
 */
export function closestThemeColor(input: string | null | undefined): ThemeColor {
  if (!input) return 'cobalt'
  const hsl = parseColorToHsl(input)
  if (!hsl) return 'cobalt'
  if (hsl.s < 8) return 'parchment'
  if (hsl.s < 20) return 'ink'

  let best: ThemeColor = 'cobalt'
  let bestDist = Infinity
  for (const [name, hue] of Object.entries(themeColorHues)) {
    if (hue === null) continue
    const diff = Math.abs(hsl.h - hue)
    const dist = Math.min(diff, 360 - diff)
    if (dist < bestDist) {
      bestDist = dist
      best = name as ThemeColor
    }
  }
  return best
}

/**
 * Resolve a stored colour to a hex value a map paint expression can use.
 *
 * `bookmarks.icon_color` holds either a `ThemeColor` NAME (`'cobalt'`) — what
 * the icon picker and `closestThemeColor` write — or a raw hex, which is the
 * column default. Vue components take the name and map it to Tailwind classes,
 * but MapLibre/Mapbox paint properties need a real colour, and neither engine
 * parses the `oklch()` the palette is authored in. So the palette variable is
 * resolved through the browser and normalised to hex.
 *
 * Results are cached: the `--color-*-500` palette is a fixed set of tokens,
 * not theme-dependent, so a name always resolves to the same value.
 */
const themeColorHexCache = new Map<string, string>()

export function themeColorToHex(
  color: string | null | undefined,
  fallback = '#F43F5E',
): string {
  if (!color) return fallback
  // Already a colour literal — hex, rgb(), hsl(), oklch(), a named CSS colour.
  if (color.startsWith('#') || color.includes('(')) return color

  const cached = themeColorHexCache.get(color)
  if (cached) return cached

  try {
    const probe = document.createElement('span')
    probe.style.position = 'absolute'
    probe.style.left = '-9999px'
    // `primary` is an accent token rather than a palette ramp.
    probe.style.color =
      color === 'primary'
        ? 'var(--color-primary)'
        : `var(--color-${color}-500)`
    document.body.appendChild(probe)
    const computed = getComputedStyle(probe).color
    document.body.removeChild(probe)
    if (!computed) return fallback

    const hex = cssColorToHex(computed)
    if (!hex) return fallback
    themeColorHexCache.set(color, hex)
    return hex
  } catch {
    return fallback
  }
}

/** Read theme primary from CSS variable (--primary) and convert to hex. Respects light/dark and accent. */
export function getPrimaryThemeHex(): string {
  try {
    const value = getComputedStyle(document.documentElement).getPropertyValue(
      '--primary',
    ).trim()
    if (!value) return getThemeColorHex('text-primary')
    // Theme stores primary as "H S% L%" (e.g. "221.2 83.2% 53.3%")
    const parts = value.split(/\s+/)
    if (parts.length >= 3) {
      const h = Number(parts[0])
      const s = Number(parts[1].replace('%', ''))
      const l = Number(parts[2].replace('%', ''))
      if (!Number.isNaN(h) && !Number.isNaN(s) && !Number.isNaN(l)) {
        return hslToHex(h, s, l)
      }
    }
  } catch {
    // fallback to span-based resolution
  }
  return getThemeColorHex('text-primary')
}

/** Resolve a Tailwind theme color utility (e.g. text-primary-700) to hex for canvas/MapLibre. */
export function getThemeColorHex(
  utilityClass:
    | 'text-primary'
    | 'text-primary-600'
    | 'text-primary-700'
    | 'text-primary-800'
    | 'text-primary-900',
): string {
  try {
    const span = document.createElement('span')
    span.style.position = 'absolute'
    span.style.left = '-9999px'
    span.className = utilityClass
    document.body.appendChild(span)
    const color = getComputedStyle(span).color
    document.body.removeChild(span)
    return rgbToHex(color)
  } catch {
    return '#04CB63'
  }
}

export function cssHslToHex(cssHsl: string): string {
  // Handle CSS HSL format like "hsl(var(--primary))"
  if (cssHsl.includes('var(--primary)')) {
    return getPrimaryThemeHex()
  }

  // Handle standard HSL format like "hsl(120, 50%, 50%)"
  const hslMatch = cssHsl.match(/hsl\((\d+),\s*(\d+)%,\s*(\d+)%\)/)
  if (hslMatch) {
    const h = parseInt(hslMatch[1])
    const s = parseInt(hslMatch[2])
    const l = parseInt(hslMatch[3])
    return hslToHex(h, s, l)
  }

  // Return default if parsing fails
  return '#04CB63'
}

/** The theme store's primary (an hsl string) as hex for the map, falling back to the rendered text colour. */
export function themePrimaryHex(themePrimary: string): string {
  return themeHslToHex(themePrimary) ?? getThemeColorHex('text-primary')
}

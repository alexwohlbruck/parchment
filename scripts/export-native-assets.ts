// Copies the web's icon packs and colours into the native apps: Lucide as its font plus a name → codepoint table
// keyed by every name the web's `resolveLucideIcon` accepts, Maki as vector assets, and as source the colour ramps
// (`lib/color/palette.ts`), each accent's surface tokens (`styles/themes.css`), the what3words data the server's
// encoder reads, the BIP-39 list the recovery words use, the globe sky's images (downscaled) and the 3D objects'
// model pack. Run from the repo root:
//   bun scripts/export-native-assets.ts
import { cpSync, mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { palette } from '../web/src/lib/color/palette'
import { hslToHex } from '../web/src/lib/color/color-tint'
import { ACCENT_COLORS } from '../web/src/lib/theme/themes'
import { wordlist } from '../web/node_modules/@scure/bip39/wordlists/english.js'
import sharp from '../web/node_modules/sharp'
import modelPack from '../web/src/lib/map-objects/model-pack.json'

const root = join(import.meta.dir, '..')
const modules = join(root, 'web/node_modules')
const ios = join(root, 'ios/Parchment')
const android = join(root, 'android/app/src/main')

const FONT_RENAMES: Record<string, string> = { filter: 'funnel', 'filter-x': 'funnel-x' }

function lucideNames(): Record<string, number> {
  const font = JSON.parse(readFileSync(join(modules, 'lucide-static/font/info.json'), 'utf8')) as Record<string, { encodedCode: string }>
  const exports = readFileSync(join(modules, 'lucide-vue-next/dist/esm/lucide-vue-next.js'), 'utf8')
  const names: Record<string, number> = {}
  const missing: string[] = []
  for (const [, aliases, file] of exports.matchAll(/export \{ (.+?) \} from '\.\/icons\/([a-z0-9-]+)\.js'/g)) {
    const glyph = font[file] ?? font[FONT_RENAMES[file]]
    if (!glyph) {
      missing.push(file)
      continue
    }
    const code = parseInt(glyph.encodedCode.replace('\\', ''), 16)
    for (const [, alias] of aliases.matchAll(/default as (\w+)/g)) {
      const name = alias.replace(/^Lucide/, '').replace(/Icon$/, '')
      if (name) names[name] = code
    }
  }
  if (missing.length) console.warn(`Lucide icons missing from the font: ${missing.join(', ')}`)
  return Object.fromEntries(Object.entries(names).sort(([a], [b]) => a.localeCompare(b)))
}

function makiIcons(): [string, string][] {
  const dir = join(modules, '@mapbox/maki/icons')
  return readdirSync(dir)
    .filter(file => file.endsWith('.svg'))
    .map(file => [file.replace(/\.svg$/, ''), readFileSync(join(dir, file), 'utf8')])
}

function svgPaths(svg: string): string[] {
  const paths = [...svg.matchAll(/<path[^>]*\sd="([^"]+)"/g)].map(([, d]) => d)
  if (!paths.length) throw new Error('Maki icon without a path')
  return paths
}

function writeIos(names: Record<string, number>, maki: [string, string][]) {
  const fonts = join(ios, 'Resources/Fonts')
  mkdirSync(fonts, { recursive: true })
  cpSync(join(modules, 'lucide-static/font/lucide.ttf'), join(fonts, 'lucide.ttf'))
  writeFileSync(join(fonts, 'lucide-names.json'), JSON.stringify(names))

  const catalog = join(ios, 'Icons.xcassets')
  rmSync(catalog, { recursive: true, force: true })
  mkdirSync(join(catalog, 'maki'), { recursive: true })
  writeFileSync(join(catalog, 'Contents.json'), JSON.stringify({ info: { author: 'xcode', version: 1 } }, null, 2))
  writeFileSync(
    join(catalog, 'maki/Contents.json'),
    JSON.stringify({ info: { author: 'xcode', version: 1 }, properties: { 'provides-namespace': true } }, null, 2),
  )
  for (const [name, svg] of maki) {
    const set = join(catalog, `maki/${name}.imageset`)
    mkdirSync(set)
    writeFileSync(join(set, `${name}.svg`), svg)
    writeFileSync(
      join(set, 'Contents.json'),
      JSON.stringify(
        {
          images: [{ filename: `${name}.svg`, idiom: 'universal' }],
          info: { author: 'xcode', version: 1 },
          properties: { 'preserves-vector-representation': true, 'template-rendering-intent': 'template' },
        },
        null,
        2,
      ),
    )
  }
}

function writeAndroid(names: Record<string, number>, maki: [string, string][]) {
  mkdirSync(join(android, 'res/font'), { recursive: true })
  cpSync(join(modules, 'lucide-static/font/lucide.ttf'), join(android, 'res/font/lucide.ttf'))
  mkdirSync(join(android, 'assets'), { recursive: true })
  writeFileSync(join(android, 'assets/lucide-names.json'), JSON.stringify(names))

  const drawables = join(android, 'res/drawable')
  mkdirSync(drawables, { recursive: true })
  for (const file of readdirSync(drawables)) if (file.startsWith('maki_')) rmSync(join(drawables, file))
  for (const [name, svg] of maki) {
    const paths = svgPaths(svg)
      .map(d => `    <path android:fillColor="#FF000000" android:pathData="${d}" />`)
      .join('\n')
    writeFileSync(
      join(drawables, `maki_${name.replaceAll('-', '_').toLowerCase()}.xml`),
      `<vector xmlns:android="http://schemas.android.com/apk/res/android"\n    android:width="15dp"\n    android:height="15dp"\n    android:viewportWidth="15"\n    android:viewportHeight="15">\n${paths}\n</vector>\n`,
    )
  }
}

const GENERATED = 'Generated by scripts/export-native-assets.ts from web/src/lib/color/palette.ts.'
const shades = Object.keys(palette.parchment)
const capitalize = (hue: string) => hue[0].toUpperCase() + hue.slice(1)
const argb = (hex: string) => `0xFF${hex.slice(1).toUpperCase()}`

function writePalette() {
  const swiftCases = Object.entries(palette)
    .map(([hue, ramp]) => `        case .${hue}: [${Object.values(ramp).map(argb).join(', ')}]`)
    .join('\n')
  writeFileSync(
    join(ios, 'lib/theme/Palette.swift'),
    `// ${GENERATED}\n\n/// The web's colour ramps, shades ${shades.join(', ')} as 0xAARRGGBB.\nenum PaletteHue: String, CaseIterable, Sendable {\n    case ${Object.keys(palette).join(', ')}\n\n    static let shades = [${shades.join(', ')}]\n\n    var ramp: [UInt32] {\n        switch self {\n${swiftCases}\n        }\n    }\n}\n`,
  )
  const kotlinEntries = Object.entries(palette)
    .map(([hue, ramp]) => `    ${capitalize(hue)}(${Object.values(ramp).map(hex => `${argb(hex)}L`).join(', ')}),`)
    .join('\n')
  writeFileSync(
    join(android, 'java/app/parchment/lib/color/Palette.kt'),
    `// ${GENERATED}\n\npackage app.parchment.lib.color\n\n/** The web's colour ramps, shades ${shades.join(', ')} as ARGB. */\nenum class PaletteHue(vararg val ramp: Long) {\n${kotlinEntries}\n    ;\n\n    companion object {\n        val SHADES = listOf(${shades.join(', ')})\n    }\n}\n`,
  )
}

type AccentTokens = Record<string, string>

function accentThemes(): Record<string, { light: AccentTokens; dark: AccentTokens }> {
  const css = readFileSync(join(root, 'web/src/styles/themes.css'), 'utf8')
  const tokens = (selector: string): AccentTokens => {
    const block = css.match(new RegExp(`^\\${selector} \\{([^}]*)\\}`, 'm'))?.[1]
    if (!block) throw new Error(`No ${selector} in themes.css`)
    const entries = [...block.matchAll(/--([a-z-]+):\s*([\d.]+) ([\d.]+)% ([\d.]+)%;/g)].map(([, name, h, sat, l]) => [
      name.replace(/-([a-z])/g, (_, c: string) => c.toUpperCase()),
      argb(hslToHex(Number(h), Number(sat), Number(l))),
    ])
    return Object.fromEntries(entries)
  }
  return Object.fromEntries(
    ACCENT_COLORS.map(accent => [accent, { light: tokens(`.theme-${accent}`), dark: tokens(`.theme-${accent}.dark`) }]),
  )
}

function writeAccentThemes() {
  const themes = accentThemes()
  const names = Object.keys(themes.parchment.light)
  for (const [accent, { light, dark }] of Object.entries(themes)) {
    for (const mode of [light, dark]) {
      if (Object.keys(mode).join() !== names.join()) throw new Error(`${accent} doesn't set the same tokens as parchment`)
    }
  }
  const generated = 'Generated by scripts/export-native-assets.ts from web/src/styles/themes.css.'
  const swiftTokens = (tokens: AccentTokens) => names.map(name => `${name}: ${tokens[name]}`).join(', ')
  writeFileSync(
    join(ios, 'lib/theme/AccentThemes.swift'),
    `// ${generated}\n\n/// One accent's surface tokens in one appearance, as 0xAARRGGBB.\nstruct AccentTokens: Equatable, Sendable {\n${names.map(name => `    let ${name}: UInt32`).join('\n')}\n}\n\nenum AccentColor: String, CaseIterable, Sendable {\n    case ${Object.keys(themes).join(', ')}\n\n    static let \`default\` = AccentColor.parchment\n\n    var light: AccentTokens {\n        switch self {\n${Object.entries(themes).map(([accent, t]) => `        case .${accent}: AccentTokens(${swiftTokens(t.light)})`).join('\n')}\n        }\n    }\n\n    var dark: AccentTokens {\n        switch self {\n${Object.entries(themes).map(([accent, t]) => `        case .${accent}: AccentTokens(${swiftTokens(t.dark)})`).join('\n')}\n        }\n    }\n}\n`,
  )
  const kotlinTokens = (tokens: AccentTokens) => `AccentTokens(${names.map(name => `${tokens[name]}L`).join(', ')})`
  writeFileSync(
    join(android, 'java/app/parchment/styles/AccentThemes.kt'),
    `// ${generated}\n\npackage app.parchment.styles\n\n/** One accent's surface tokens in one appearance, as ARGB. */\ndata class AccentTokens(\n${names.map(name => `    val ${name}: Long,`).join('\n')}\n)\n\nenum class AccentColor(val light: AccentTokens, val dark: AccentTokens) {\n${Object.entries(themes).map(([accent, t]) => `    ${capitalize(accent)}(${kotlinTokens(t.light)}, ${kotlinTokens(t.dark)}),`).join('\n')}\n    ;\n\n    companion object {\n        val DEFAULT = Parchment\n    }\n}\n`,
  )
}

const WHATFREEWORDS = ['whatfreewords-words.txt', 'whatfreewords-regions.bin']

function copyWhatFreeWords() {
  const source = join(root, 'server/src/lib/whatfreewords')
  for (const dir of [join(ios, 'Resources/whatfreewords'), join(android, 'assets')]) {
    mkdirSync(dir, { recursive: true })
    for (const file of WHATFREEWORDS) cpSync(join(source, file), join(dir, file))
  }
}

function writeRecoveryWordList() {
  if (wordlist.length !== 2048) throw new Error(`BIP-39 list has ${wordlist.length} words`)
  const text = `${wordlist.join('\n')}\n`
  writeFileSync(join(ios, 'Resources/bip39-english.txt'), text)
  writeFileSync(join(android, 'assets/bip39-english.txt'), text)
}

/** The engine keeps each image as RGBA, about 100 MB at the web's sizes; half the width keeps a quarter of that. */
const GLOBE_SKY_MAX_WIDTH = 2048
const GLOBE_SKY_IMAGES = ['night-lights.webp', 'milky-way.webp', 'transmittance.png', 'clouds.webp', 'ocean-mask.webp', 'moon.webp']

async function writeGlobeSky(dir: string) {
  mkdirSync(dir, { recursive: true })
  const source = join(root, 'web/src/assets/map-globe')
  for (const file of GLOBE_SKY_IMAGES) {
    const image = sharp(join(source, file)).resize({ width: GLOBE_SKY_MAX_WIDTH, withoutEnlargement: true })
    const out = join(dir, `globe-sky-${file}`)
    await (file.endsWith('.png') ? image.png() : image.webp({ quality: 90 })).toFile(out)
  }
}

function copyModelPack(dir: string) {
  mkdirSync(dir, { recursive: true })
  cpSync(join(root, 'web/public/models', modelPack.file), join(dir, 'objects.pack'))
}

const names = lucideNames()
const maki = makiIcons()
writeIos(names, maki)
writeAndroid(names, maki)
writePalette()
writeAccentThemes()
copyWhatFreeWords()
writeRecoveryWordList()
await writeGlobeSky(join(ios, 'Resources/globe-sky'))
await writeGlobeSky(join(android, 'assets/globe-sky'))
copyModelPack(join(ios, 'Resources/models'))
copyModelPack(join(android, 'assets/models'))
console.log(`Lucide: ${Object.keys(names).length} names. Maki: ${maki.length} icons.`)

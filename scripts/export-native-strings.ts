// Writes the native apps' string resources from the web's i18n JSON (docs/native/features/00b-i18n.md). Run from the repo root:
//   bun scripts/export-native-strings.ts [--platform ios|android] [--out <dir>] [--check]
// --out writes the same repo-relative paths under <dir>. --check exports to a temp dir and fails if any output differs,
// if UI code outside debug sources passes a natural-language literal to Text(), or if Swift builds a LocalizedStringKey
// from an interpolated literal, which looks up a "%@" format key and shows the raw key.
import { existsSync, mkdirSync, mkdtempSync, readdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { dirname, join } from 'node:path'

const root = join(import.meta.dir, '..')
const i18nDir = join(root, 'web/src/lib/i18n')
const IOS_CATALOG = 'ios/Parchment/Localizable.xcstrings'
const IOS_PROJECT = 'ios/project.yml'
const IOS_INFO_PLIST_CATALOG = 'ios/Parchment/InfoPlist.xcstrings'
const IOS_SHORTCUTS_CATALOG = 'ios/Parchment/AppShortcuts.xcstrings'
const SHORTCUT_PHRASES = 'platform.shortcuts.phrase.'

/** Web keys behind iOS's Info.plist usage strings; a key inside a plist dictionary is localised by its own name. */
export const INFO_PLIST_KEYS: Record<string, string> = {
  'systemPermissions.location': 'NSLocationWhenInUseUsageDescription',
  'systemPermissions.locationAlways': 'NSLocationAlwaysAndWhenInUseUsageDescription',
  'systemPermissions.preciseLocation.guidance': 'Guidance',
  'systemPermissions.motion': 'NSMotionUsageDescription',
  'systemPermissions.camera': 'NSCameraUsageDescription',
  // Home Screen quick action titles are looked up by their value.
  'platform.shortcuts.search': 'ShortcutSearch',
  'platform.shortcuts.directions': 'ShortcutDirections',
}

/** The messages under their Info.plist names, for `InfoPlist.xcstrings`. */
export function infoPlistMessages(messages: Record<string, Messages>): Record<string, Messages> {
  return Object.fromEntries(Object.entries(messages).map(([tag, values]) => [
    tag,
    Object.fromEntries(Object.entries(INFO_PLIST_KEYS).filter(([key]) => key in values).map(([key, plist]) => [plist, values[key]])),
  ]))
}
/** App Shortcut phrases, keyed by the English phrase as Swift writes it: `{place}` becomes `${place}`. */
export function shortcutPhraseMessages(messages: Record<string, Messages>, baseTag: string): Record<string, Messages> {
  const phrase = (value: string) => value.replace(/\{(\w+)\}/g, '${$1}')
  const keys = Object.keys(messages[baseTag]).filter(key => key.startsWith(SHORTCUT_PHRASES))
  return Object.fromEntries(Object.entries(messages).map(([tag, values]) => [
    tag,
    Object.fromEntries(keys.filter(key => key in values).map(key => [phrase(messages[baseTag][key]), phrase(values[key])])),
  ]))
}
const ANDROID_RES = 'android/app/src/main/res'
const ANDROID_SOURCES = 'android/app/src/main/java'
/** The Wear OS app (31) gets the same catalogue. */
const WEAR_RES = 'android/wear/src/main/res'
const WEAR_SOURCES = 'android/wear/src/main/java'
const IOS_SOURCES = 'ios/Parchment'

export type Messages = Record<string, string>

export interface Locale {
  tag: string
  ios: string
  androidQualifier: string | null
}

/** Keys repeated within one object, which `JSON.parse` silently collapses to the last copy (a text merge can leave them). */
export function duplicateKeys(json: string): string[] {
  const found: string[] = []
  const stack: { keys: Set<string>; path: string }[] = []
  let pending = ''
  for (let i = 0; i < json.length; i++) {
    const c = json[i]
    if (c === '"') {
      let end = i + 1
      while (json[end] !== '"') end += json[end] === '\\' ? 2 : 1
      const text = JSON.parse(json.slice(i, end + 1)) as string
      let next = end + 1
      while (/\s/.test(json[next] ?? '')) next++
      const top = stack[stack.length - 1]
      if (json[next] === ':' && top) {
        if (top.keys.has(text)) found.push(top.path + text)
        top.keys.add(text)
        pending = top.path + text + '.'
      }
      i = end
    } else if (c === '{') {
      stack.push({ keys: new Set(), path: pending })
    } else if (c === '}') {
      stack.pop()
    }
  }
  return found
}

export function flatten(tree: unknown, prefix = '', out: Messages = {}, errors: string[] = []): Messages {
  for (const [key, value] of Object.entries(tree as Record<string, unknown>)) {
    const path = prefix ? `${prefix}.${key}` : key
    if (value !== null && typeof value === 'object' && !Array.isArray(value)) flatten(value, path, out, errors)
    else if (typeof value === 'string') out[path] = value
    else errors.push(`${path} is ${Array.isArray(value) ? 'an array' : typeof value}, not a string`)
  }
  return out
}

export function androidName(key: string): string {
  return key.replace(/\./g, '__').replace(/[^A-Za-z0-9_]/g, '_')
}

export function androidCollisions(keys: string[]): string[][] {
  const byName = new Map<string, string[]>()
  for (const key of keys) byName.set(androidName(key), [...(byName.get(androidName(key)) ?? []), key])
  return [...byName.values()].filter(group => group.length > 1)
}

export function escapeAndroid(value: string): string {
  const escaped = value
    .replace(/\\/g, '\\\\')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/'/g, "\\'")
    .replace(/"/g, '\\"')
    .replace(/\n/g, '\\n')
    .replace(/\t/g, '\\t')
    .replace(/^[@?]/, '\\$&')
    .replace(/(?<= ) /g, '\\u0020')
  return escaped.replace(/^ /, '\\u0020').replace(/ $/, '\\u0020')
}

export function locales(tags: string[]): Locale[] {
  const language = (tag: string) => tag.split('-')[0]
  const shared = (tag: string) => tags.filter(other => language(other) === language(tag)).length > 1
  return tags.map(tag => ({
    tag,
    ios: shared(tag) ? tag : language(tag),
    androidQualifier: shared(tag) ? `b+${tag.replace(/-/g, '+')}` : language(tag),
  }))
}

export function renderXcstrings(base: Locale, all: Locale[], messages: Record<string, Messages>): string {
  const strings: Record<string, unknown> = {}
  for (const key of Object.keys(messages[base.tag]).sort()) {
    const localizations: Record<string, unknown> = {}
    for (const locale of all) {
      const value = messages[locale.tag][key]
      if (value !== undefined) localizations[locale.ios] = { stringUnit: { state: 'translated', value } }
    }
    strings[key] = { extractionState: 'manual', localizations }
  }
  return `${JSON.stringify({ sourceLanguage: base.ios, strings, version: '1.0' }, null, 2)}\n`
}

const BUNDLE_LOCALIZATIONS = /^(\s*CFBundleLocalizations:).*$/m

export function withBundleLocalizations(projectYml: string, all: Locale[]): string {
  if (!BUNDLE_LOCALIZATIONS.test(projectYml)) throw new Error(`${IOS_PROJECT} has no CFBundleLocalizations line`)
  return projectYml.replace(BUNDLE_LOCALIZATIONS, `$1 [${all.map(locale => locale.ios).join(', ')}]`)
}

export function renderStringsXml(keys: string[], values: Messages, isBase: boolean): string {
  const lines = keys
    .filter(key => values[key] !== undefined)
    .map(key => {
      const value = values[key]
      const formatted = value.includes('%') ? ' formatted="false"' : ''
      return `    <string name="${androidName(key)}"${formatted}>${escapeAndroid(value)}</string>`
    })
  const open = isBase ? '<resources xmlns:tools="http://schemas.android.com/tools" tools:ignore="MissingTranslation">' : '<resources>'
  return ['<?xml version="1.0" encoding="utf-8"?>', open, ...lines, '</resources>', ''].join('\n')
}

export function renderLocaleConfig(all: Locale[]): string {
  return [
    '<?xml version="1.0" encoding="utf-8"?>',
    '<locale-config xmlns:android="http://schemas.android.com/apk/res/android">',
    ...all.map(locale => `    <locale android:name="${locale.tag}" />`),
    '</locale-config>',
    '',
  ].join('\n')
}

const TEXT_LITERAL = /\bText\(\s*"((?:[^"\\]|\\.)*)"/g

/** `Text("…")` calls whose literal has words once its `$…` templates are removed. */
export function hardCodedText(source: string): string[] {
  return [...source.matchAll(TEXT_LITERAL)]
    .map(match => match[1])
    .filter(literal => /\p{L}{2,}/u.test(literal.replace(/\$\{[^}]*\}|\$\w+/g, '')))
}

const SWIFT_TEXT_LITERAL = /\bText\(\s*(verbatim:\s*)?"((?:[^"\\\n]|\\.)*)"/g
const WEB_KEY = /^[a-z][\w-]*(\.[\w:-]+)+$/

function withoutSwiftInterpolations(literal: string): string {
  let out = ''
  for (let i = 0; i < literal.length; i++) {
    if (literal[i] === '\\' && literal[i + 1] === '(') {
      let depth = 0
      for (i++; i < literal.length; i++) {
        if (literal[i] === '(') depth++
        else if (literal[i] === ')' && --depth === 0) break
      }
    } else out += literal[i]
  }
  return out
}

/** SwiftUI `Text("…")` calls that show words rather than a web key: free text, a key with interpolations, or `verbatim:`. */
export function hardCodedSwiftText(source: string): string[] {
  return [...source.matchAll(SWIFT_TEXT_LITERAL)]
    .filter(([, verbatim, literal]) => {
      const text = withoutSwiftInterpolations(literal)
      if (!/\p{L}{2,}/u.test(text)) return false
      return Boolean(verbatim) || text !== literal || !WEB_KEY.test(text)
    })
    .map(([match]) => match.slice(match.indexOf('(') + 1).trim())
}

const SWIFT_RUNTIME_KEY = new RegExp(String.raw`\b(?:LocalizedStringKey\(\s*(?:String\(|stringLiteral:|"[^"\n]*\\\()|LocalizationValue\(\s*"[^"\n]*\\\(|(?:Label|Button|LabeledContent|Toggle|Section|SettingsSection|TextField|SecureField|Picker|Menu|Link|ContentUnavailableView|navigationTitle|accessibilityLabel)\(\s*"[a-z][\w-]*\.[^"\n]*\\\(|\btitle:\s*"[a-z][\w-]*\.[^"\n]*\\\()`, 'g')

/** Swift that turns a key built at runtime into a `LocalizedStringKey`; interpolating one looks up `"a.%@"`. Use `t()`. */
export function swiftRuntimeKeys(source: string): string[] {
  return [...source.matchAll(SWIFT_RUNTIME_KEY)].map(([match]) => match)
}

function sourceFiles(dir: string, extension: string): string[] {
  return readdirSync(dir, { withFileTypes: true }).flatMap(entry => {
    const path = join(dir, entry.name)
    if (entry.isDirectory()) return entry.name === 'debug' ? [] : sourceFiles(path, extension)
    return entry.name.endsWith(extension) ? [path] : []
  })
}

function hardCodedUiText(platforms: Platform[]): string[] {
  const scans: [Platform, string, string, (source: string) => string[], (literal: string) => string][] = [
    ['android', ANDROID_SOURCES, '.kt', hardCodedText, literal => `Text("${literal}")`],
    ['android', WEAR_SOURCES, '.kt', hardCodedText, literal => `Text("${literal}")`],
    ['ios', IOS_SOURCES, '.swift', hardCodedSwiftText, call => `Text(${call})`],
    ['ios', IOS_SOURCES, '.swift', swiftRuntimeKeys, call => `${call}… builds a key at runtime; use t()`],
  ]
  return scans
    .filter(([platform]) => platforms.includes(platform))
    .flatMap(([, dir, extension, scan, show]) =>
      sourceFiles(join(root, dir), extension).flatMap(file =>
        scan(readFileSync(file, 'utf8')).map(literal => `${file.slice(root.length + 1)}: ${show(literal)}`),
      ),
    )
}

function fallbackLocale(): string {
  const source = readFileSync(join(i18nDir, 'index.ts'), 'utf8')
  const match = source.match(/fallbackLocale:\s*['"]([^'"]+)['"]/)
  if (!match) throw new Error('No fallbackLocale in web/src/lib/i18n/index.ts')
  return match[1]
}

interface Export {
  files: Record<string, string>
  keyCount: number
  warnings: string[]
}

export type Platform = 'ios' | 'android'
const PLATFORMS: Platform[] = ['ios', 'android']

export function buildExport(platforms: Platform[] = PLATFORMS): Export {
  const tags = readdirSync(i18nDir)
    .filter(file => file.endsWith('.json'))
    .map(file => file.replace(/\.json$/, ''))
    .sort()
  const baseTag = fallbackLocale()
  if (!tags.includes(baseTag)) throw new Error(`Fallback locale ${baseTag} has no JSON file`)

  const errors: string[] = []
  const warnings: string[] = []
  const messages: Record<string, Messages> = {}
  for (const tag of tags) {
    const json = readFileSync(join(i18nDir, `${tag}.json`), 'utf8')
    for (const key of duplicateKeys(json)) errors.push(`${tag}.json repeats ${key}`)
    messages[tag] = flatten(JSON.parse(json), '', {}, errors)
  }
  const baseKeys = Object.keys(messages[baseTag]).sort()

  for (const group of androidCollisions(baseKeys)) errors.push(`Android name ${androidName(group[0])} collides: ${group.join(', ')}`)
  if (errors.length) throw new Error(errors.join('\n'))

  for (const tag of tags.filter(tag => tag !== baseTag)) {
    const missing = baseKeys.filter(key => !(key in messages[tag]))
    const extra = Object.keys(messages[tag]).filter(key => !(key in messages[baseTag]))
    if (missing.length) warnings.push(`${tag} lacks ${missing.length} ${baseTag} keys (falls back to ${baseTag}):\n  ${missing.join('\n  ')}`)
    if (extra.length) warnings.push(`${tag} has ${extra.length} keys ${baseTag} lacks (skipped):\n  ${extra.join('\n  ')}`)
    for (const key of extra) delete messages[tag][key]
  }

  const all = locales([baseTag, ...tags.filter(tag => tag !== baseTag)])
  const base = all[0]
  const files: Record<string, string> = {}
  if (platforms.includes('ios')) {
    files[IOS_CATALOG] = renderXcstrings(base, all, messages)
    files[IOS_INFO_PLIST_CATALOG] = renderXcstrings(base, all, infoPlistMessages(messages))
    files[IOS_SHORTCUTS_CATALOG] = renderXcstrings(base, all, shortcutPhraseMessages(messages, baseTag))
    files[IOS_PROJECT] = withBundleLocalizations(readFileSync(join(root, IOS_PROJECT), 'utf8'), all)
  }
  if (platforms.includes('android')) {
    for (const locale of all) {
      const dir = locale === base ? 'values' : `values-${locale.androidQualifier}`
      const xml = renderStringsXml(baseKeys, messages[locale.tag], locale === base)
      files[`${ANDROID_RES}/${dir}/strings.xml`] = xml
      files[`${WEAR_RES}/${dir}/strings.xml`] = xml
    }
    files[`${ANDROID_RES}/xml/locales_config.xml`] = renderLocaleConfig(all)
  }

  return { files, keyCount: baseKeys.length, warnings }
}

function write(files: Record<string, string>, dir: string) {
  for (const [path, contents] of Object.entries(files)) {
    mkdirSync(dirname(join(dir, path)), { recursive: true })
    writeFileSync(join(dir, path), contents)
  }
}

function diff(files: Record<string, string>, dir: string): string[] {
  const scratch = mkdtempSync(join(tmpdir(), 'native-strings-'))
  write(files, scratch)
  const stale: string[] = []
  for (const path of Object.keys(files)) {
    const committed = join(dir, path)
    if (!existsSync(committed)) {
      stale.push(`${path}: missing`)
      continue
    }
    if (readFileSync(committed, 'utf8') !== readFileSync(join(scratch, path), 'utf8')) {
      const result = Bun.spawnSync(['git', 'diff', '--no-index', '--stat', committed, join(scratch, path)])
      stale.push(`${path}: differs\n${result.stdout.toString().trim()}`)
    }
  }
  rmSync(scratch, { recursive: true, force: true })
  return stale
}

function main() {
  const args = process.argv.slice(2)
  const outIndex = args.indexOf('--out')
  const out = outIndex >= 0 ? args[outIndex + 1] : root
  if (!out) throw new Error('--out needs a directory')

  const platformIndex = args.indexOf('--platform')
  const platform = platformIndex >= 0 ? args[platformIndex + 1] : undefined
  if (platform !== undefined && !PLATFORMS.includes(platform as Platform)) throw new Error(`--platform must be one of ${PLATFORMS.join(', ')}`)
  const platforms = platform ? [platform as Platform] : PLATFORMS
  const result = buildExport(platforms)
  for (const warning of result.warnings) console.warn(`warning: ${warning}`)

  if (args.includes('--check')) {
    const stale = diff(result.files, out)
    if (stale.length) {
      console.error(`Native strings are out of date; run bun scripts/export-native-strings.ts\n${stale.join('\n')}`)
      process.exit(1)
    }
    const literals = hardCodedUiText(platforms)
    if (literals.length) {
      console.error(`Hard-coded UI text; add it to the web i18n JSON and use the key (stringResource() on Android) or t():\n${literals.join('\n')}`)
      process.exit(1)
    }
    console.log(`Native strings match the web (${result.keyCount} keys)`)
    return
  }

  write(result.files, out)
  console.log(`Exported ${result.keyCount} keys to ${out}`)
  for (const path of Object.keys(result.files)) console.log(`  ${path}`)
}

if (import.meta.main) main()

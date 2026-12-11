import { describe, expect, test } from 'bun:test'
import {
  duplicateKeys,
  androidCollisions,
  androidName,
  escapeAndroid,
  flatten,
  hardCodedSwiftText,
  hardCodedText,
  swiftRuntimeKeys,
  locales,
  renderStringsXml,
  infoPlistMessages,
  shortcutPhraseMessages,
  withBundleLocalizations,
} from './export-native-strings'

test('flattens nested keys and reports values that are not strings', () => {
  const errors: string[] = []
  expect(flatten({ a: { b: 'x', c: { d: 'y' } }, n: 1, l: ['z'] }, '', {}, errors)).toEqual({ 'a.b': 'x', 'a.c.d': 'y' })
  expect(errors).toEqual(['n is number, not a string', 'l is an array, not a string'])
})

test('names resources from keys and finds names two keys share', () => {
  expect(androidName('settings.auth.scopes.places:read.title')).toBe('settings__auth__scopes__places_read__title')
  expect(androidName('guidance.voice.maneuvers.slight-left')).toBe('guidance__voice__maneuvers__slight_left')
  expect(androidCollisions(['a.b-c', 'a.b_c', 'a.d'])).toEqual([['a.b-c', 'a.b_c']])
})

test('escapes values so Android reads them back verbatim', () => {
  expect(escapeAndroid(`Delete "{name}"? It's gone`)).toBe(`Delete \\"{name}\\"? It\\'s gone`)
  expect(escapeAndroid('@:general.cancel')).toBe('\\@:general.cancel')
  expect(escapeAndroid('?')).toBe('\\?')
  expect(escapeAndroid('a\nb & <c> \\')).toBe('a\\nb &amp; &lt;c&gt; \\\\')
  expect(escapeAndroid(' a  b ')).toBe('\\u0020a \\u0020b\\u0020')
})

test('marks values with percent signs as unformatted', () => {
  const xml = renderStringsXml(['a.pct', 'a.plain'], { 'a.pct': '{pct}% done', 'a.plain': 'Done' }, false)
  expect(xml).toContain('<string name="a__pct" formatted="false">{pct}% done</string>')
  expect(xml).toContain('<string name="a__plain">Done</string>')
})

test('qualifies locales by region only when a language ships twice', () => {
  expect(locales(['en-US', 'es-ES']).map(l => [l.ios, l.androidQualifier])).toEqual([['en', 'en'], ['es', 'es']])
  expect(locales(['en-US', 'en-GB']).map(l => [l.ios, l.androidQualifier])).toEqual([['en-US', 'b+en+US'], ['en-GB', 'b+en+GB']])
})

test('flags Text literals with words but not templates or symbols', () => {
  const source = `Text("Item icons") Text("\${count}") Text("$count") Text("·") Text("\${t("a")} · $n") Text( "Hi \${name}")`
  expect(hardCodedText(source)).toEqual(['Item icons', 'Hi ${name}'])
})

test('flags SwiftUI Text that shows words instead of a web key', () => {
  const source = String.raw`Text("place.title") Text("\(count)") Text("·") Text("\(a) · \(b)") Text("Hello") Text("auth.otp.description \(email)") Text(verbatim: "Maki") Text(verbatim: name) Text("settings.auth.scopes.places:read.title")`
  expect(hardCodedSwiftText(source)).toEqual(['"Hello"', '"auth.otp.description \\(email)"', 'verbatim: "Maki"'])
})

test('flags LocalizedStringKeys built from interpolated or runtime strings', () => {
  const source = String.raw`Text(LocalizedStringKey("a.detail.\(mode)")) LocalizedStringKey(String("a.b.\(x)")) LocalizedStringKey(stringLiteral: key)
    String(localized: String.LocalizationValue("a.\(k).title")) .navigationTitle("a.tools.\(tool)") Label("a.modes.\(m)", systemImage: "x")
    SettingsItem(title: "a.modes.\(m)", systemImage: "x") LocalizedStringKey(labelKey) LocalizedStringKey(free ? "a.b" : "a.c")
    Text(t("a.b.\(x)")) Button("a.save") { } withIdentifier: "tiles-\(id)" Label("\(count)", systemImage: "x")`
  expect(swiftRuntimeKeys(source)).toEqual([
    'LocalizedStringKey("a.detail.\\(', 'LocalizedStringKey(String(', 'LocalizedStringKey(stringLiteral:',
    'LocalizationValue("a.\\(', 'navigationTitle("a.tools.\\(', 'Label("a.modes.\\(', 'title: "a.modes.\\(',
  ])
})

test('writes the web locales into the iOS project', () => {
  const all = locales(['en-US', 'es-ES', 'fr-FR'])
  expect(withBundleLocalizations('info:\n  CFBundleLocalizations: [en]\n  UILaunchScreen: {}\n', all)).toBe('info:\n  CFBundleLocalizations: [en, es, fr]\n  UILaunchScreen: {}\n')
  expect(() => withBundleLocalizations('info: {}\n', all)).toThrow()
})

test('renames the usage strings to their Info.plist keys and leaves everything else out', () => {
  const out = infoPlistMessages({
    'en-US': { 'systemPermissions.location': 'Where you are', 'systemPermissions.preciseLocation.guidance': 'Precise', 'general.done': 'Done' },
  })
  expect(out['en-US']).toEqual({ NSLocationWhenInUseUsageDescription: 'Where you are', Guidance: 'Precise' })
})

test('keys App Shortcut phrases by their English text with Swift placeholders', () => {
  const out = shortcutPhraseMessages({
    'en-US': { 'platform.shortcuts.phrase.home.1': 'Home with {applicationName}', 'general.open': 'Open' },
    'es-ES': { 'platform.shortcuts.phrase.home.1': 'A casa con {applicationName}' },
  }, 'en-US')
  expect(out).toEqual({
    'en-US': { 'Home with ${applicationName}': 'Home with ${applicationName}' },
    'es-ES': { 'Home with ${applicationName}': 'A casa con ${applicationName}' },
  })
})

describe('duplicateKeys', () => {
  test('finds a section a text merge left twice, with its path', () => {
    expect(duplicateKeys('{"a": {"b": 1}, "watch": {"x": "1"}, "watch": {"y": "2"}}')).toEqual(['watch'])
    expect(duplicateKeys('{"watch": {"home": {"saved": "a", "saved": "b"}}}')).toEqual(['watch.home.saved'])
  })

  test('allows the same key in different objects and quoted colons in values', () => {
    expect(duplicateKeys('{"a": {"title": "x: \\"y\\""}, "b": {"title": "z"}}')).toEqual([])
  })
})

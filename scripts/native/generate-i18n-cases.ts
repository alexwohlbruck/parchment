// Writes scripts/native/i18n-cases.json, the formatter cases both native apps test against, by running each case
// through the web's own vue-i18n instance. Run from the repo root after changing a case or upgrading vue-i18n:
//   bun scripts/native/generate-i18n-cases.ts
import { readFileSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'

const root = join(import.meta.dir, '../..')
const BASE = 'en-US'

Object.defineProperty(globalThis, 'navigator', { value: { language: BASE }, configurable: true })
const { i18n } = await import('../../web/src/lib/i18n/index.ts')
const esES = JSON.parse(readFileSync(join(root, 'web/src/lib/i18n/es-ES.json'), 'utf8'))

type Args = Record<string, string | number> | (string | number)[]
type Case = [locale: string, key: string, args?: Args, count?: number]

const SYNTHETIC: Record<string, Record<string, string>> = {
  'en-US': {
    linked: '@:general.cancel or @:general.save',
    linkedModifiers: '@.upper:general.cancel and @.lower:general.save and @.capitalize:__fixture.lowercase',
    linkedNamed: '@:{target} now',
    linkedPlural: '@:layers.store.layers ready',
    linkedMissing: 'Go @:__fixture.nothing',
    linkedTrailingDot: 'Tap @:general.cancel.',
    lowercase: 'keep going',
    modulo: 'At %{percent} now',
    looseAt: 'user@server',
    looseBrace: 'a}b',
    spacedPlaceholder: 'Hi { name }!',
    spacedPipes: ' one  |  {count} more ',
    pipesNoSpaces: 'one|many',
    fourForms: 'none | one | two | {n} many',
    escapes: "{'\\u0041'} and {'it\\'s'} and {'\\\\'}",
    listAndNamed: '{0} by {name}',
  },
  'es-ES': {
    linked: '@:general.cancel o @:general.save',
    linkedFallback: 'Error: @:auth.passkey.signInFailed',
  },
}

const CASES: Case[] = [
  ['en-US', 'general.cancel'],
  ['es-ES', 'general.cancel'],
  ['es-ES', 'auth.passkey.signInFailed'],
  ['en-US', 'general.cancel', undefined, 3],
  ['en-US', 'notes.noteTitle', { id: 42 }],
  ['en-US', 'layers.delete.title', { name: 'Bike lanes' }],
  ['es-ES', 'layers.delete.title', { name: 'Carriles bici' }],
  ['en-US', 'layers.delete.title'],
  ['en-US', 'directions.leg.comfortable', { pct: 80 }],
  ['es-ES', 'directions.leg.comfortable', { pct: 12.5 }],
  ['en-US', 'directions.colorBy.pair', { first: 'Speed', second: 'Grade' }],
  ['en-US', 'layers.configuration.fields.tileUrlPlaceholder', [2]],
  ['es-ES', 'layers.configuration.fields.tileUrlPlaceholder', [3]],
  ['en-US', 'layers.editor.errors.tileTemplate'],
  ['es-ES', 'layers.editor.errors.tileTemplate'],
  ['en-US', 'friends.addDialog.formatHint'],
  ['en-US', 'auth.signIn.emailPlaceholder'],
  ['en-US', 'layers.store.layers', undefined, 0],
  ['en-US', 'layers.store.layers', undefined, 1],
  ['en-US', 'layers.store.layers', undefined, 2],
  ['es-ES', 'layers.store.layers', undefined, 5],
  ['en-US', 'layers.store.layers'],
  ['en-US', 'directions.station.steps', { n: 4 }, 4],
  ['en-US', 'directions.station.steps', undefined, 1],
  ['es-ES', 'directions.station.steps', undefined, 12],
  ['en-US', 'place.reviews.ratings', { count: '1,204' }, 1204],
  ['en-US', 'place.bikeshare.bikes', undefined, 1],
  ['es-ES', 'place.bikeshare.ebikes', undefined, 3],
  ['en-US', 'settings.integrations.degraded.bannerTitle', { names: 'Valhalla' }, 1],
  ['en-US', 'settings.integrations.degraded.bannerTitle', { names: 'Valhalla, Pelias' }, 2],
  ['en-US', 'canvases.layerCount', undefined, 0],
  ['en-US', 'canvases.layerCount', undefined, 1],
  ['en-US', 'canvases.layerCount', undefined, 7],
  ['es-ES', 'canvases.layerCount', undefined, 0],
  ['en-US', 'canvases.layerCount'],
  ['en-US', 'settings.ask.history.clear.description', undefined, 2],
  ['en-US', 'libraryImport.notes.submit', { count: 0 }, 0],
  ['es-ES', 'libraryImport.notes.submit', { count: 3 }, 3],
  ['en-US', 'quickEdit.brand.addsTags', undefined, 1],
  ['en-US', 'libraryImport.done.places', { count: 3 }],
  ['en-US', 'timeline.placeCount', { n: 1 }],
  ['en-US', 'timeline.placeCount', { n: 'several' }, 6],
  ['en-US', 'offlineMaps.region.saving', { percent: 45 }],
  ['es-ES', 'offlineMaps.region.failed', undefined, 2],
  ['en-US', '__fixture.linked'],
  ['en-US', '__fixture.linkedModifiers'],
  ['en-US', '__fixture.linkedNamed', { target: 'general.save' }],
  ['en-US', '__fixture.linkedPlural', undefined, 4],
  ['en-US', '__fixture.linkedMissing'],
  ['en-US', '__fixture.linkedTrailingDot'],
  ['es-ES', '__fixture.linked'],
  ['es-ES', '__fixture.linkedFallback'],
  ['en-US', '__fixture.modulo', { percent: 30 }],
  ['en-US', '__fixture.looseAt'],
  ['en-US', '__fixture.looseBrace'],
  ['en-US', '__fixture.spacedPlaceholder', { name: 'Ana' }],
  ['en-US', '__fixture.spacedPipes', undefined, 1],
  ['en-US', '__fixture.spacedPipes', undefined, 9],
  ['en-US', '__fixture.pipesNoSpaces', undefined, 2],
  ['en-US', '__fixture.fourForms', undefined, 2],
  ['en-US', '__fixture.fourForms', undefined, 5],
  ['en-US', '__fixture.escapes'],
  ['en-US', '__fixture.listAndNamed', ['Map'], 0],
]

const global = i18n.global as unknown as {
  t: (key: string, args: unknown, options: unknown) => string
  getLocaleMessage: (locale: string) => Record<string, unknown>
  setLocaleMessage: (locale: string, messages: unknown) => void
  mergeLocaleMessage: (locale: string, messages: unknown) => void
}
global.setLocaleMessage('es-ES', esES)
for (const [locale, messages] of Object.entries(SYNTHETIC)) global.mergeLocaleMessage(locale, { __fixture: messages })

function lookup(locale: string, key: string): string | undefined {
  let node: unknown = global.getLocaleMessage(locale)
  for (const part of key.split('.')) node = (node as Record<string, unknown> | undefined)?.[part]
  return typeof node === 'string' ? node : undefined
}

function linkedKeys(value: string): string[] {
  return [...value.matchAll(/@(?:\.\w+)?:([^\s{%@|()]+)/g)].map(([, key]) => key)
}

const messages: Record<string, Record<string, string>> = { 'en-US': {}, 'es-ES': {} }
const cases = CASES.map(([locale, key, args, count]) => {
  const value = lookup(locale, key) ?? lookup(BASE, key)
  if (value === undefined) throw new Error(`No message for ${key}`)
  for (const linked of [...linkedKeys(value), ...Object.values(Array.isArray(args) ? {} : (args ?? {})).map(String)]) {
    for (const tag of Object.keys(messages)) {
      const target = lookup(tag, linked)
      if (target !== undefined) messages[tag][linked] = target
    }
  }
  const expected = global.t(key, structuredClone(args ?? {}), { locale, ...(count === undefined ? {} : { plural: count }) })
  return {
    locale,
    key,
    value,
    ...(Array.isArray(args) ? { list: args } : args ? { named: args } : {}),
    ...(count === undefined ? {} : { count }),
    expected,
  }
})

const version = JSON.parse(readFileSync(join(root, 'web/node_modules/vue-i18n/package.json'), 'utf8')).version
const fixture = { vueI18n: version, fallbackLocale: BASE, messages, cases }
writeFileSync(join(import.meta.dir, 'i18n-cases.json'), `${JSON.stringify(fixture, null, 2)}\n`)
console.log(`Wrote ${cases.length} cases from vue-i18n ${version}`)

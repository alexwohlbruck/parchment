/**
 * Every image a style can ask for that the sprite might lack, found by evaluating its image properties
 * over every value their inputs are compared against, rather than by sampling
 * tiles.
 */
import {
  convertFunction,
  createPropertyExpression,
  isFunction,
  latest,
} from '@maplibre/maplibre-gl-style-spec'
import type { StyleSpecification } from 'maplibre-gl'
import { POI_BADGE_PREFIX } from '@/lib/map-style/poi-badge'

/** A value no expression compares against: the "anything else" branch. */
const OTHER = '\u0000other'
const MAX_ZOOM = 24

type Expr = unknown

/** The image-valued layout and paint properties of each layer type. */
function imageProperties(type: string): Array<['layout' | 'paint', string, any]> {
  const out: Array<['layout' | 'paint', string, any]> = []
  for (const kind of ['layout', 'paint'] as const) {
    const spec = (latest as any)[`${kind}_${type}`] ?? {}
    for (const [name, prop] of Object.entries<any>(spec)) if (prop.type === 'resolvedImage') out.push([kind, name, prop])
  }
  return out
}

const isGet = (e: Expr): e is ['get', string] => Array.isArray(e) && e[0] === 'get' && e.length === 2 && typeof e[1] === 'string'
const isScalar = (v: unknown): v is string | number => typeof v === 'string' || typeof v === 'number'

/** The literals each feature property is compared against, and whether zoom is read. */
function comparisons(e: Expr, found: Map<string, Set<string | number>>, zooms: Set<number>): void {
  if (!Array.isArray(e)) return
  const [op] = e
  if (op === 'literal') return
  const add = (key: string, values: unknown[]) => {
    const set = found.get(key) ?? new Set()
    for (const v of values.flat()) if (isScalar(v)) set.add(v)
    found.set(key, set)
  }
  if (isGet(e)) add(e[1], [])
  if (op === 'match' && isGet(e[1])) add(e[1][1], e.slice(2, -1).filter((_, i) => i % 2 === 0))
  if ((op === '==' || op === '!=') && isGet(e[1]) && isScalar(e[2])) add(e[1][1], [e[2]])
  if (op === 'step' || op === 'interpolate') for (const v of e) if (typeof v === 'number' && v >= 0 && v <= MAX_ZOOM) zooms.add(v)
  if (op === 'zoom') zooms.add(-1)
  for (const part of e) comparisons(part, found, zooms)
}

/**
 * Properties whose own value can end up in the image name. A `get` in a match
 * arm on the same property is bounded by the arm's labels, so it does not count.
 */
function passedThrough(e: Expr, guarded: Set<string>, found: Set<string>): void {
  if (!Array.isArray(e)) return
  const [op, ...args] = e
  if (isGet(e)) {
    if (!guarded.has(e[1])) found.add(e[1])
  } else if (['concat', 'coalesce', 'to-string', 'image', 'string'].includes(op)) {
    for (const a of args) passedThrough(a, guarded, found)
  } else if (op === 'match') {
    const arms = new Set(guarded)
    if (isGet(args[0])) arms.add(args[0][1])
    for (let i = 2; i < args.length - 1; i += 2) passedThrough(args[i], arms, found)
    passedThrough(args.at(-1), guarded, found)
  } else if (op === 'case') {
    for (let i = 1; i < args.length - 1; i += 2) passedThrough(args[i], guarded, found)
    passedThrough(args.at(-1), guarded, found)
  } else if (op === 'step') {
    for (let i = 1; i < args.length; i += 2) passedThrough(args[i], guarded, found)
  }
}

function* product(keys: string[], domains: Map<string, Array<string | number | undefined>>, at = 0, acc: Record<string, unknown> = {}): Generator<Record<string, unknown>> {
  if (at === keys.length) {
    yield acc
    return
  }
  for (const v of domains.get(keys[at])!) {
    const next = { ...acc }
    if (v !== undefined) next[keys[at]] = v
    yield* product(keys, domains, at + 1, next)
  }
}

/**
 * Every name one property value can resolve to, each true when a feature
 * with only the values the style names asks for it outright.
 */
function namesOf(value: unknown, property: string, spec: any, spriteNames: string[], stems: Set<string>): Map<string, boolean> {
  const expr = isFunction(value) ? convertFunction(value, spec) : value
  const compiled = createPropertyExpression(expr, property, spec)
  if (compiled.result === 'error') throw new Error(compiled.value.map(e => e.message).join('; '))

  const literals = new Map<string, Set<string | number>>()
  const zooms = new Set<number>()
  comparisons(expr, literals, zooms)
  // A property's own value only matters where it picks a badge's art; any other name it forms is the sprite's.
  const open = new Set<string>()
  if (JSON.stringify(expr).includes(`"${POI_BADGE_PREFIX}`)) passedThrough(expr, new Set(), open)

  const domains = new Map<string, Array<string | number | undefined>>()
  for (const [key, values] of literals) {
    domains.set(key, [...new Set([...values, ...(open.has(key) ? stems : []), OTHER]), undefined])
  }
  const zoomList = zooms.size ? [...new Set([...zooms, ...Array.from({ length: MAX_ZOOM + 1 }, (_, z) => z)])].filter(z => z >= 0) : [0]

  const names = new Map<string, boolean>()
  for (const properties of product([...domains.keys()], domains)) {
    const named = Object.keys(properties).length === domains.size && Object.values(properties).every(v => v !== OTHER)
    for (const zoom of zoomList) {
      const image: any = compiled.value.evaluate({ zoom } as any, { type: 'Point', properties } as any, {}, undefined, spriteNames)
      const name = typeof image === 'string' ? image : image?.name
      if (name?.trim()) names.set(name, names.get(name) || named)
    }
  }
  return names
}

/** Every image name the styles' layers can ask for; see `namesOf` for the flag. */
export function styleImageNames(styles: StyleSpecification[], spriteNames: string[]): Map<string, boolean> {
  const stems = new Set(spriteNames.map(n => n.replace(/^(badge|tile)-/, '')))
  const seen = new Map<string, Map<string, boolean>>()
  const names = new Map<string, boolean>()
  for (const style of styles) {
    for (const layer of style.layers as any[]) {
      for (const [kind, property, spec] of imageProperties(layer.type)) {
        const value = layer[kind]?.[property]
        if (value === undefined) continue
        const key = JSON.stringify(value)
        if (!seen.has(key)) seen.set(key, namesOf(value, property, spec, spriteNames, stems))
        for (const [n, named] of seen.get(key)!) names.set(n, names.get(n) || named)
      }
    }
  }
  return names
}

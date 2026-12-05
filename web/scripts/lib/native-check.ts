/**
 * What MapLibre Native would not accept in the exported styles: layer types and
 * layout or paint properties missing from its style spec, and expression
 * operators its parser does not register. Native drops a layer over any of them.
 */
import { existsSync, readFileSync } from 'node:fs'
import { join } from 'node:path'
import { pathToFileURL } from 'node:url'
import { expressions } from '@maplibre/maplibre-gl-style-spec'
import type { StyleSpecification } from 'maplibre-gl'

/** Legacy filter operators, which Native converts rather than registers. */
const LEGACY_FILTERS = ['!has', '!in', 'none', 'in', 'has', '==', '!=', '<', '>', '<=', '>=', 'all', 'any']

export interface NativeSpec {
  spec: any
  /** Null when the parser sources could not be read. */
  operators: Set<string> | null
}

export async function loadNativeSpec(dir: string): Promise<NativeSpec> {
  const specModule = join(dir, 'scripts/style-spec.mjs')
  if (!existsSync(specModule)) throw new Error(`No MapLibre Native style spec at ${specModule}`)
  const spec = (await import(pathToFileURL(specModule).href)).default
  return { spec, operators: nativeOperators(dir) }
}

/** Operator names from the parser's two registries. */
function nativeOperators(dir: string): Set<string> | null {
  const sources = ['src/mln/style/expression/parsing_context.cpp', 'src/mln/style/expression/compound_expression.cpp']
    .map(f => join(dir, f))
  if (!sources.every(existsSync)) return null
  const ops = new Set<string>(LEGACY_FILTERS)
  for (const file of sources) {
    for (const [, name] of readFileSync(file, 'utf8').matchAll(/\{"([^"\s]+)",\s*[A-Za-z]/g)) ops.add(name)
  }
  return ops
}

const glJsOperators = new Set([...Object.keys(expressions), ...LEGACY_FILTERS])

function operatorsIn(value: unknown, found: Set<string>): void {
  if (!Array.isArray(value)) return
  if (value[0] === 'literal') return
  if (typeof value[0] === 'string' && glJsOperators.has(value[0])) found.add(value[0])
  for (const part of value) operatorsIn(part, found)
}

export interface NativeFinding {
  /** e.g. `paint fill-extrusion-roof-color`, `layer type custom`, `expression global-state`. */
  what: string
  layers: Set<string>
  variants: Set<string>
}

export function checkNative(styles: Map<string, StyleSpecification>, { spec, operators }: NativeSpec): NativeFinding[] {
  const findings = new Map<string, NativeFinding>()
  const note = (what: string, layer: string, variant: string) => {
    const f = findings.get(what) ?? { what, layers: new Set(), variants: new Set() }
    f.layers.add(layer)
    f.variants.add(variant)
    findings.set(what, f)
  }
  const layerTypes = spec.layer.type.values

  for (const [variant, style] of styles) {
    for (const key of Object.keys(style)) if (!spec.$root[key]) note(`root key ${key}`, '(style)', variant)
    for (const layer of style.layers as any[]) {
      if (!layerTypes[layer.type]) {
        note(`layer type ${layer.type}`, layer.id, variant)
        continue
      }
      for (const kind of ['layout', 'paint'] as const) {
        const known = spec[`${kind}_${layer.type}`] ?? {}
        for (const property of Object.keys(layer[kind] ?? {})) {
          const transitioned = property.endsWith('-transition') && known[property.slice(0, -'-transition'.length)]?.transition
          if (property !== 'visibility' && !known[property] && !transitioned) note(`${kind} ${property} (${layer.type})`, layer.id, variant)
        }
      }
      if (!operators) continue
      const used = new Set<string>()
      operatorsIn(layer.filter, used)
      for (const kind of ['layout', 'paint'] as const) for (const v of Object.values(layer[kind] ?? {})) operatorsIn(v, used)
      for (const op of used) if (!operators.has(op)) note(`expression ${op}`, layer.id, variant)
    }
  }
  return [...findings.values()].sort((a, b) => a.what.localeCompare(b.what))
}
